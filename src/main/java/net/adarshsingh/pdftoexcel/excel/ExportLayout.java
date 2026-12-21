package net.adarshsingh.pdftoexcel.excel;

/**
 * How tables are arranged in the Excel file.
 */
public enum ExportLayout {
    /** Each table gets its own sheet, named like "Table 1 (p3)". This is the default. */
    SEPARATE_SHEETS,
    /** All tables go on one sheet, one under another, with a title row above each. */
    ONE_SHEET;

    /** Reads "separate_sheets" or "one_sheet" (any letter case). Anything else gives SEPARATE_SHEETS. */
    public static ExportLayout fromText(String text) {
        if (text != null && text.trim().equalsIgnoreCase("one_sheet")) {
            return ONE_SHEET;
        }
        return SEPARATE_SHEETS;
    }
}
