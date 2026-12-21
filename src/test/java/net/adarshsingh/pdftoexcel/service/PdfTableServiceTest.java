package net.adarshsingh.pdftoexcel.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class PdfTableServiceTest {

    @Test
    void makesSafeOutputFileNames() {
        assertThat(PdfTableService.outputFileName("Bank Statement (March).pdf", "xlsx"))
                .isEqualTo("Bank-Statement-March-tables.xlsx");
        assertThat(PdfTableService.outputFileName("../../evil.PDF", "csv")).isEqualTo("evil-tables.csv");
        assertThat(PdfTableService.outputFileName("???.pdf", "xlsx")).isEqualTo("document-tables.xlsx");
    }

    @Test
    void describesPagesCompactly() {
        assertThat(PdfTableService.describePages(List.of(1, 2, 3, 4, 7, 9, 10))).isEqualTo("1-4, 7, 9-10");
        assertThat(PdfTableService.describePages(List.of(5))).isEqualTo("5");
    }
}
