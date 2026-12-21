package net.adarshsingh.pdftoexcel.excel;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class CellValueParserTest {

    // Each line: the text from the PDF ; the number we expect in Excel
    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "42; 42",
            "1,234.50; 1234.5",
            "-17.25; -17.25",
            "(500.00); -500",
            "$ 99.99; 99.99",
            "₹1,200; 1200",
            "€5; 5",
            "Rs. 2,500; 2500",
            "0.75; 0.75",
            "0; 0",
            ".5; 0.5",
            "12,345,678.90; 12345678.9",
            "1,23,456.78; 123456.78",
            "12,34,567; 1234567",
            "$-5; -5",
    })
    void turnsMoneyTextIntoNumbers(String text, double expected) {
        assertThat(CellValueParser.parse(text)).hasValueSatisfying(n -> {
            assertThat(n.value()).isEqualTo(expected);
            assertThat(n.isPercent()).isFalse();
        });
    }

    @Test
    void percentagesBecomeFractions() {
        assertThat(CellValueParser.parse("18.5%")).hasValueSatisfying(n -> {
            assertThat(n.value()).isEqualTo(0.185, org.assertj.core.data.Offset.offset(1e-9));
            assertThat(n.isPercent()).isTrue();
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "Total", "00123", "007", "05/01/2026", "2026-01-05", "12 345", "1,2345", "12,34",
            "TXN100000", "1.2.3", "$", "(", "--5"})
    void leavesNonNumbersAsText(String text) {
        assertThat(CellValueParser.parse(text)).isEmpty();
    }
}
