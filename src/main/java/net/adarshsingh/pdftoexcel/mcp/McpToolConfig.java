package net.adarshsingh.pdftoexcel.mcp;

import io.modelcontextprotocol.server.McpServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.Tool;
import io.modelcontextprotocol.spec.McpSchema.ToolAnnotations;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.adarshsingh.pdftoexcel.excel.ExportLayout;
import net.adarshsingh.pdftoexcel.service.PdfTableService;
import net.adarshsingh.pdftoexcel.service.PdfTableService.PdfSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Defines the two MCP tools ChatGPT can call: find_tables and export_tables.
 *
 * Why not Spring AI's simpler @Tool annotation? Because ChatGPT needs two things on the
 * tool that @Tool can't express:
 *   - a file input written in an exact shape (download_url, file_id, mime_type, file_name), and
 *   - "_meta" settings, most importantly "openai/fileParams", which tells ChatGPT
 *     "this input is a file, please send me a link to the file the user attached".
 * So we describe each tool ourselves: a name, a description, an input schema (the JSON
 * that says which inputs the tool accepts), and the Java code to run when it's called.
 *
 * The "annotations" on each tool are hints ChatGPT uses to decide whether to ask the user
 * before running it. The values in order are: title, readOnly, destructive, idempotent,
 * openWorld, returnDirect. OpenAI's review rules (section 6.3) say how each must be set.
 *
 * Spring AI looks for one bean that is a List of tool specifications and publishes every
 * tool in it on /mcp. That's the pdfTableTools() method below.
 */
@Configuration
public class McpToolConfig {

    private static final Logger log = LoggerFactory.getLogger(McpToolConfig.class);

    // ------------------------------------------------------------------ find_tables

    static final String FIND_TABLES_DESCRIPTION = """
            Use this when the user wants to convert a PDF to Excel, pull or copy a table out of a PDF, \
            or get a statement, invoice or report from a PDF into a spreadsheet. \
            Finds every table in the attached PDF and returns, for each one, its page, its size and its first 5 rows \
            as a preview, plus a document_id. Show the user the preview, then call export_tables with that \
            document_id to make the Excel file. Works on PDFs with selectable text; scanned images are not supported yet. \
            Not for medical records.""";

    static final String FIND_TABLES_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "pdf": {
                  "type": "object",
                  "description": "The PDF file the user attached.",
                  "properties": {
                    "download_url": { "type": "string", "description": "Link to download the file." },
                    "file_id":      { "type": "string", "description": "ChatGPT's id for the file." },
                    "mime_type":    { "type": "string", "description": "The file type, e.g. application/pdf." },
                    "file_name":    { "type": "string", "description": "The file's name." }
                  },
                  "required": ["download_url", "file_id"]
                },
                "pages": {
                  "type": "string",
                  "description": "Optional. Which pages to scan, e.g. \\"3-7\\" or \\"1,4,10-12\\". Leave out to scan every page (up to 50)."
                }
              },
              "required": ["pdf"]
            }
            """;

    // ------------------------------------------------------------------ export_tables

    static final String EXPORT_TABLES_DESCRIPTION = """
            Use this after find_tables to give the user a downloadable spreadsheet of the tables. \
            Builds an Excel .xlsx file (one sheet per table by default, or every table on one sheet) or a .csv file, \
            and returns a download link that works for 1 hour. Numbers like 1,234.50 or (500) become real numbers \
            the user can add up. Pass the same pages value you used for find_tables, so the table numbers match.""";

    static final String EXPORT_TABLES_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "document_id": {
                  "type": "string",
                  "description": "The document_id that find_tables returned."
                },
                "pages": {
                  "type": "string",
                  "description": "Optional. The same page range used for find_tables, e.g. \\"3-7\\"."
                },
                "tables": {
                  "type": "array",
                  "items": { "type": "integer", "minimum": 1 },
                  "description": "Optional. Which table numbers to include, e.g. [1, 3]. Leave out to include every table."
                },
                "layout": {
                  "type": "string",
                  "enum": ["separate_sheets", "one_sheet"],
                  "description": "separate_sheets (default) puts each table on its own sheet; one_sheet stacks them on one sheet."
                },
                "format": {
                  "type": "string",
                  "enum": ["xlsx", "csv"],
                  "description": "xlsx (default) for Excel, or csv."
                }
              },
              "required": ["document_id"]
            }
            """;

    /** The list Spring AI publishes. Add a new tool here and it appears in ChatGPT. */
    @Bean
    public List<SyncToolSpecification> pdfTableTools(PdfTableService service, JsonMapper jsonMapper) {
        return List.of(findTablesTool(service, jsonMapper), exportTablesTool(service, jsonMapper));
    }

    SyncToolSpecification findTablesTool(PdfTableService service, JsonMapper jsonMapper) {
        Tool tool = Tool.builder()
                .name("find_tables")
                .title("Find tables in a PDF")
                .description(FIND_TABLES_DESCRIPTION)
                .inputSchema(readJson(jsonMapper, FIND_TABLES_SCHEMA))
                .annotations(new ToolAnnotations("Find tables in a PDF",
                        true,    // readOnly: it only reads the PDF and returns a preview
                        false,   // destructive: nothing is deleted or overwritten
                        true,    // idempotent: the same PDF gives the same answer every time
                        false,   // openWorld: it only touches the file the user attached
                        null))
                .meta(Map.of(
                        // This is the line that makes ChatGPT pass the attached PDF to us.
                        "openai/fileParams", List.of("pdf"),
                        "openai/toolInvocation/invoking", "Finding tables in your PDF…",
                        "openai/toolInvocation/invoked", "Found the tables"))
                .build();

        return SyncToolSpecification.builder()
                .tool(tool)
                .callHandler((exchange, request) -> runSafely("find_tables", () -> {
                    Map<String, Object> args = argumentsOf(request);
                    Map<String, Object> pdf = asMap(args.get("pdf"));
                    PdfSource source = new PdfSource(
                            asString(pdf.get("download_url")),
                            asString(pdf.get("file_name")),
                            null);
                    Map<String, Object> answer = service.findTables(source, asString(args.get("pages")));
                    return CallToolResult.builder()
                            .addTextContent(ToolReplyText.forFindTables(answer))
                            .structuredContent(answer)
                            .build();
                }))
                .build();
    }

    SyncToolSpecification exportTablesTool(PdfTableService service, JsonMapper jsonMapper) {
        Tool tool = Tool.builder()
                .name("export_tables")
                .title("Export tables to Excel")
                .description(EXPORT_TABLES_DESCRIPTION)
                .inputSchema(readJson(jsonMapper, EXPORT_TABLES_SCHEMA))
                .annotations(new ToolAnnotations("Export tables to Excel",
                        false,   // readOnly: false, because it creates a new file (OpenAI's rule 6.3)
                        false,   // destructive: it only adds a file, it never deletes or overwrites
                        false,   // idempotent: each call makes a new file with a new link
                        false,   // openWorld: it only works on the user's own document
                        null))
                .meta(Map.of(
                        "openai/toolInvocation/invoking", "Building your spreadsheet…",
                        "openai/toolInvocation/invoked", "Spreadsheet ready"))
                .build();

        return SyncToolSpecification.builder()
                .tool(tool)
                .callHandler((exchange, request) -> runSafely("export_tables", () -> {
                    Map<String, Object> args = argumentsOf(request);
                    PdfSource source = new PdfSource(null, null, asString(args.get("document_id")));
                    if (source.documentId() == null || source.documentId().isBlank()) {
                        throw new IllegalArgumentException("Call find_tables first, then pass its document_id here.");
                    }
                    Map<String, Object> answer = service.exportTables(
                            source,
                            asString(args.get("pages")),
                            asIntegerList(args.get("tables")),
                            ExportLayout.fromText(asString(args.get("layout"))),
                            asString(args.get("format")));
                    return CallToolResult.builder()
                            .addTextContent(ToolReplyText.forExport(answer))
                            .structuredContent(answer)
                            .build();
                }))
                .build();
    }

    // ------------------------------------------------------------------ shared helpers

    /** A piece of tool code that may throw an exception. */
    @FunctionalInterface
    interface ToolWork {
        CallToolResult run() throws Exception;
    }

    /**
     * Runs the tool and turns any problem into a polite error reply, so ChatGPT can explain it
     * to the user instead of the whole request failing.
     */
    static CallToolResult runSafely(String toolName, ToolWork work) {
        try {
            return work.run();
        } catch (IllegalArgumentException e) {
            // Our own checks (wrong page range, file too big, ...). The message is written for the user.
            return errorResult(e.getMessage());
        } catch (Exception e) {
            // Something unexpected. Log the details for us, give the user a short message.
            log.error("{} failed", toolName, e);
            return errorResult("Something went wrong while reading this PDF. Please try again, or try a different file.");
        }
    }

    private static CallToolResult errorResult(String message) {
        return CallToolResult.builder().addTextContent(message).isError(true).build();
    }

    private static Map<String, Object> readJson(JsonMapper jsonMapper, String json) {
        return jsonMapper.readValue(json, new TypeReference<Map<String, Object>>() { });
    }

    private static Map<String, Object> argumentsOf(CallToolRequest request) {
        return request.arguments() == null ? Map.of() : request.arguments();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object value) {
        if (value instanceof Map<?, ?> map) {
            return (Map<String, Object>) map;
        }
        throw new IllegalArgumentException("Please attach a PDF file.");
    }

    private static String asString(Object value) {
        return value == null ? null : value.toString();
    }

    /** JSON numbers can arrive as Integer, Long or Double, so we accept any Number. */
    private static List<Integer> asIntegerList(Object value) {
        List<Integer> numbers = new ArrayList<>();
        if (value instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Number number) {
                    numbers.add(number.intValue());
                } else if (item != null) {
                    try {
                        numbers.add(Integer.parseInt(item.toString().trim()));
                    } catch (NumberFormatException e) {
                        throw new IllegalArgumentException("Table numbers must be whole numbers, like [1, 3].");
                    }
                }
            }
        }
        return numbers;
    }
}
