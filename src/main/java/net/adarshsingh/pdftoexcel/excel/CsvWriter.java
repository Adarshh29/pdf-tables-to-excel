package net.adarshsingh.pdftoexcel.excel;

import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.List;
import net.adarshsingh.pdftoexcel.extract.ExtractedTable;

/**
 * Writes tables as CSV (comma-separated values), which any spreadsheet app can open.
 *
 * One table: just its rows.
 * Several tables: each one starts with a line like "Table 2 (page 3)", with a blank line between tables.
 */
public class CsvWriter {

    public void write(List<ExtractedTable> tables, OutputStream out) throws IOException {
        if (tables.isEmpty()) {
            throw new IllegalArgumentException("There are no tables to export.");
        }
        Writer writer = new OutputStreamWriter(out, StandardCharsets.UTF_8);
        // This invisible mark at the start tells Excel the file is UTF-8, so ₹ and é show correctly.
        writer.write('\uFEFF');

        boolean several = tables.size() > 1;
        for (int i = 0; i < tables.size(); i++) {
            ExtractedTable table = tables.get(i);
            if (several) {
                if (i > 0) {
                    writer.write("\r\n");
                }
                writer.write(escape("Table " + table.number() + " (page " + table.page() + ")") + "\r\n");
            }
            for (List<String> row : table.rows()) {
                for (int c = 0; c < row.size(); c++) {
                    if (c > 0) {
                        writer.write(',');
                    }
                    writer.write(escape(row.get(c)));
                }
                writer.write("\r\n");
            }
        }
        writer.flush();
    }

    /**
     * Puts a value in double quotes when it contains a comma, quote or line break,
     * and doubles any quotes inside it. That's the standard CSV rule.
     *
     * It also puts a ' in front of values starting with = + - @ that aren't plain numbers,
     * so a spreadsheet won't run them as formulas (a known trick called "CSV injection").
     */
    static String escape(String value) {
        String safe = value;
        if (!safe.isEmpty() && "=+-@".indexOf(safe.charAt(0)) >= 0
                && CellValueParser.parse(safe).isEmpty()) {
            safe = "'" + safe;
        }
        if (safe.contains(",") || safe.contains("\"") || safe.contains("\n") || safe.contains("\r")) {
            return "\"" + safe.replace("\"", "\"\"") + "\"";
        }
        return safe;
    }
}
