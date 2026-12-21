package net.adarshsingh.pdftoexcel.config;

import java.nio.file.Path;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * All the settings for this app, read from application.properties (keys start with "app.").
 * Each one can also be set with an environment variable, for example APP_PUBLIC_BASE_URL.
 *
 * @param publicBaseUrl       the address people use to reach this server, e.g. https://my-app.up.railway.app.
 *                            Download links are built from it.
 * @param maxFileSizeMb       PDFs bigger than this are refused.
 * @param maxPages            at most this many pages are scanned per request.
 * @param fileLifetime        how long uploaded PDFs and finished Excel files are kept before deletion.
 * @param storageDir          the folder where those temporary files live.
 * @param allowHttpDownloads  if false (the safe default), PDFs can only be fetched over https.
 * @param allowPrivateHosts   if false (the safe default), PDFs can't be fetched from local or private
 *                            network addresses. Only turned on in tests.
 * @param openaiChallengeToken the token OpenAI gives you when you submit the app, to prove you own
 *                            this server. Served at /.well-known/openai-apps-challenge. Empty until then.
 */
@ConfigurationProperties(prefix = "app")
public record AppProperties(
        @DefaultValue("http://localhost:8080") String publicBaseUrl,
        @DefaultValue("20") int maxFileSizeMb,
        @DefaultValue("50") int maxPages,
        @DefaultValue("1h") Duration fileLifetime,
        @DefaultValue("pdf-to-excel-files") Path storageDir,
        @DefaultValue("false") boolean allowHttpDownloads,
        @DefaultValue("false") boolean allowPrivateHosts,
        @DefaultValue("") String openaiChallengeToken) {

    /** The size limit in bytes, which is what the code actually compares against. */
    public long maxFileSizeBytes() {
        return maxFileSizeMb * 1024L * 1024L;
    }

    /** The base address without a trailing slash, so we can safely add "/files/..." to it. */
    public String publicBaseUrlWithoutSlash() {
        return publicBaseUrl.endsWith("/")
                ? publicBaseUrl.substring(0, publicBaseUrl.length() - 1)
                : publicBaseUrl;
    }
}
