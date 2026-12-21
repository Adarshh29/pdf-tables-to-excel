package net.adarshsingh.pdftoexcel.extract;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import technology.tabula.ObjectExtractor;
import technology.tabula.Page;
import technology.tabula.RectangularTextContainer;
import technology.tabula.Rectangle;
import technology.tabula.Table;
import technology.tabula.detectors.NurminenDetectionAlgorithm;
import technology.tabula.extractors.BasicExtractionAlgorithm;
import technology.tabula.extractors.SpreadsheetExtractionAlgorithm;

/**
 * Finds the tables in a PDF and returns their cells as plain text.
 *
 * How it works, page by page:
 *   1. If the page has drawn lines that form a grid, we use tabula's "lattice" mode,
 *      which reads each box between the lines as one cell. This is the most accurate mode.
 *   2. Otherwise we use tabula's table detector to find areas that look like tables
 *      (text lined up in columns), and read each area in "stream" mode, which splits
 *      columns using the gaps between words.
 *   3. Anything smaller than 2 rows by 2 columns is ignored, because it's almost always
 *      a heading or a stray line of text, not a table.
 *
 * This class has no Spring or web code in it, so you can use it from tests, the
 * command line, or the server in exactly the same way.
 */
public class TableExtractor {

    private static final int MIN_ROWS = 2;
    private static final int MIN_COLUMNS = 2;

    private final int maxPages;

    /** @param maxPages refuse to scan more than this many pages in one go. */
    public TableExtractor(int maxPages) {
        this.maxPages = maxPages;
    }

    /** What we found in one PDF: how many pages it has, which we scanned, and the tables. */
    public record Result(int pageCount, List<Integer> pagesScanned, List<ExtractedTable> tables) {
    }

    /**
     * @param pdf        the PDF file on disk.
     * @param pageRange  for example "3-7", or null for every page.
     */
    public Result extract(Path pdf, String pageRange) throws IOException {
        // "try-with-resources": the PDF is closed automatically when this block ends, even on errors.
        try (PDDocument document = openPdf(pdf);
             ObjectExtractor extractor = new ObjectExtractor(document)) {

            int pageCount = document.getNumberOfPages();
            List<Integer> pages = PageRange.parse(pageRange, pageCount);
            if (pages.size() > maxPages) {
                throw new IllegalArgumentException(
                        "This PDF has " + pages.size() + " pages to scan, and the limit is " + maxPages
                                + ". Ask for a page range, for example pages 1-" + maxPages + ".");
            }

            List<ExtractedTable> tables = new ArrayList<>();
            for (int pageNumber : pages) {
                Page page = extractor.extract(pageNumber);
                for (FoundTable found : findTablesOnPage(page)) {
                    tables.add(new ExtractedTable(tables.size() + 1, pageNumber, found.method(), found.rows()));
                }
            }
            return new Result(pageCount, pages, tables);
        }
    }

    /** A table found on one page, plus the mode that found it. Only used inside this class. */
    private record FoundTable(String method, List<List<String>> rows) {
    }

    private List<FoundTable> findTablesOnPage(Page page) {
        List<FoundTable> found = new ArrayList<>();
        SpreadsheetExtractionAlgorithm lattice = new SpreadsheetExtractionAlgorithm();

        if (lattice.isTabular(page)) {
            // Step 1: the page has ruled lines, so read the grid cells directly.
            for (Table table : lattice.extract(page)) {
                addIfLargeEnough(found, "lattice", toText(table));
            }
            if (!found.isEmpty()) {
                return found;
            }
        }

        // Step 2: no usable grid. Find table-shaped areas, then split each into columns by spacing.
        BasicExtractionAlgorithm stream = new BasicExtractionAlgorithm();
        for (Rectangle area : new NurminenDetectionAlgorithm().detect(page)) {
            Page areaOnly = page.getArea(area);
            for (Table table : stream.extract(areaOnly)) {
                addIfLargeEnough(found, "stream", toText(table));
            }
        }
        return found;
    }

    private static void addIfLargeEnough(List<FoundTable> found, String method, List<List<String>> rows) {
        if (rows.size() >= MIN_ROWS && rows.get(0).size() >= MIN_COLUMNS) {
            found.add(new FoundTable(method, rows));
        }
    }

    /**
     * Copies a tabula Table into simple lists of strings, and tidies it up:
     *   - line breaks inside a cell become spaces,
     *   - rows and columns that are completely empty are removed,
     *   - every row gets the same number of cells.
     */
    static List<List<String>> toText(Table table) {
        List<List<String>> rows = new ArrayList<>();
        for (List<RectangularTextContainer> tabulaRow : table.getRows()) {
            List<String> row = new ArrayList<>();
            for (RectangularTextContainer cell : tabulaRow) {
                row.add(cleanCell(cell.getText()));
            }
            rows.add(row);
        }
        return TableCleaner.tidy(rows);
    }

    static String cleanCell(String text) {
        if (text == null) {
            return "";
        }
        // \s+ means "one or more spaces, tabs or line breaks". We replace each run with one space.
        return text.replaceAll("\\s+", " ").trim();
    }

    private static PDDocument openPdf(Path pdf) throws IOException {
        try {
            return PDDocument.load(pdf.toFile());
        } catch (InvalidPasswordException e) {
            throw new IllegalArgumentException(
                    "This PDF is protected with a password, so I can't open it. Remove the password and try again.");
        } catch (IOException e) {
            throw new IllegalArgumentException("This file doesn't look like a readable PDF.");
        }
    }
}
