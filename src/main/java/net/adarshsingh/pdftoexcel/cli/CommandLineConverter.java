package net.adarshsingh.pdftoexcel.cli;

import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import net.adarshsingh.pdftoexcel.excel.CsvWriter;
import net.adarshsingh.pdftoexcel.excel.ExcelWriter;
import net.adarshsingh.pdftoexcel.excel.ExportLayout;
import net.adarshsingh.pdftoexcel.extract.ExtractedTable;
import net.adarshsingh.pdftoexcel.extract.TableExtractor;

/**
 * Converts one PDF on your computer, with no server and no ChatGPT. Handy for testing the
 * extraction on your own PDFs.
 *
 * Usage:
 *   java -jar target/pdf-to-excel.jar convert INPUT.pdf [OUTPUT] [--pages 3-7] [--one-sheet] [--csv]
 *
 * If OUTPUT is left out, the file is written next to the PDF, e.g. report.pdf becomes report.xlsx.
 */
public final class CommandLineConverter {

    private CommandLineConverter() {
    }

    /** @return 0 on success, 1 on error (the usual exit codes for command-line programs). */
    public static int run(String[] args) {
        Path input = null;
        Path output = null;
        String pages = null;
        boolean oneSheet = false;
        boolean csv = false;

        // args[0] is the word "convert", so we start reading at index 1.
        for (int i = 1; i < args.length; i++) {
            String arg = args[i];
            switch (arg) {
                case "--pages" -> {
                    if (i + 1 >= args.length) {
                        return fail("--pages needs a value, for example --pages 3-7");
                    }
                    pages = args[++i];
                }
                case "--one-sheet" -> oneSheet = true;
                case "--csv" -> csv = true;
                default -> {
                    if (input == null) {
                        input = Path.of(arg);
                    } else if (output == null) {
                        output = Path.of(arg);
                    } else {
                        return fail("Unexpected extra argument: " + arg);
                    }
                }
            }
        }

        if (input == null) {
            return fail("Usage: java -jar pdf-to-excel.jar convert INPUT.pdf [OUTPUT] [--pages 3-7] [--one-sheet] [--csv]");
        }
        if (!Files.isRegularFile(input)) {
            return fail("File not found: " + input);
        }
        if (output == null) {
            String name = input.getFileName().toString().replaceAll("(?i)\\.pdf$", "");
            output = input.resolveSibling(name + (csv ? ".csv" : ".xlsx"));
        }

        quietenPdfLibraryWarnings();
        try {
            // On the command line there's no reason to cap pages, so we allow a very large number.
            TableExtractor.Result result = new TableExtractor(Integer.MAX_VALUE).extract(input, pages);
            int found = result.tables().size();
            System.out.println("Scanned " + result.pagesScanned().size() + " of " + result.pageCount()
                    + " pages and found " + found + (found == 1 ? " table." : " tables."));
            for (ExtractedTable table : result.tables()) {
                System.out.printf("  Table %d: page %d, %d rows x %d columns (%s)%n",
                        table.number(), table.page(), table.rowCount(), table.columnCount(), table.method());
            }
            if (result.tables().isEmpty()) {
                return fail("No tables found, so no file was written.");
            }
            try (OutputStream out = Files.newOutputStream(output)) {
                if (csv) {
                    new CsvWriter().write(result.tables(), out);
                } else {
                    new ExcelWriter().write(result.tables(),
                            oneSheet ? ExportLayout.ONE_SHEET : ExportLayout.SEPARATE_SHEETS, out);
                }
            }
            System.out.println("Wrote " + output);
            return 0;
        } catch (IllegalArgumentException e) {
            return fail(e.getMessage());
        } catch (Exception e) {
            return fail("Something went wrong: " + e);
        }
    }

    /**
     * PDFBox prints harmless warnings about fonts (for example "Using fallback font").
     * On the command line they look like errors, so we only show its real errors.
     */
    private static void quietenPdfLibraryWarnings() {
        org.slf4j.Logger pdfbox = org.slf4j.LoggerFactory.getLogger("org.apache.pdfbox");
        if (pdfbox instanceof ch.qos.logback.classic.Logger logbackLogger) {
            logbackLogger.setLevel(ch.qos.logback.classic.Level.ERROR);
        }
    }

    private static int fail(String message) {
        System.err.println(message);
        return 1;
    }
}
