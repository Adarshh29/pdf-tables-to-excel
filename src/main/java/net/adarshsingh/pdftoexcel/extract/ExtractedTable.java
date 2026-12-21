package net.adarshsingh.pdftoexcel.extract;

import java.util.List;

/**
 * One table found in a PDF.
 *
 * A "record" is a Java class whose only job is to hold data. Java writes the
 * constructor, the getters (number(), page(), rows()) and equals/toString for us.
 *
 * @param number  1 for the first table in the document, 2 for the second, and so on.
 * @param page    the page the table is on (pages start at 1, like in a PDF reader).
 * @param method  "lattice" if the table had drawn lines, "stream" if we found it from spacing alone.
 * @param rows    the cells, row by row. Every row has the same number of cells.
 */
public record ExtractedTable(int number, int page, String method, List<List<String>> rows) {

    public int rowCount() {
        return rows.size();
    }

    public int columnCount() {
        return rows.isEmpty() ? 0 : rows.get(0).size();
    }

    /** The first few rows, used for the preview ChatGPT shows in the chat. */
    public List<List<String>> firstRows(int howMany) {
        return rows.subList(0, Math.min(howMany, rows.size()));
    }
}
