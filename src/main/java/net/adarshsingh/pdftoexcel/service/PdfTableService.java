package net.adarshsingh.pdftoexcel.service;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.adarshsingh.pdftoexcel.config.AppProperties;
import net.adarshsingh.pdftoexcel.download.PdfDownloader;
import net.adarshsingh.pdftoexcel.excel.CsvWriter;
import net.adarshsingh.pdftoexcel.excel.ExcelWriter;
import net.adarshsingh.pdftoexcel.excel.ExportLayout;
import net.adarshsingh.pdftoexcel.extract.ExtractedTable;
import net.adarshsingh.pdftoexcel.extract.TableExtractor;
import net.adarshsingh.pdftoexcel.storage.TemporaryFileStore;
import net.adarshsingh.pdftoexcel.storage.TemporaryFileStore.StoredFile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The "business logic" of the app: what find_tables and export_tables actually do.
 *
 * It knows nothing about MCP or ChatGPT. The MCP layer (McpToolConfig) reads the request,
 * calls a method here, and turns the answer into a reply for ChatGPT. Keeping them apart
 * means this class is easy to test, and the same code could later serve a normal REST API.
 */
public class PdfTableService {

    private static final Logger log = LoggerFactory.getLogger(PdfTableService.class);

    /** How many rows of each table we send back as a preview. */
    public static final int PREVIEW_ROWS = 5;

    private final AppProperties properties;
    private final PdfDownloader downloader;
    private final TableExtractor extractor;
    private final TemporaryFileStore documentStore;
    private final TemporaryFileStore exportStore;

    public PdfTableService(AppProperties properties, PdfDownloader downloader, TableExtractor extractor,
                           TemporaryFileStore documentStore, TemporaryFileStore exportStore) {
        this.properties = properties;
        this.downloader = downloader;
        this.extractor = extractor;
        this.documentStore = documentStore;
        this.exportStore = exportStore;
    }

    /**
     * Where the PDF comes from. ChatGPT sends a download link the first time; after that we
     * hand back a document id so the next call doesn't need to download the file again.
     */
    public record PdfSource(String downloadUrl, String fileName, String documentId) {
    }

    // ---------------------------------------------------------------- find_tables

    public Map<String, Object> findTables(PdfSource source, String pages) throws IOException {
        long started = System.currentTimeMillis();
        StoredFile pdf = obtainPdf(source);
        TableExtractor.Result result = extractor.extract(pdf.path(), pages);

        // We log sizes and timings only, never what the PDF says.
        log.info("find_tables: {} pages scanned, {} tables, {} ms",
                result.pagesScanned().size(), result.tables().size(), System.currentTimeMillis() - started);

        List<Map<String, Object>> tables = new ArrayList<>();
        for (ExtractedTable table : result.tables()) {
            Map<String, Object> summary = new LinkedHashMap<>();
            summary.put("table_number", table.number());
            summary.put("page", table.page());
            summary.put("rows", table.rowCount());
            summary.put("columns", table.columnCount());
            summary.put("preview", table.firstRows(PREVIEW_ROWS));
            tables.add(summary);
        }

        // A LinkedHashMap keeps keys in the order we add them, so the reply reads nicely.
        Map<String, Object> answer = new LinkedHashMap<>();
        answer.put("document_id", pdf.id());
        answer.put("file_name", pdf.fileName());
        answer.put("page_count", result.pageCount());
        answer.put("pages_scanned", describePages(result.pagesScanned()));
        answer.put("table_count", tables.size());
        answer.put("tables", tables);
        answer.put("document_expires_at", pdf.expiresAt().toString());
        return answer;
    }

    // ---------------------------------------------------------------- export_tables

    public Map<String, Object> exportTables(PdfSource source, String pages, List<Integer> tableNumbers,
                                            ExportLayout layout, String format) throws IOException {
        long started = System.currentTimeMillis();
        boolean csv = "csv".equalsIgnoreCase(format);

        StoredFile pdf = obtainPdf(source);
        TableExtractor.Result result = extractor.extract(pdf.path(), pages);
        List<ExtractedTable> chosen = chooseTables(result.tables(), tableNumbers);

        String outputName = outputFileName(pdf.fileName(), csv ? "csv" : "xlsx");
        String contentType = csv
                ? "text/csv; charset=UTF-8"
                : "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
        StoredFile export = exportStore.create(outputName, contentType);

        try (OutputStream out = Files.newOutputStream(export.path())) {
            if (csv) {
                new CsvWriter().write(chosen, out);
            } else {
                new ExcelWriter().write(chosen, layout, out);
            }
        } catch (IOException | RuntimeException e) {
            exportStore.delete(export.id());   // don't leave half-written files behind
            throw e;
        }

        log.info("export_tables: {} tables to {}, {} ms", chosen.size(), csv ? "csv" : "xlsx",
                System.currentTimeMillis() - started);

        List<Integer> included = chosen.stream().map(ExtractedTable::number).toList();
        Map<String, Object> answer = new LinkedHashMap<>();
        answer.put("download_url", properties.publicBaseUrlWithoutSlash() + "/files/" + export.id());
        answer.put("file_name", outputName);
        answer.put("format", csv ? "csv" : "xlsx");
        answer.put("layout", csv ? "csv" : layout.name().toLowerCase());
        answer.put("tables_included", included);
        answer.put("expires_at", export.expiresAt().toString());
        answer.put("document_id", pdf.id());
        return answer;
    }

    // ---------------------------------------------------------------- helpers

    /** Reuses a PDF we already have, or downloads it from ChatGPT's link. */
    private StoredFile obtainPdf(PdfSource source) throws IOException {
        if (source.documentId() != null && !source.documentId().isBlank()) {
            return documentStore.find(source.documentId()).orElseThrow(() -> new IllegalArgumentException(
                    "That document has expired (files are kept for "
                            + properties.fileLifetime().toMinutes() + " minutes). Please attach the PDF again."));
        }
        if (source.downloadUrl() == null || source.downloadUrl().isBlank()) {
            throw new IllegalArgumentException("Please attach a PDF file.");
        }

        String name = source.fileName() == null || source.fileName().isBlank() ? "document.pdf" : source.fileName();
        StoredFile stored = documentStore.create(name, "application/pdf");
        try {
            downloader.download(source.downloadUrl(), stored.path());
            return stored;
        } catch (IOException | RuntimeException e) {
            documentStore.delete(stored.id());
            throw e;
        }
    }

    private static List<ExtractedTable> chooseTables(List<ExtractedTable> all, List<Integer> wanted) {
        if (all.isEmpty()) {
            throw new IllegalArgumentException(
                    "I didn't find any tables in this PDF. If it's a scan (a photo of paper), it needs text recognition, which this version doesn't do yet.");
        }
        if (wanted == null || wanted.isEmpty()) {
            return all;
        }
        List<ExtractedTable> chosen = new ArrayList<>();
        for (int number : wanted) {
            if (number < 1 || number > all.size()) {
                throw new IllegalArgumentException(
                        "There is no table " + number + ". This PDF has tables 1 to " + all.size() + ".");
            }
            chosen.add(all.get(number - 1));
        }
        return chosen;
    }

    /** "Bank Statement (March).pdf" becomes "Bank-Statement-March-tables.xlsx". */
    static String outputFileName(String pdfName, String extension) {
        String base = pdfName.replaceAll("(?i)\\.pdf$", "");
        base = base.replaceAll("[^A-Za-z0-9._-]+", "-").replaceAll("-{2,}", "-").replaceAll("^[-.]+|[-.]+$", "");
        if (base.isEmpty()) {
            base = "document";
        }
        if (base.length() > 80) {
            base = base.substring(0, 80);
        }
        return base + "-tables." + extension;
    }

    /** [1,2,3,4,7] becomes "1-4, 7", which is easier to read than a long list. */
    static String describePages(List<Integer> pages) {
        StringBuilder text = new StringBuilder();
        int i = 0;
        while (i < pages.size()) {
            int start = pages.get(i);
            int end = start;
            while (i + 1 < pages.size() && pages.get(i + 1) == end + 1) {
                end = pages.get(++i);
            }
            if (!text.isEmpty()) {
                text.append(", ");
            }
            text.append(start == end ? String.valueOf(start) : start + "-" + end);
            i++;
        }
        return text.toString();
    }

}
