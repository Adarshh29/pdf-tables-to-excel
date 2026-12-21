package net.adarshsingh.pdftoexcel.extract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;

class PageRangeTest {

    @Test
    void emptyRangeMeansEveryPage() {
        assertThat(PageRange.parse(null, 3)).containsExactly(1, 2, 3);
        assertThat(PageRange.parse("  ", 2)).containsExactly(1, 2);
    }

    @Test
    void readsSinglePagesAndRanges() {
        assertThat(PageRange.parse("3-5", 10)).containsExactly(3, 4, 5);
        assertThat(PageRange.parse("1, 4, 8-9", 10)).containsExactly(1, 4, 8, 9);
    }

    @Test
    void removesDuplicatesAndSorts() {
        assertThat(PageRange.parse("5, 2-3, 3", 10)).isEqualTo(List.of(2, 3, 5));
    }

    @Test
    void acceptsTheLongDashPeoplePaste() {
        assertThat(PageRange.parse("2–4", 10)).containsExactly(2, 3, 4);
    }

    @Test
    void rejectsPagesOutsideTheDocument() {
        assertThatThrownBy(() -> PageRange.parse("9-12", 10))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("10 pages");
    }

    @Test
    void rejectsBackwardsAndGarbage() {
        assertThatThrownBy(() -> PageRange.parse("7-3", 10)).hasMessageContaining("backwards");
        assertThatThrownBy(() -> PageRange.parse("first page", 10)).hasMessageContaining("3-7");
    }
}
