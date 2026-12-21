package net.adarshsingh.pdftoexcel.excel;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Decides whether a cell's text is really a number, so Excel can add it up.
 *
 * Text from a PDF is always text. "1,234.50" stays text in Excel unless we convert it,
 * and then SUM() and charts don't work. This class handles the common money formats:
 *
 *   "1,234.50"  becomes  1234.5
 *   "1,23,456"  becomes  123456 (Indian lakh grouping)
 *   "-42"       becomes  -42
 *   "(500.00)"  becomes  -500   (accountants write negatives in brackets)
 *   "$ 99.99", "₹1,200", "€5", "£3.10"  lose their currency sign
 *   "12.5%"     becomes  0.125  (and the writer formats it as a percentage)
 *
 * It deliberately leaves these as text:
 *   "00123"     (leading zeros usually mean an ID or account number, not an amount)
 *   "2026-01-05", "05/01/2026"  (dates: guessing day/month order wrongly is worse than leaving them)
 *   "12 345 678" (could be a phone or reference number)
 */
public final class CellValueParser {

    /** A parsed number, and whether it was written as a percentage. */
    public record ParsedNumber(double value, boolean isPercent) {
    }

    // The whole-number part can be written three ways:
    //   1,234,567    (international grouping: commas every 3 digits)
    //   12,34,567    (Indian grouping: last 3 digits, then every 2, as in lakhs and crores)
    //   1234567      (no commas)
    // followed by optional decimals. ".5" on its own is allowed too.
    private static final Pattern NUMBER = Pattern.compile(
            "^(\\d{1,3}(,\\d{3})+|\\d{1,2}(,\\d{2})+,\\d{3}|\\d+)?(\\.\\d+)?$");

    private CellValueParser() {
    }

    public static Optional<ParsedNumber> parse(String cellText) {
        if (cellText == null) {
            return Optional.empty();
        }
        String text = cellText.trim();
        if (text.isEmpty()) {
            return Optional.empty();
        }

        boolean negative = false;
        boolean percent = false;

        // (500.00) means -500.00
        if (text.startsWith("(") && text.endsWith(")")) {
            negative = true;
            text = text.substring(1, text.length() - 1).trim();
        }
        if (text.startsWith("-") || text.startsWith("−")) {   // normal minus, and the Unicode minus sign
            negative = !negative;
            text = text.substring(1).trim();
        }
        if (text.endsWith("%")) {
            percent = true;
            text = text.substring(0, text.length() - 1).trim();
        }
        // Remove one currency sign or code at the start, like "$", "₹", "Rs." or "INR".
        String withoutCurrency = text.replaceFirst("^(\\$|₹|€|£|Rs\\.?|INR|USD|EUR|GBP)\\s*", "");
        boolean hadCurrency = !withoutCurrency.equals(text);
        text = withoutCurrency;
        // A minus sign can also come after the currency sign: "$-5".
        if (hadCurrency && text.startsWith("-")) {
            negative = !negative;
            text = text.substring(1).trim();
        }

        if (text.isEmpty() || !NUMBER.matcher(text).matches()) {
            return Optional.empty();
        }
        // "007" or "0123" look like codes, not amounts. "0.50" and "0" are fine.
        if (text.length() > 1 && text.startsWith("0") && !text.startsWith("0.")) {
            return Optional.empty();
        }

        // BigDecimal reads the decimal text exactly; then we turn it into a normal double for Excel.
        double value = new BigDecimal(text.replace(",", "")).doubleValue();
        if (negative) {
            value = -value;
        }
        if (percent) {
            value = value / 100.0;
        }
        return Optional.of(new ParsedNumber(value, percent));
    }
}
