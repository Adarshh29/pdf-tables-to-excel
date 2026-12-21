package net.adarshsingh.pdftoexcel.extract;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/**
 * Turns text like "3-7" or "1, 4, 10-12" into a sorted list of page numbers.
 *
 * Pages start at 1. An empty or missing range means "every page".
 */
public final class PageRange {

    private PageRange() {
        // Only static methods here, so nobody needs to create a PageRange object.
    }

    /**
     * @param text       what the user typed, for example "3-7". Can be null or blank.
     * @param pageCount  how many pages the PDF has, so we can catch "page 90" in a 10-page file.
     * @return the page numbers, smallest first, with no duplicates.
     * @throws IllegalArgumentException if the text isn't a valid range for this document.
     */
    public static List<Integer> parse(String text, int pageCount) {
        TreeSet<Integer> pages = new TreeSet<>();   // a TreeSet keeps numbers sorted and unique

        if (text == null || text.isBlank()) {
            for (int page = 1; page <= pageCount; page++) {
                pages.add(page);
            }
            return new ArrayList<>(pages);
        }

        // Split "1, 4, 10-12" into the parts "1", "4" and "10-12".
        for (String part : text.split(",")) {
            String trimmed = part.trim().replace("–", "-");   // also accept the long dash people paste
            if (trimmed.isEmpty()) {
                continue;
            }
            int first;
            int last;
            if (trimmed.contains("-")) {
                String[] ends = trimmed.split("-", 2);
                first = parsePageNumber(ends[0], text);
                last = parsePageNumber(ends[1], text);
            } else {
                first = parsePageNumber(trimmed, text);
                last = first;
            }
            if (first > last) {
                throw new IllegalArgumentException(
                        "The page range \"" + text + "\" goes backwards. Write it as " + last + "-" + first + ".");
            }
            if (first < 1 || last > pageCount) {
                throw new IllegalArgumentException(
                        "The page range \"" + text + "\" is outside this PDF, which has " + pageCount + " pages.");
            }
            for (int page = first; page <= last; page++) {
                pages.add(page);
            }
        }

        if (pages.isEmpty()) {
            throw new IllegalArgumentException("The page range \"" + text + "\" doesn't name any pages.");
        }
        return new ArrayList<>(pages);
    }

    private static int parsePageNumber(String number, String wholeText) {
        try {
            return Integer.parseInt(number.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(
                    "I couldn't read the page range \"" + wholeText + "\". Use a form like 3-7 or 1,4,10-12.");
        }
    }
}
