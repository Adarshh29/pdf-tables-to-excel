package net.adarshsingh.pdftoexcel.excel;

import java.io.IOException;
import java.io.OutputStream;
import java.util.List;
import java.util.Optional;
import net.adarshsingh.pdftoexcel.extract.ExtractedTable;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/**
 * Writes extracted tables into an .xlsx file using Apache POI.
 *
 * Rules:
 *   - The first row of each table is treated as the header and made bold.
 *   - Cells that look like numbers are stored as real numbers (see CellValueParser),
 *     so the user can SUM them straight away. Everything else is stored as text.
 *   - Column widths are fitted to the content, up to a sensible maximum.
 */
public class ExcelWriter {

    // Excel measures column width in 1/256ths of a character. 60 characters is plenty.
    private static final int MAX_COLUMN_WIDTH = 60 * 256;

    public void write(List<ExtractedTable> tables, ExportLayout layout, OutputStream out) throws IOException {
        if (tables.isEmpty()) {
            throw new IllegalArgumentException("There are no tables to export.");
        }

        try (XSSFWorkbook workbook = new XSSFWorkbook()) {
            Styles styles = new Styles(workbook);

            if (layout == ExportLayout.SEPARATE_SHEETS) {
                for (ExtractedTable table : tables) {
                    Sheet sheet = workbook.createSheet(sheetName(table));
                    writeTable(sheet, table, 0, styles);
                    fitColumns(sheet, table.columnCount());
                }
            } else {
                Sheet sheet = workbook.createSheet("All tables");
                int nextRow = 0;
                int widest = 0;
                for (ExtractedTable table : tables) {
                    // A title row like "Table 2 (page 3)" so the reader can tell the tables apart.
                    Row titleRow = sheet.createRow(nextRow);
                    Cell title = titleRow.createCell(0);
                    title.setCellValue("Table " + table.number() + " (page " + table.page() + ")");
                    title.setCellStyle(styles.title);
                    nextRow = writeTable(sheet, table, nextRow + 1, styles);
                    nextRow++;   // leave one blank row between tables
                    widest = Math.max(widest, table.columnCount());
                }
                fitColumns(sheet, widest);
            }

            workbook.write(out);
        }
    }

    /**
     * Writes one table starting at the given row.
     * @return the row number just after the table.
     */
    private int writeTable(Sheet sheet, ExtractedTable table, int startRow, Styles styles) {
        int rowIndex = startRow;
        for (int r = 0; r < table.rowCount(); r++) {
            Row row = sheet.createRow(rowIndex++);
            List<String> cells = table.rows().get(r);
            boolean isHeader = (r == 0);

            for (int c = 0; c < cells.size(); c++) {
                String text = cells.get(c);
                if (text.isEmpty()) {
                    continue;   // leave the cell truly blank, so Excel treats it as empty
                }
                Cell cell = row.createCell(c);

                Optional<CellValueParser.ParsedNumber> number =
                        isHeader ? Optional.empty() : CellValueParser.parse(text);

                if (number.isPresent()) {
                    cell.setCellValue(number.get().value());
                    cell.setCellStyle(number.get().isPercent() ? styles.percent : styles.number);
                } else {
                    cell.setCellValue(text);
                    if (isHeader) {
                        cell.setCellStyle(styles.header);
                    }
                }
            }
        }
        return rowIndex;
    }

    private static void fitColumns(Sheet sheet, int columnCount) {
        for (int c = 0; c < columnCount; c++) {
            sheet.autoSizeColumn(c);
            if (sheet.getColumnWidth(c) > MAX_COLUMN_WIDTH) {
                sheet.setColumnWidth(c, MAX_COLUMN_WIDTH);
            }
        }
    }

    /**
     * Sheet names must be unique, at most 31 characters, and can't contain : \ / ? * [ ].
     * Ours are always like "Table 12 (p3)", which fits those rules.
     */
    static String sheetName(ExtractedTable table) {
        return "Table " + table.number() + " (p" + table.page() + ")";
    }

    /** The cell formats we reuse. Excel limits how many styles a file can have, so we create each once. */
    private static final class Styles {
        final CellStyle header;
        final CellStyle title;
        final CellStyle number;
        final CellStyle percent;

        Styles(XSSFWorkbook workbook) {
            Font bold = workbook.createFont();
            bold.setBold(true);

            header = workbook.createCellStyle();
            header.setFont(bold);

            title = workbook.createCellStyle();
            title.setFont(bold);

            // "General" shows numbers the way they are, without forcing a number of decimals.
            number = workbook.createCellStyle();
            number.setDataFormat(workbook.createDataFormat().getFormat("General"));

            percent = workbook.createCellStyle();
            percent.setDataFormat(workbook.createDataFormat().getFormat("0.##%"));
        }
    }
}
