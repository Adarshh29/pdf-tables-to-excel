package net.adarshsingh.pdftoexcel.extract;

import java.util.ArrayList;
import java.util.List;

/**
 * Small clean-up steps for a table after it comes out of the PDF.
 */
final class TableCleaner {

    private TableCleaner() {
    }

    /** Removes empty rows and columns and makes every row the same length. */
    static List<List<String>> tidy(List<List<String>> rows) {
        // 1. Drop rows where every cell is empty.
        List<List<String>> nonEmptyRows = new ArrayList<>();
        int widest = 0;
        for (List<String> row : rows) {
            if (row.stream().anyMatch(cell -> !cell.isEmpty())) {
                nonEmptyRows.add(new ArrayList<>(row));
                widest = Math.max(widest, row.size());
            }
        }

        // 2. Pad short rows with empty cells so the table is a clean rectangle.
        for (List<String> row : nonEmptyRows) {
            while (row.size() < widest) {
                row.add("");
            }
        }

        // 3. Find columns that are empty in every row, and leave them out.
        List<Integer> keptColumns = new ArrayList<>();
        for (int column = 0; column < widest; column++) {
            boolean hasText = false;
            for (List<String> row : nonEmptyRows) {
                if (!row.get(column).isEmpty()) {
                    hasText = true;
                    break;
                }
            }
            if (hasText) {
                keptColumns.add(column);
            }
        }

        List<List<String>> result = new ArrayList<>();
        for (List<String> row : nonEmptyRows) {
            List<String> newRow = new ArrayList<>();
            for (int column : keptColumns) {
                newRow.add(row.get(column));
            }
            result.add(newRow);
        }
        return result;
    }
}
