package net.adarshsingh.pdftoexcel.web;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import net.adarshsingh.pdftoexcel.storage.TemporaryFileStore;
import net.adarshsingh.pdftoexcel.storage.TemporaryFileStore.StoredFile;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * Serves the finished Excel and CSV files at https://your-server/files/{id}.
 *
 * This is the link ChatGPT shows the user. It works for 1 hour, then the file is gone
 * and the link answers "404 Not Found".
 */
@RestController
public class DownloadController {

    private final TemporaryFileStore exportStore;

    public DownloadController(@Qualifier("exportStore") TemporaryFileStore exportStore) {
        this.exportStore = exportStore;
    }

    @GetMapping("/files/{id}")
    public ResponseEntity<Resource> download(@PathVariable String id) throws IOException {
        StoredFile file = exportStore.find(id).orElse(null);
        if (file == null || !Files.exists(file.path())) {
            return ResponseEntity.notFound().build();
        }

        // "attachment" tells the browser to save the file rather than open it in the tab.
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(file.fileName(), StandardCharsets.UTF_8)
                .build();

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")          // don't keep copies in caches
                .header("X-Content-Type-Options", "nosniff")
                .contentType(MediaType.parseMediaType(file.contentType()))
                .contentLength(Files.size(file.path()))
                .body(new FileSystemResource(file.path()));
    }

    /** A simple page so you can check the server is up by opening it in a browser. */
    @GetMapping("/")
    public ResponseEntity<String> home() {
        return ResponseEntity.ok()
                .contentType(MediaType.TEXT_PLAIN)
                .body("PDF tables to Excel is running. ChatGPT connects to /mcp.\n");
    }
}
