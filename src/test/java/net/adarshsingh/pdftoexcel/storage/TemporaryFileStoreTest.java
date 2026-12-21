package net.adarshsingh.pdftoexcel.storage;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import net.adarshsingh.pdftoexcel.storage.TemporaryFileStore.StoredFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TemporaryFileStoreTest {

    @TempDir
    Path temp;

    /** A clock we can move forward by hand, so the test doesn't have to wait an hour. */
    static class TestClock extends Clock {
        Instant now = Instant.parse("2026-12-21T10:00:00Z");

        @Override
        public ZoneId getZone() {
            return ZoneId.of("UTC");
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @Test
    void filesExpireAfterTheirLifetime() throws IOException {
        TestClock clock = new TestClock();
        TemporaryFileStore store = new TemporaryFileStore(temp, Duration.ofHours(1), clock);
        StoredFile file = store.create("report.xlsx", "application/octet-stream");
        Files.writeString(file.path(), "data");

        clock.now = clock.now.plus(Duration.ofMinutes(59));
        assertThat(store.find(file.id())).isPresent();
        assertThat(store.deleteExpired()).isZero();

        clock.now = clock.now.plus(Duration.ofMinutes(2));
        assertThat(store.find(file.id())).isEmpty();
        assertThat(store.deleteExpired()).isEqualTo(1);
        assertThat(Files.exists(file.path())).isFalse();
    }

    @Test
    void idsAreLongAndDifferent() throws IOException {
        TemporaryFileStore store = new TemporaryFileStore(temp, Duration.ofHours(1), Clock.systemUTC());
        String a = store.create("a", "x").id();
        String b = store.create("b", "x").id();
        assertThat(a).hasSizeGreaterThanOrEqualTo(40).isNotEqualTo(b).matches("[A-Za-z0-9_-]+");
    }

    @Test
    void unknownIdsFindNothing() throws IOException {
        TemporaryFileStore store = new TemporaryFileStore(temp, Duration.ofHours(1), Clock.systemUTC());
        assertThat(store.find("../../etc/passwd")).isEmpty();
        assertThat(store.find(null)).isEmpty();
    }

    @Test
    void startingUpClearsFilesFromTheLastRun() throws IOException {
        Files.writeString(temp.resolve("old-file"), "left over");
        new TemporaryFileStore(temp, Duration.ofHours(1), Clock.systemUTC());
        assertThat(Files.exists(temp.resolve("old-file"))).isFalse();
    }
}
