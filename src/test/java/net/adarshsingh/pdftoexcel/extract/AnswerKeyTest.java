package net.adarshsingh.pdftoexcel.extract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Runs the extractor on every sample PDF and compares each cell with the answer key
 * in samples/answer-keys. This is the "accuracy report" from the build plan:
 * it prints how many cells matched, so you can quote the number in the README.
 */
class AnswerKeyTest {

    private static final Path SAMPLES = Path.of("samples");
    private final TableExtractor extractor = new TableExtractor(50);

    @Test
    void bankStatementWithRuledLinesMatchesTheAnswerKey() throws IOException {
        TableExtractor.Result result = extractor.extract(SAMPLES.resolve("bank-statement.pdf"), null);

        assertThat(result.pageCount()).isEqualTo(10);
        assertThat(result.tables()).hasSize(10);
        for (ExtractedTable table : result.tables()) {
            assertThat(table.method()).isEqualTo("lattice");
            assertThat(accuracy(table, "bank-statement-table" + table.number() + ".csv")).isEqualTo(1.0);
        }
    }

    @Test
    void salesReportWithoutLinesMatchesTheAnswerKey() throws IOException {
        TableExtractor.Result result = extractor.extract(SAMPLES.resolve("sales-report.pdf"), null);

        assertThat(result.tables()).hasSize(2);
        assertThat(result.tables()).allMatch(t -> t.method().equals("stream"));
        assertThat(accuracy(result.tables().get(0), "sales-report-table1.csv")).isEqualTo(1.0);
        assertThat(accuracy(result.tables().get(1), "sales-report-table2.csv")).isEqualTo(1.0);
    }

    @Test
    void invoiceMatchesTheAnswerKey() throws IOException {
        TableExtractor.Result result = extractor.extract(SAMPLES.resolve("invoice.pdf"), null);

        assertThat(result.tables()).hasSize(1);
        assertThat(accuracy(result.tables().get(0), "invoice-table1.csv")).isEqualTo(1.0);
    }

    @Test
    void aPageOfPlainTextHasNoTables() throws IOException {
        TableExtractor.Result result = extractor.extract(SAMPLES.resolve("no-tables.pdf"), null);
        assertThat(result.tables()).isEmpty();
    }

    @Test
    void pageRangeOnlyScansThosePages() throws IOException {
        TableExtractor.Result result = extractor.extract(SAMPLES.resolve("bank-statement.pdf"), "3-4");

        assertThat(result.pagesScanned()).containsExactly(3, 4);
        assertThat(result.tables()).extracting(ExtractedTable::page).containsExactly(3, 4);
        // Table numbers restart at 1 inside the range.
        assertThat(result.tables()).extracting(ExtractedTable::number).containsExactly(1, 2);
    }

    @Test
    void refusesMorePagesThanTheLimit() {
        TableExtractor small = new TableExtractor(5);
        assertThatThrownBy(() -> small.extract(SAMPLES.resolve("bank-statement.pdf"), null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("limit is 5");
    }

    @Test
    void refusesFilesThatAreNotPdfs(@org.junit.jupiter.api.io.TempDir Path temp) throws IOException {
        Path fake = temp.resolve("fake.pdf");
        Files.writeString(fake, "this is not a pdf");
        assertThatThrownBy(() -> extractor.extract(fake, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("readable PDF");
    }

    @Test
    void printsTheOverallAccuracy() throws IOException {
        int matched = 0;
        int total = 0;
        String[][] files = {
                {"bank-statement.pdf", "bank-statement-table"},
                {"sales-report.pdf", "sales-report-table"},
                {"invoice.pdf", "invoice-table"},
        };
        for (String[] file : files) {
            for (ExtractedTable table : extractor.extract(SAMPLES.resolve(file[0]), null).tables()) {
                List<List<String>> expected = readCsv(SAMPLES.resolve("answer-keys").resolve(file[1] + table.number() + ".csv"));
                for (int r = 0; r < expected.size(); r++) {
                    for (int c = 0; c < expected.get(r).size(); c++) {
                        total++;
                        if (cellAt(table, r, c).equals(expected.get(r).get(c))) {
                            matched++;
                        }
                    }
                }
            }
        }
        System.out.printf("ACCURACY: %d of %d cells match the answer keys (%.1f%%)%n",
                matched, total, 100.0 * matched / total);
        assertThat(total).isGreaterThan(1000);
    }

    // ------------------------------------------------------------------ helpers

    /** The share of answer-key cells that came out exactly right (1.0 means all of them). */
    private static double accuracy(ExtractedTable table, String answerKeyName) throws IOException {
        List<List<String>> expected = readCsv(SAMPLES.resolve("answer-keys").resolve(answerKeyName));
        assertThat(table.rowCount()).as("rows in " + answerKeyName).isEqualTo(expected.size());
        assertThat(table.columnCount()).as("columns in " + answerKeyName).isEqualTo(expected.get(0).size());
        int matched = 0;
        int total = 0;
        for (int r = 0; r < expected.size(); r++) {
            for (int c = 0; c < expected.get(r).size(); c++) {
                total++;
                if (cellAt(table, r, c).equals(expected.get(r).get(c))) {
                    matched++;
                }
            }
        }
        return (double) matched / total;
    }

    private static String cellAt(ExtractedTable table, int row, int column) {
        if (row >= table.rowCount() || column >= table.columnCount()) {
            return "<missing>";
        }
        return table.rows().get(row).get(column);
    }

    /** Reads the simple all-quoted CSV that SamplePdfGenerator writes. */
    static List<List<String>> readCsv(Path file) throws IOException {
        List<List<String>> rows = new ArrayList<>();
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            List<String> cells = new ArrayList<>();
            StringBuilder cell = new StringBuilder();
            boolean inQuotes = false;
            for (int i = 0; i < line.length(); i++) {
                char ch = line.charAt(i);
                if (ch == '"') {
                    if (inQuotes && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        cell.append('"');
                        i++;
                    } else {
                        inQuotes = !inQuotes;
                    }
                } else if (ch == ',' && !inQuotes) {
                    cells.add(cell.toString());
                    cell.setLength(0);
                } else {
                    cell.append(ch);
                }
            }
            cells.add(cell.toString());
            rows.add(cells);
        }
        return rows;
    }
}
