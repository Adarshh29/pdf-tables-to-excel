package net.adarshsingh.pdftoexcel.download;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Starts a tiny web server on this computer and checks the downloader's safety rules against it.
 */
class PdfDownloaderTest {

    @TempDir
    Path temp;

    private HttpServer server;
    private String base;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        byte[] pdf = Files.readAllBytes(Path.of("samples/invoice.pdf"));
        server.createContext("/invoice.pdf", exchange -> send(exchange, 200, pdf));
        server.createContext("/not-a-pdf", exchange -> send(exchange, 200, "<html>hello</html>".getBytes()));
        server.createContext("/big.pdf", exchange -> send(exchange, 200, new byte[3 * 1024 * 1024]));
        server.createContext("/missing", exchange -> send(exchange, 404, new byte[0]));
        server.createContext("/redirect", exchange -> {
            exchange.getResponseHeaders().add("Location", "/invoice.pdf");
            send(exchange, 302, new byte[0]);
        });
        server.start();
        base = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    /** A downloader set up like in tests: http and local addresses allowed, 2 MB limit. */
    private PdfDownloader relaxed() {
        return new PdfDownloader(2 * 1024 * 1024, true, true);
    }

    @Test
    void downloadsAPdf() throws IOException {
        Path target = temp.resolve("out.pdf");
        relaxed().download(base + "/invoice.pdf", target);
        assertThat(Files.size(target)).isEqualTo(Files.size(Path.of("samples/invoice.pdf")));
    }

    @Test
    void followsRedirects() throws IOException {
        Path target = temp.resolve("out.pdf");
        relaxed().download(base + "/redirect", target);
        assertThat(Files.size(target)).isGreaterThan(0);
    }

    @Test
    void refusesFilesThatAreNotPdfs() {
        assertThatThrownBy(() -> relaxed().download(base + "/not-a-pdf", temp.resolve("x")))
                .hasMessageContaining("isn't a PDF");
    }

    @Test
    void refusesFilesOverTheSizeLimit() {
        assertThatThrownBy(() -> relaxed().download(base + "/big.pdf", temp.resolve("x")))
                .hasMessageContaining("2 MB limit");
    }

    @Test
    void reportsErrorsFromTheFileServer() {
        assertThatThrownBy(() -> relaxed().download(base + "/missing", temp.resolve("x")))
                .hasMessageContaining("404");
    }

    @Test
    void explainsWhenTheFileServerCannotBeReached() {
        server.stop(0);
        assertThatThrownBy(() -> relaxed().download(base + "/invoice.pdf", temp.resolve("x")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("couldn't download the PDF");
    }

    @Test
    void productionSettingsRefusePlainHttp() {
        PdfDownloader strict = new PdfDownloader(2 * 1024 * 1024, false, false);
        assertThatThrownBy(() -> strict.download(base + "/invoice.pdf", temp.resolve("x")))
                .hasMessageContaining("https");
    }

    @Test
    void productionSettingsRefusePrivateAddresses() {
        PdfDownloader httpsOnlyButNoPrivate = new PdfDownloader(2 * 1024 * 1024, true, false);
        assertThatThrownBy(() -> httpsOnlyButNoPrivate.download(base + "/invoice.pdf", temp.resolve("x")))
                .hasMessageContaining("private network");
        assertThatThrownBy(() -> httpsOnlyButNoPrivate.download("http://169.254.169.254/latest", temp.resolve("x")))
                .hasMessageContaining("private network");
    }

    @Test
    void knowsWhichAddressesArePrivate() throws IOException {
        assertThat(PdfDownloader.isPrivate(InetAddress.getByName("127.0.0.1"))).isTrue();
        assertThat(PdfDownloader.isPrivate(InetAddress.getByName("10.1.2.3"))).isTrue();
        assertThat(PdfDownloader.isPrivate(InetAddress.getByName("192.168.0.10"))).isTrue();
        assertThat(PdfDownloader.isPrivate(InetAddress.getByName("100.100.0.1"))).isTrue();
        assertThat(PdfDownloader.isPrivate(InetAddress.getByName("fd00::1"))).isTrue();
        assertThat(PdfDownloader.isPrivate(InetAddress.getByName("8.8.8.8"))).isFalse();
    }

    private static void send(com.sun.net.httpserver.HttpExchange exchange, int status, byte[] body) throws IOException {
        exchange.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }
}
