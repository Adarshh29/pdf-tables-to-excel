package net.adarshsingh.pdftoexcel.mcp;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import io.modelcontextprotocol.spec.McpSchema.Tool;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

/**
 * The full journey, the way ChatGPT does it:
 *   1. connect to /mcp and list the tools,
 *   2. call find_tables with a file link (served here by a tiny local web server, standing in
 *      for ChatGPT's file storage),
 *   3. call export_tables with the document_id it returned,
 *   4. download the Excel file from the link and open it.
 *
 * The test turns on app.allow-http-downloads and app.allow-private-hosts, because the stand-in
 * file server runs on this computer over plain http. Production keeps both off.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "app.allow-http-downloads=true",
        "app.allow-private-hosts=true",
        "app.public-base-url=http://downloads.test",
        "app.storage-dir=${java.io.tmpdir}/pdf-to-excel-test",
        "app.openai-challenge-token=test-challenge-token"
})
class McpEndToEndTest {

    @LocalServerPort
    int port;

    static HttpServer fileServer;
    static String fileServerBase;

    @BeforeAll
    static void startFakeChatGptFileServer() throws IOException {
        fileServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        byte[] pdf = Files.readAllBytes(Path.of("samples/bank-statement.pdf"));
        fileServer.createContext("/files/bank-statement.pdf", exchange -> {
            exchange.sendResponseHeaders(200, pdf.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(pdf);
            }
        });
        fileServer.start();
        fileServerBase = "http://127.0.0.1:" + fileServer.getAddress().getPort();
    }

    @AfterAll
    static void stopFakeFileServer() {
        fileServer.stop(0);
    }

    private McpSyncClient connect() {
        var transport = HttpClientStreamableHttpTransport.builder("http://localhost:" + port)
                .endpoint("/mcp")
                .build();
        McpSyncClient client = McpClient.sync(transport).requestTimeout(Duration.ofSeconds(60)).build();
        client.initialize();
        return client;
    }

    @Test
    @SuppressWarnings("unchecked")
    void listsBothToolsWithTheFileParameterSetting() {
        try (McpSyncClient client = connect()) {
            List<Tool> tools = client.listTools().tools();
            assertThat(tools).extracting(Tool::name).containsExactlyInAnyOrder("find_tables", "export_tables");

            Tool findTables = tools.stream().filter(t -> t.name().equals("find_tables")).findFirst().orElseThrow();
            assertThat(findTables.meta()).containsEntry("openai/fileParams", List.of("pdf"));
            assertThat(findTables.annotations().readOnlyHint()).isTrue();
            Tool exportTables = tools.stream().filter(t -> t.name().equals("export_tables")).findFirst().orElseThrow();
            // export_tables creates a file, so OpenAI's rules say it is not read-only.
            assertThat(exportTables.annotations().readOnlyHint()).isFalse();
            assertThat(exportTables.annotations().destructiveHint()).isFalse();
            assertThat((List<Object>) findTables.inputSchema().get("required")).containsExactly("pdf");
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void findsTablesThenExportsADownloadableExcelFile() throws Exception {
        try (McpSyncClient client = connect()) {
            // 1. find_tables, with the file shaped exactly like ChatGPT sends it.
            Map<String, Object> pdf = Map.of(
                    "download_url", fileServerBase + "/files/bank-statement.pdf",
                    "file_id", "file-test-123",
                    "mime_type", "application/pdf",
                    "file_name", "bank-statement.pdf");
            CallToolResult found = client.callTool(new CallToolRequest("find_tables", Map.of("pdf", pdf, "pages", "1-3")));

            assertThat(found.isError()).isNotEqualTo(Boolean.TRUE);
            Map<String, Object> data = (Map<String, Object>) found.structuredContent();
            assertThat(data.get("table_count")).isEqualTo(3);
            assertThat(data.get("pages_scanned")).isEqualTo("1-3");
            String text = ((TextContent) found.content().get(0)).text();
            assertThat(text).contains("Found 3 tables").contains("| Date | Description |");
            String documentId = (String) data.get("document_id");

            // 2. export_tables, only tables 1 and 3.
            CallToolResult exported = client.callTool(new CallToolRequest("export_tables",
                    Map.of("document_id", documentId, "pages", "1-3", "tables", List.of(1, 3))));
            assertThat(exported.isError()).isNotEqualTo(Boolean.TRUE);
            Map<String, Object> export = (Map<String, Object>) exported.structuredContent();
            assertThat(export.get("file_name")).isEqualTo("bank-statement-tables.xlsx");
            assertThat(export.get("tables_included")).isEqualTo(List.of(1, 3));

            // 3. Download the file. The link uses the public address; we swap in the test port.
            String link = ((String) export.get("download_url")).replace("http://downloads.test", "http://localhost:" + port);
            HttpResponse<byte[]> response = HttpClient.newHttpClient()
                    .send(HttpRequest.newBuilder(URI.create(link)).build(), HttpResponse.BodyHandlers.ofByteArray());
            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(response.headers().firstValue("Content-Disposition").orElse("")).contains("bank-statement-tables.xlsx");

            try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(response.body()))) {
                assertThat(workbook.getNumberOfSheets()).isEqualTo(2);
                assertThat(workbook.getSheetName(1)).isEqualTo("Table 3 (p3)");
                assertThat(workbook.getSheetAt(0).getRow(0).getCell(0).getStringCellValue()).isEqualTo("Date");
                assertThat(workbook.getSheetAt(0).getLastRowNum()).isEqualTo(22);   // header + 22 rows
            }
        }
    }

    @Test
    void explainsProblemsInsteadOfFailing() {
        try (McpSyncClient client = connect()) {
            CallToolResult result = client.callTool(new CallToolRequest("export_tables",
                    Map.of("document_id", "does-not-exist")));
            assertThat(result.isError()).isTrue();
            assertThat(((TextContent) result.content().get(0)).text()).contains("attach the PDF again");

            Map<String, Object> pdf = Map.of("download_url", fileServerBase + "/files/bank-statement.pdf",
                    "file_id", "f1");
            CallToolResult badRange = client.callTool(new CallToolRequest("find_tables", Map.of("pdf", pdf, "pages", "40-45")));
            assertThat(badRange.isError()).isTrue();
            assertThat(((TextContent) badRange.content().get(0)).text()).contains("10 pages");
        }
    }

    @Test
    void answersOpenAisDomainCheckWithTheConfiguredToken() throws Exception {
        HttpResponse<String> response = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/.well-known/openai-apps-challenge")).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).isEqualTo("test-challenge-token");
        assertThat(response.headers().firstValue("Content-Type").orElse("")).startsWith("text/plain");
    }

    @Test
    void unknownDownloadLinksAreNotFound() throws Exception {
        HttpResponse<String> response = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/files/nope")).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(404);
    }
}
