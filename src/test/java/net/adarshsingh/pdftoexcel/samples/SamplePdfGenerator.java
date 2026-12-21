package net.adarshsingh.pdftoexcel.samples;

import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType1Font;

/**
 * Makes the sample PDFs in the samples/ folder, together with their "answer keys":
 * CSV files holding exactly the cells each table should come out with.
 *
 * Every name, number and company here is made up. No real personal data.
 *
 * To make them again (for example after changing the data below), run this class's main
 * method from your IDE. The finished files are committed, so the tests don't need to.
 */
public final class SamplePdfGenerator {

    private static final PDFont REGULAR = PDType1Font.HELVETICA;
    private static final PDFont BOLD = PDType1Font.HELVETICA_BOLD;
    private static final float FONT_SIZE = 9;
    private static final float ROW_HEIGHT = 16;

    private SamplePdfGenerator() {
    }

    public static void main(String[] args) throws IOException {
        Path folder = Path.of(args.length > 0 ? args[0] : "samples");
        generate(folder);
        System.out.println("Samples written to " + folder.toAbsolutePath());
    }

    /** Writes all sample PDFs and answer keys into the folder. */
    public static void generate(Path folder) throws IOException {
        Files.createDirectories(folder.resolve("answer-keys"));
        bankStatement(folder);
        salesReport(folder);
        invoice(folder);
        noTables(folder);
    }

    // ------------------------------------------------------------ 1. bank statement (ruled grid, 10 pages)

    private static void bankStatement(Path folder) throws IOException {
        String[] header = {"Date", "Description", "Reference", "Debit", "Credit", "Balance"};
        float[] widths = {60, 170, 80, 70, 70, 80};
        String[] payees = {"Grocery Mart", "City Electric Co", "Salary - Fictional Ltd", "Coffee Corner",
                "Metro Rail Card", "Online Bookstore", "Mobile Recharge", "Rent - Flat 4B", "Gym Membership",
                "Transfer to Savings", "Pharmacy Plus", "Movie Tickets", "Water Utility", "Cab Ride"};
        Random random = new Random(42);   // a fixed seed means the same "random" data every time
        double balance = 25_000.00;
        int day = 1;
        int month = 1;

        List<List<List<String>>> pages = new ArrayList<>();
        for (int p = 0; p < 10; p++) {
            List<List<String>> rows = new ArrayList<>();
            rows.add(List.of(header));
            for (int r = 0; r < 22; r++) {
                String payee = payees[random.nextInt(payees.length)];
                boolean credit = payee.startsWith("Salary") || random.nextInt(10) == 0;
                double amount = credit ? 500 + random.nextInt(60_000) : 20 + random.nextInt(4_000) + random.nextInt(100) / 100.0;
                balance += credit ? amount : -amount;
                String date = String.format("%02d/%02d/2026", day, month);
                day++;
                if (day > 28) {
                    day = 1;
                    month++;
                }
                rows.add(List.of(date, payee, "TXN" + (100_000 + p * 100 + r),
                        credit ? "" : money(amount), credit ? money(amount) : "", money(balance)));
            }
            pages.add(rows);
        }

        try (PDDocument doc = new PDDocument()) {
            for (int p = 0; p < pages.size(); p++) {
                PDPage page = new PDPage(PDRectangle.A4);
                doc.addPage(page);
                try (PDPageContentStream out = new PDPageContentStream(doc, page)) {
                    text(out, BOLD, 14, 40, 800, "Sample Bank - Account Statement (fictional)");
                    text(out, REGULAR, 9, 40, 784, "Account holder: Test User   Account: XXXX-0000   Page " + (p + 1) + " of 10");
                    drawRuledTable(out, 40, 760, widths, pages.get(p), new boolean[] {false, false, false, true, true, true});
                }
            }
            doc.save(folder.resolve("bank-statement.pdf").toFile());
        }
        for (int p = 0; p < pages.size(); p++) {
            writeAnswerKey(folder, "bank-statement-table" + (p + 1) + ".csv", pages.get(p));
        }
    }

    // ------------------------------------------------------------ 2. sales report (tables without lines, mixed with text)

    private static void salesReport(Path folder) throws IOException {
        List<List<String>> regions = List.of(
                List.of("Region", "Q1", "Q2", "Q3", "Q4", "Total"),
                List.of("North", "12,400", "13,150", "14,020", "15,600", "55,170"),
                List.of("South", "9,800", "10,250", "9,900", "11,300", "41,250"),
                List.of("East", "7,450", "8,100", "8,640", "9,010", "33,200"),
                List.of("West", "11,200", "11,900", "12,300", "13,450", "48,850"),
                List.of("Central", "5,600", "5,950", "6,200", "6,800", "24,550"));
        List<List<String>> products = List.of(
                List.of("Product", "Units", "Revenue", "Share"),
                List.of("Desk Lamp", "1,204", "36,120.00", "18.5%"),
                List.of("Notebook Pack", "3,850", "23,100.00", "11.8%"),
                List.of("Office Chair", "412", "61,800.00", "31.6%"),
                List.of("Monitor Stand", "958", "28,740.00", "14.7%"),
                List.of("Cable Organizer", "2,310", "11,550.00", "5.9%"),
                List.of("Standing Mat", "640", "34,240.00", "17.5%"));

        try (PDDocument doc = new PDDocument()) {
            PDPage page1 = new PDPage(PDRectangle.A4);
            doc.addPage(page1);
            try (PDPageContentStream out = new PDPageContentStream(doc, page1)) {
                text(out, BOLD, 16, 50, 790, "Annual Sales Report 2026 (fictional)");
                paragraph(out, 50, 760, List.of(
                        "This report summarises sales for a made-up company across five regions.",
                        "All figures are in units sold. The North region grew fastest, while Central",
                        "remained the smallest market. The table below shows quarterly results."));
                text(out, BOLD, 11, 50, 690, "Sales by region");
                drawPlainTable(out, 50, 665, new float[] {110, 70, 70, 70, 70, 80}, regions);
                paragraph(out, 50, 520, List.of(
                        "Totals are the sum of the four quarters. Next year the company plans to open",
                        "two more stores in the East region."));
            }
            PDPage page2 = new PDPage(PDRectangle.A4);
            doc.addPage(page2);
            try (PDPageContentStream out = new PDPageContentStream(doc, page2)) {
                text(out, BOLD, 11, 50, 790, "Top products");
                drawPlainTable(out, 50, 765, new float[] {140, 80, 100, 80}, products);
                paragraph(out, 50, 620, List.of(
                        "Share is each product's part of total revenue. Office chairs brought in the",
                        "most money even though fewer of them were sold."));
            }
            doc.save(folder.resolve("sales-report.pdf").toFile());
        }
        writeAnswerKey(folder, "sales-report-table1.csv", regions);
        writeAnswerKey(folder, "sales-report-table2.csv", products);
    }

    // ------------------------------------------------------------ 3. invoice (one ruled table)

    private static void invoice(Path folder) throws IOException {
        List<List<String>> items = List.of(
                List.of("Item", "Description", "Qty", "Unit price", "Amount"),
                List.of("1", "Website design (landing page)", "1", "25,000.00", "25,000.00"),
                List.of("2", "CMS setup and training", "1", "8,000.00", "8,000.00"),
                List.of("3", "Custom animations", "4", "3,500.00", "14,000.00"),
                List.of("4", "Hosting setup", "1", "2,000.00", "2,000.00"),
                List.of("5", "Discount", "1", "(1,500.00)", "(1,500.00)"));
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            try (PDPageContentStream out = new PDPageContentStream(doc, page)) {
                text(out, BOLD, 18, 50, 790, "INVOICE");
                paragraph(out, 50, 765, List.of("Example Studio (fictional)", "Invoice no. INV-0001",
                        "Date: 15/03/2026", "Bill to: Sample Client Pvt Ltd"));
                drawRuledTable(out, 50, 680, new float[] {40, 220, 50, 90, 90}, items,
                        new boolean[] {false, false, true, true, true});
                text(out, BOLD, 11, 360, 560, "Total due: 47,500.00");
                text(out, REGULAR, 9, 50, 530, "Thank you for your business. Payment is due within 15 days.");
            }
            doc.save(folder.resolve("invoice.pdf").toFile());
        }
        writeAnswerKey(folder, "invoice-table1.csv", items);
    }

    // ------------------------------------------------------------ 4. text only (should find no tables)

    private static void noTables(Path folder) throws IOException {
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            try (PDPageContentStream out = new PDPageContentStream(doc, page)) {
                text(out, BOLD, 16, 50, 790, "A letter with no tables");
                paragraph(out, 50, 760, List.of(
                        "Dear reader,",
                        "",
                        "This page has only ordinary sentences on it. A good table finder should",
                        "return nothing here, because there are no rows and columns to pull out.",
                        "If the app reports a table on this page, that's a false positive.",
                        "",
                        "Kind regards,",
                        "The test suite"));
            }
            doc.save(folder.resolve("no-tables.pdf").toFile());
        }
    }

    // ------------------------------------------------------------ drawing helpers

    /** A table with a full grid of lines around every cell (what tabula calls "lattice"). */
    private static void drawRuledTable(PDPageContentStream out, float left, float top, float[] widths,
                                       List<List<String>> rows, boolean[] rightAlign) throws IOException {
        float totalWidth = 0;
        for (float w : widths) {
            totalWidth += w;
        }
        float bottom = top - rows.size() * ROW_HEIGHT;

        out.setLineWidth(0.5f);
        for (int r = 0; r <= rows.size(); r++) {           // horizontal lines
            float y = top - r * ROW_HEIGHT;
            out.moveTo(left, y);
            out.lineTo(left + totalWidth, y);
        }
        float x = left;
        for (int c = 0; c <= widths.length; c++) {         // vertical lines
            out.moveTo(x, top);
            out.lineTo(x, bottom);
            if (c < widths.length) {
                x += widths[c];
            }
        }
        out.stroke();

        for (int r = 0; r < rows.size(); r++) {
            float y = top - r * ROW_HEIGHT - 11;
            x = left;
            for (int c = 0; c < widths.length; c++) {
                String value = rows.get(r).get(c);
                PDFont font = r == 0 ? BOLD : REGULAR;
                float textX = (rightAlign[c] && r > 0)
                        ? x + widths[c] - 4 - width(font, value)
                        : x + 4;
                text(out, font, FONT_SIZE, textX, y, value);
                x += widths[c];
            }
        }
    }

    /** A table with no lines at all, only spacing (what tabula calls "stream"). */
    private static void drawPlainTable(PDPageContentStream out, float left, float top, float[] widths,
                                       List<List<String>> rows) throws IOException {
        for (int r = 0; r < rows.size(); r++) {
            float y = top - r * ROW_HEIGHT;
            float x = left;
            for (int c = 0; c < widths.length; c++) {
                String value = rows.get(r).get(c);
                PDFont font = r == 0 ? BOLD : REGULAR;
                // First column left-aligned, numbers right-aligned, like most printed reports.
                float textX = c == 0 ? x : x + widths[c] - 10 - width(font, value);
                text(out, font, FONT_SIZE, textX, y, value);
                x += widths[c];
            }
        }
    }

    private static void paragraph(PDPageContentStream out, float left, float top, List<String> lines) throws IOException {
        for (int i = 0; i < lines.size(); i++) {
            if (!lines.get(i).isEmpty()) {
                text(out, REGULAR, 10, left, top - i * 14, lines.get(i));
            }
        }
    }

    private static void text(PDPageContentStream out, PDFont font, float size, float x, float y, String value)
            throws IOException {
        if (value.isEmpty()) {
            return;
        }
        out.beginText();
        out.setFont(font, size);
        out.newLineAtOffset(x, y);
        out.showText(value);
        out.endText();
    }

    private static float width(PDFont font, String value) throws IOException {
        return font.getStringWidth(value) / 1000 * FONT_SIZE;
    }

    private static String money(double amount) {
        return String.format(Locale.US, "%,.2f", amount);
    }

    /** Saves the expected cells as CSV. Values never contain commas inside quotes here, so we quote all. */
    private static void writeAnswerKey(Path folder, String name, List<List<String>> rows) throws IOException {
        try (Writer w = Files.newBufferedWriter(folder.resolve("answer-keys").resolve(name), StandardCharsets.UTF_8)) {
            for (List<String> row : rows) {
                List<String> quoted = new ArrayList<>();
                for (String cell : row) {
                    quoted.add("\"" + cell.replace("\"", "\"\"") + "\"");
                }
                w.write(String.join(",", quoted));
                w.write("\n");
            }
        }
    }
}
