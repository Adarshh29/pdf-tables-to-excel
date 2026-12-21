package net.adarshsingh.pdftoexcel.mcp;

import java.util.List;
import java.util.Map;

/**
 * Writes the short text reply ChatGPT reads after each tool call.
 *
 * ChatGPT gets both this text and the structured data (the Map). The text is written in
 * Markdown, so ChatGPT can show the previews to the user as real tables.
 */
final class ToolReplyText {

    // Very wide cells make the chat preview hard to read, so we shorten them.
    private static final int MAX_CELL_LENGTH = 40;
    // A 50-page statement can have 50 tables. Previewing them all would flood the chat.
    private static final int MAX_TABLES_PREVIEWED = 5;

    private ToolReplyText() {
    }

    @SuppressWarnings("unchecked")
    static String forFindTables(Map<String, Object> answer) {
        StringBuilder text = new StringBuilder();
        int count = (int) answer.get("table_count");
        text.append("Found ").append(count).append(count == 1 ? " table" : " tables")
                .append(" in ").append(answer.get("file_name"))
                .append(" (pages scanned: ").append(answer.get("pages_scanned"))
                .append(" of ").append(answer.get("page_count")).append(").\n");
        text.append("document_id: ").append(answer.get("document_id")).append("\n");

        if (count == 0) {
            text.append("\nNo tables were found. If this PDF is a scan (a photo of paper), it needs text recognition, ")
                    .append("which this version doesn't support yet.\n");
            return text.toString();
        }

        List<Map<String, Object>> tables = (List<Map<String, Object>>) answer.get("tables");
        for (Map<String, Object> table : tables.subList(0, Math.min(MAX_TABLES_PREVIEWED, tables.size()))) {
            text.append("\n**Table ").append(table.get("table_number"))
                    .append("**, page ").append(table.get("page"))
                    .append(", ").append(table.get("rows")).append(" rows × ")
                    .append(table.get("columns")).append(" columns. First rows:\n\n");
            appendMarkdownTable(text, (List<List<String>>) table.get("preview"));
        }
        if (tables.size() > MAX_TABLES_PREVIEWED) {
            text.append("\n...and ").append(tables.size() - MAX_TABLES_PREVIEWED)
                    .append(" more tables are not previewed here. They will all be in the export.\n");
        }
        text.append("\nNext: call export_tables with this document_id to create the Excel file.");
        return text.toString();
    }

    static String forExport(Map<String, Object> answer) {
        return "Your file " + answer.get("file_name") + " is ready (" + answer.get("format") + ", tables "
                + answer.get("tables_included") + ").\n"
                + "Download link (works for 1 hour): " + answer.get("download_url");
    }

    private static void appendMarkdownTable(StringBuilder text, List<List<String>> rows) {
        for (int r = 0; r < rows.size(); r++) {
            List<String> row = rows.get(r);
            text.append("|");
            for (String cell : row) {
                text.append(" ").append(shorten(cell)).append(" |");
            }
            text.append("\n");
            if (r == 0) {
                // Markdown needs a line of dashes under the header row.
                text.append("|").append(" --- |".repeat(row.size())).append("\n");
            }
        }
    }

    private static String shorten(String cell) {
        String safe = cell.replace("|", "\\|");   // a | would break the Markdown table
        return safe.length() <= MAX_CELL_LENGTH ? safe : safe.substring(0, MAX_CELL_LENGTH - 1) + "…";
    }
}
