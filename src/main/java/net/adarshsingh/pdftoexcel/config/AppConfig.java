package net.adarshsingh.pdftoexcel.config;

import java.io.IOException;
import java.time.Clock;
import net.adarshsingh.pdftoexcel.download.PdfDownloader;
import net.adarshsingh.pdftoexcel.extract.TableExtractor;
import net.adarshsingh.pdftoexcel.service.PdfTableService;
import net.adarshsingh.pdftoexcel.storage.TemporaryFileStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Creates the main objects ("beans") the app needs and wires them together.
 *
 * Spring calls each @Bean method once at start-up and keeps the result. When another class
 * asks for, say, a PdfDownloader in its constructor, Spring hands it this one.
 */
@Configuration
public class AppConfig {

    private static final Logger log = LoggerFactory.getLogger(AppConfig.class);

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    public PdfDownloader pdfDownloader(AppProperties properties) {
        return new PdfDownloader(properties.maxFileSizeBytes(), properties.allowHttpDownloads(),
                properties.allowPrivateHosts());
    }

    @Bean
    public TableExtractor tableExtractor(AppProperties properties) {
        return new TableExtractor(properties.maxPages());
    }

    /** PDFs that people send us. These are never offered for download. */
    @Bean
    public TemporaryFileStore documentStore(AppProperties properties, Clock clock) throws IOException {
        return new TemporaryFileStore(properties.storageDir().resolve("documents"), properties.fileLifetime(), clock);
    }

    /** Finished Excel and CSV files. DownloadController serves these at /files/{id}. */
    @Bean
    public TemporaryFileStore exportStore(AppProperties properties, Clock clock) throws IOException {
        return new TemporaryFileStore(properties.storageDir().resolve("exports"), properties.fileLifetime(), clock);
    }

    @Bean
    public PdfTableService pdfTableService(AppProperties properties, PdfDownloader downloader,
                                           TableExtractor extractor,
                                           @Qualifier("documentStore") TemporaryFileStore documentStore,
                                           @Qualifier("exportStore") TemporaryFileStore exportStore) {
        return new PdfTableService(properties, downloader, extractor, documentStore, exportStore);
    }

    /** The clean-up job: every 5 minutes, delete files older than the lifetime (1 hour). */
    @Bean
    public CleanupJob cleanupJob(@Qualifier("documentStore") TemporaryFileStore documentStore,
                                 @Qualifier("exportStore") TemporaryFileStore exportStore) {
        return new CleanupJob(documentStore, exportStore);
    }

    public static class CleanupJob {
        private final TemporaryFileStore documentStore;
        private final TemporaryFileStore exportStore;

        CleanupJob(TemporaryFileStore documentStore, TemporaryFileStore exportStore) {
            this.documentStore = documentStore;
            this.exportStore = exportStore;
        }

        @Scheduled(fixedDelayString = "PT5M", initialDelayString = "PT5M")
        public void deleteExpiredFiles() {
            int deleted = documentStore.deleteExpired() + exportStore.deleteExpired();
            if (deleted > 0) {
                log.info("Clean-up deleted {} expired files", deleted);
            }
        }
    }
}
