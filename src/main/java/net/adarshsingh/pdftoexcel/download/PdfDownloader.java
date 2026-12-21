package net.adarshsingh.pdftoexcel.download;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ProxySelector;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;

/**
 * Downloads the PDF that ChatGPT points us to, safely.
 *
 * ChatGPT gives our tool a "download_url" for the file the user attached. We must treat that
 * address as untrusted: someone could call our server directly with any address they like.
 * So before and during the download we check:
 *
 *   1. The address uses https (plain http is only allowed when testing on your own computer).
 *   2. The address doesn't point inside a private network, for example 127.0.0.1 or 192.168.x.x.
 *      Otherwise an attacker could use our server to reach machines that aren't public.
 *      This attack is called SSRF (server-side request forgery).
 *   3. Redirects are followed by hand, at most 3, and each new address is checked again.
 *   4. The download stops as soon as it goes over the size limit.
 *   5. The file really starts with "%PDF-", the signature every PDF file begins with.
 */
public class PdfDownloader {

    private static final int MAX_REDIRECTS = 3;
    private static final byte[] PDF_SIGNATURE = "%PDF-".getBytes();

    private final long maxBytes;
    private final boolean allowHttp;
    private final boolean allowPrivateHosts;
    private final HttpClient httpClient;

    public PdfDownloader(long maxBytes, boolean allowHttp, boolean allowPrivateHosts) {
        this.maxBytes = maxBytes;
        this.allowHttp = allowHttp;
        this.allowPrivateHosts = allowPrivateHosts;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NEVER)   // we follow them ourselves, with checks
                .proxy(ProxySelector.getDefault())            // respect a proxy if the machine has one
                .build();
    }

    /**
     * Downloads the file at the address into the given file on disk.
     *
     * @throws IllegalArgumentException with a message that's safe to show the user, if anything is wrong.
     */
    public void download(String address, Path target) throws IOException {
        URI uri = parseAddress(address);

        for (int attempt = 0; attempt <= MAX_REDIRECTS; attempt++) {
            checkAddressIsAllowed(uri);

            HttpRequest request = HttpRequest.newBuilder(uri)
                    .timeout(Duration.ofSeconds(60))
                    .header("Accept", "application/pdf, */*")
                    .GET()
                    .build();

            HttpResponse<InputStream> response;
            try {
                response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("The download was interrupted.", e);
            } catch (IOException e) {
                // The file server couldn't be reached or the connection dropped.
                throw new IllegalArgumentException("I couldn't download the PDF. Please try attaching it again.");
            }

            int status = response.statusCode();
            if (status >= 300 && status < 400) {
                // A redirect: close this response, work out the new address, and go round the loop again.
                response.body().close();
                String location = response.headers().firstValue("Location")
                        .orElseThrow(() -> new IllegalArgumentException("The file link redirected without a new address."));
                uri = uri.resolve(location);
                continue;
            }
            if (status != 200) {
                response.body().close();
                throw new IllegalArgumentException(
                        "I couldn't download the PDF (the file server answered " + status + "). Try attaching it again.");
            }

            // Refuse early if the server tells us the file is too big.
            long declaredSize = response.headers().firstValueAsLong("Content-Length").orElse(-1);
            if (declaredSize > maxBytes) {
                response.body().close();
                throw tooBig();
            }

            copyWithLimit(response.body(), target);
            checkLooksLikePdf(target);
            return;
        }
        throw new IllegalArgumentException("The file link redirected too many times.");
    }

    private URI parseAddress(String address) {
        if (address == null || address.isBlank()) {
            throw new IllegalArgumentException("No file address was given.");
        }
        try {
            return URI.create(address.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("The file address isn't a valid link.");
        }
    }

    private void checkAddressIsAllowed(URI uri) {
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase();
        boolean schemeOk = scheme.equals("https") || (allowHttp && scheme.equals("http"));
        if (!schemeOk) {
            throw new IllegalArgumentException("I can only download files from secure (https) links.");
        }
        if (uri.getHost() == null) {
            throw new IllegalArgumentException("The file address has no host name.");
        }
        if (allowPrivateHosts) {
            return;
        }
        try {
            // A host name can point to several addresses. Every one of them must be public.
            for (InetAddress ip : InetAddress.getAllByName(uri.getHost())) {
                if (isPrivate(ip)) {
                    throw new IllegalArgumentException("I can't download files from private network addresses.");
                }
            }
        } catch (UnknownHostException e) {
            throw new IllegalArgumentException("I couldn't find the server in the file address.");
        }
    }

    /** True for addresses that belong to this machine or a private network. */
    static boolean isPrivate(InetAddress ip) {
        if (ip.isLoopbackAddress()       // 127.x.x.x and ::1 (this machine)
                || ip.isAnyLocalAddress() // 0.0.0.0
                || ip.isLinkLocalAddress()// 169.254.x.x, used by cloud metadata services
                || ip.isSiteLocalAddress()// 10.x, 172.16-31.x, 192.168.x
                || ip.isMulticastAddress()) {
            return true;
        }
        byte[] bytes = ip.getAddress();
        if (bytes.length == 4) {
            int first = bytes[0] & 0xFF;
            int second = bytes[1] & 0xFF;
            // 100.64.0.0 to 100.127.255.255 is "carrier-grade NAT", also private.
            return first == 100 && second >= 64 && second <= 127;
        }
        // IPv6 "unique local" addresses start with fc or fd.
        return (bytes[0] & 0xFE) == 0xFC;
    }

    private void copyWithLimit(InputStream body, Path target) throws IOException {
        try (InputStream in = body; OutputStream out = Files.newOutputStream(target)) {
            byte[] buffer = new byte[64 * 1024];
            long total = 0;
            int read;
            while ((read = in.read(buffer)) != -1) {
                total += read;
                if (total > maxBytes) {
                    throw tooBig();
                }
                out.write(buffer, 0, read);
            }
        }
    }

    private void checkLooksLikePdf(Path file) throws IOException {
        byte[] start = new byte[PDF_SIGNATURE.length];
        try (InputStream in = Files.newInputStream(file)) {
            int read = in.readNBytes(start, 0, start.length);
            if (read < start.length || !Arrays.equals(start, PDF_SIGNATURE)) {
                throw new IllegalArgumentException("That file isn't a PDF. Attach a .pdf file and try again.");
            }
        }
    }

    private IllegalArgumentException tooBig() {
        return new IllegalArgumentException(
                "This PDF is larger than the " + (maxBytes / (1024 * 1024)) + " MB limit.");
    }
}
