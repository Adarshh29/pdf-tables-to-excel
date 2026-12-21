package net.adarshsingh.pdftoexcel.excel;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import net.adarshsingh.pdftoexcel.extract.ExtractedTable;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

class ExcelWriterTest {

    private final ExtractedTable first = new ExtractedTable(1, 2, "lattice", List.of(
            List.of("Item", "Amount", "Share"),
            List.of("Rent", "12,000.00", "60%"),
            List.of("Account 00123", "(250.50)", "")));
    private final ExtractedTable second = new ExtractedTable(2, 5, "stream", List.of(
            List.of("Name", "Qty"),
            List.of("=HYPERLINK(\"x\")", "3")));

    @Test
    void separateSheetsGivesOneSheetPerTable() throws IOException {
        try (XSSFWorkbook workbook = writeAndReadBack(ExportLayout.SEPARATE_SHEETS)) {
            assertThat(workbook.getNumberOfSheets()).isEqualTo(2);
            assertThat(workbook.getSheetName(0)).isEqualTo("Table 1 (p2)");
            assertThat(workbook.getSheetName(1)).isEqualTo("Table 2 (p5)");

            Sheet sheet = workbook.getSheetAt(0);
            // The header stays text and is bold.
            assertThat(sheet.getRow(0).getCell(1).getStringCellValue()).isEqualTo("Amount");
            assertThat(workbook.getFontAt(sheet.getRow(0).getCell(0).getCellStyle().getFontIndex()).getBold()).isTrue();
            // Money becomes a real number, brackets become negative.
            assertThat(sheet.getRow(1).getCell(1).getCellType()).isEqualTo(CellType.NUMERIC);
            assertThat(sheet.getRow(1).getCell(1).getNumericCellValue()).isEqualTo(12000.0);
            assertThat(sheet.getRow(2).getCell(1).getNumericCellValue()).isEqualTo(-250.5);
            // Percentages become fractions shown as percentages.
            assertThat(sheet.getRow(1).getCell(2).getNumericCellValue()).isEqualTo(0.6);
            assertThat(sheet.getRow(1).getCell(2).getCellStyle().getDataFormatString()).contains("%");
            // Text stays text.
            assertThat(sheet.getRow(2).getCell(0).getStringCellValue()).isEqualTo("Account 00123");
        }
    }

    @Test
    void formulaLookingTextIsStoredAsPlainText() throws IOException {
        try (XSSFWorkbook workbook = writeAndReadBack(ExportLayout.SEPARATE_SHEETS)) {
            var cell = workbook.getSheetAt(1).getRow(1).getCell(0);
            assertThat(cell.getCellType()).isEqualTo(CellType.STRING);
            assertThat(cell.getStringCellValue()).isEqualTo("=HYPERLINK(\"x\")");
        }
    }

    @Test
    void oneSheetStacksTablesWithTitles() throws IOException {
        try (XSSFWorkbook workbook = writeAndReadBack(ExportLayout.ONE_SHEET)) {
            assertThat(workbook.getNumberOfSheets()).isEqualTo(1);
            Sheet sheet = workbook.getSheetAt(0);
            assertThat(sheet.getRow(0).getCell(0).getStringCellValue()).isEqualTo("Table 1 (page 2)");
            assertThat(sheet.getRow(1).getCell(0).getStringCellValue()).isEqualTo("Item");
            // 1 title + 3 rows + 1 blank row, so table 2's title is on row index 5.
            assertThat(sheet.getRow(5).getCell(0).getStringCellValue()).isEqualTo("Table 2 (page 5)");
            assertThat(sheet.getRow(7).getCell(1).getNumericCellValue()).isEqualTo(3.0);
        }
    }

    @Test
    void csvQuotesCommasAndDefusesFormulas() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        new CsvWriter().write(List.of(first, second), out);
        String csv = out.toString(StandardCharsets.UTF_8);

        assertThat(csv).startsWith("\uFEFFTable 1 (page 2)\r\n");
        assertThat(csv).contains("Rent,\"12,000.00\",60%\r\n");
        assertThat(csv).contains("\"'=HYPERLINK(\"\"x\"\")\",3\r\n");
        assertThat(CsvWriter.escape("-42")).isEqualTo("-42");   // a real negative number is left alone
    }

    private XSSFWorkbook writeAndReadBack(ExportLayout layout) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        new ExcelWriter().write(List.of(first, second), layout, out);
        return new XSSFWorkbook(new ByteArrayInputStream(out.toByteArray()));
    }
}
