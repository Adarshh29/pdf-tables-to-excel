package net.adarshsingh.pdftoexcel.storage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Keeps files on disk for a short time (1 hour by default), then deletes them.
 *
 * Each file gets a long random id, like "kQ3v9...". Knowing the id is the only way to reach
 * the file, so the id must be impossible to guess: we use 32 random bytes from SecureRandom.
 *
 * We use two of these stores (see AppConfig):
 *   - one for the PDFs people send us, which are never downloadable,
 *   - one for finished Excel/CSV files, which /files/{id} serves.
 *
 * This replaces cloud storage (Cloudflare R2) for the first version, so you can run
 * everything on one machine with no accounts. The plan's R2 step can swap this class out later.
 */
public class TemporaryFileStore {

    private static final Logger log = LoggerFactory.getLogger(TemporaryFileStore.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    /** Facts about one stored file. The file contents themselves stay on disk. */
    public record StoredFile(String id, Path path, String fileName, String contentType, Instant expiresAt) {
    }

    private final Path folder;
    private final Duration lifetime;
    private final Clock clock;
    // A thread-safe map, because several ChatGPT requests can arrive at the same moment.
    private final Map<String, StoredFile> files = new ConcurrentHashMap<>();

    public TemporaryFileStore(Path folder, Duration lifetime, Clock clock) throws IOException {
        this.folder = folder;
        this.lifetime = lifetime;
        this.clock = clock;
        Files.createDirectories(folder);
        deleteLeftoversFromLastRun();
    }

    /** Makes a new, empty file in the store and returns its details. Write into stored.path() afterwards. */
    public StoredFile create(String fileName, String contentType) throws IOException {
        String id = newId();
        Path path = folder.resolve(id);
        Files.createFile(path);
        StoredFile stored = new StoredFile(id, path, fileName, contentType, clock.instant().plus(lifetime));
        files.put(id, stored);
        return stored;
    }

    /** Finds a file by id, but only if it hasn't expired. */
    public Optional<StoredFile> find(String id) {
        if (id == null) {
            return Optional.empty();
        }
        StoredFile stored = files.get(id);
        if (stored == null || clock.instant().isAfter(stored.expiresAt())) {
            return Optional.empty();
        }
        return Optional.of(stored);
    }

    /** Deletes one file now, for example when something went wrong halfway. */
    public void delete(String id) {
        StoredFile stored = files.remove(id);
        if (stored != null) {
            deleteQuietly(stored.path());
        }
    }

    /** Deletes every file whose time is up. The scheduler in AppConfig calls this every few minutes. */
    public int deleteExpired() {
        Instant now = clock.instant();
        int deleted = 0;
        for (StoredFile stored : files.values()) {
            if (now.isAfter(stored.expiresAt())) {
                delete(stored.id());
                deleted++;
            }
        }
        return deleted;
    }

    public int size() {
        return files.size();
    }

    private static String newId() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        // URL-safe Base64 only uses letters, digits, "-" and "_", so it fits in a link.
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** After a restart we no longer know which files belong to whom, so we clear the folder. */
    private void deleteLeftoversFromLastRun() throws IOException {
        try (Stream<Path> leftovers = Files.list(folder)) {
            leftovers.filter(Files::isRegularFile).forEach(TemporaryFileStore::deleteQuietly);
        }
    }

    private static void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException e) {
            // We only log the file id (the name on disk), never its contents.
            log.warn("Could not delete temporary file {}", path.getFileName());
        }
    }
}
