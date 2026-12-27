package com.khankiddo.learning.mcp;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.khankiddo.learning.config.McpProperties;
import com.khankiddo.learning.exception.BadRequestException;
import com.khankiddo.learning.exception.ForbiddenException;
import com.khankiddo.learning.exception.TooManyRequestsException;
import com.khankiddo.learning.exception.UnauthorizedException;
import com.khankiddo.learning.mcp.tool.McpTool;
import com.khankiddo.learning.mcp.tool.McpToolRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class McpJsonRpcService {

    public static final String DEFAULT_PROTOCOL_VERSION = "2025-03-26";
    private static final String CONVERSATION_REVIEW_PROMPT = "conversation-review";
    private static final String FALLBACK_INSTRUCTIONS = "Use Khan Kiddo tools to submit verbatim English speaking conversations "
            + "for diagnosis, poll asynchronous task status, and retrieve structured reports.";
    private static final List<String> SUPPORTED_PROTOCOL_VERSIONS = List.of(
            "2025-06-18",
            "2025-03-26",
            "2024-11-05"
    );
    private static final String JSONRPC_VERSION = "2.0";

    private final McpProperties mcpProperties;
    private final McpToolRegistry toolRegistry;
    private final ObjectMapper objectMapper;
    private final String serverInstructions = loadServerInstructions();

    public Optional<Map<String, Object>> handle(JsonNode request) {
        if (!mcpProperties.isEnabled()) {
            throw new ForbiddenException("MCP 服务暂未开放");
        }
        if (request == null || !request.isObject()) {
            return Optional.of(errorResponse(null, -32600, "Invalid Request"));
        }
        JsonNode idNode = request.get("id");
        boolean hasId = idNode != null && !idNode.isMissingNode();
        String method = request.hasNonNull("method") ? request.get("method").asText() : null;
        if (!JSONRPC_VERSION.equals(request.path("jsonrpc").asText()) || !StringUtils.hasText(method)) {
            return Optional.of(errorResponse(hasId ? idNode : null, -32600, "Invalid Request"));
        }

        if (!hasId || method.startsWith("notifications/")) {
            return Optional.empty();
        }

        JsonNode params = request.get("params");
        return switch (method) {
            case "initialize" -> Optional.of(resultResponse(idNode, handleInitialize(params)));
            case "ping" -> Optional.of(resultResponse(idNode, Map.of()));
            case "tools/list" -> Optional.of(resultResponse(idNode, Map.of("tools", toolRegistry.listToolDefinitions())));
            case "tools/call" -> Optional.of(handleToolCall(idNode, params));
            case "prompts/list" -> Optional.of(resultResponse(idNode, handlePromptsList()));
            case "prompts/get" -> Optional.of(handlePromptsGet(idNode, params));
            default -> Optional.of(errorResponse(idNode, -32601, "Method not found: " + method));
        };
    }

    public Map<String, Object> parseError() {
        return errorResponse(null, -32700, "Parse error");
    }

    private Map<String, Object> handleInitialize(JsonNode params) {
        String requestedVersion = params != null && params.hasNonNull("protocolVersion")
                ? params.get("protocolVersion").asText()
                : DEFAULT_PROTOCOL_VERSION;
        String negotiatedVersion = SUPPORTED_PROTOCOL_VERSIONS.contains(requestedVersion)
                ? requestedVersion
                : DEFAULT_PROTOCOL_VERSION;

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("protocolVersion", negotiatedVersion);
        Map<String, Object> capabilities = new LinkedHashMap<>();
        capabilities.put("tools", Map.of("listChanged", false));
        capabilities.put("prompts", Map.of("listChanged", false));
        result.put("capabilities", capabilities);
        result.put("serverInfo", Map.of(
                "name", "khan-kiddo-mcp",
                "version", "1.0.0"
        ));
        result.put("instructions", serverInstructions);
        return result;
    }

    private Map<String, Object> handlePromptsList() {
        Map<String, Object> focusArg = new LinkedHashMap<>();
        focusArg.put("name", "focus");
        focusArg.put("description", "Optional review focus (e.g., past tense, natural phrasing, or recent history).");
        focusArg.put("required", false);

        Map<String, Object> prompt = new LinkedHashMap<>();
        prompt.put("name", CONVERSATION_REVIEW_PROMPT);
        prompt.put("description", "Submit verbatim English speaking conversation to Khan Kiddo, poll diagnosis, and output a structured Chinese review report.");
        prompt.put("arguments", List.of(focusArg));
        return Map.of("prompts", List.of(prompt));
    }

    private Map<String, Object> handlePromptsGet(JsonNode idNode, JsonNode params) {
        if (params == null || !params.hasNonNull("name")) {
            return errorResponse(idNode, -32602, "Invalid params: missing prompt name");
        }
        String name = params.get("name").asText();
        if (!CONVERSATION_REVIEW_PROMPT.equals(name)) {
            return errorResponse(idNode, -32602, "Unknown prompt: " + name);
        }
        String focus = params.has("arguments") && params.get("arguments").hasNonNull("focus")
                ? params.get("arguments").get("focus").asText().trim()
                : "";
        String text = StringUtils.hasText(focus)
                ? serverInstructions + "\n\nAdditional user focus: " + focus
                : serverInstructions;

        Map<String, Object> message = Map.of(
                "role", "user",
                "content", Map.of("type", "text", "text", text)
        );
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("description", "Khan Kiddo conversation review workflow instructions.");
        result.put("messages", List.of(message));
        return resultResponse(idNode, result);
    }

    private static String loadServerInstructions() {
        ClassPathResource resource = new ClassPathResource("mcp/server-instructions.txt");
        try {
            return resource.getContentAsString(StandardCharsets.UTF_8).trim();
        } catch (IOException ex) {
            log.warn("Failed to load mcp/server-instructions.txt, using fallback", ex);
            return FALLBACK_INSTRUCTIONS;
        }
    }

    private Map<String, Object> handleToolCall(JsonNode idNode, JsonNode params) {
        if (params == null || !params.hasNonNull("name")) {
            return errorResponse(idNode, -32602, "Invalid params: missing tool name");
        }
        String toolName = params.get("name").asText();
        Optional<McpTool> toolOpt = toolRegistry.find(toolName);
        if (toolOpt.isEmpty()) {
            return errorResponse(idNode, -32602, "Unknown tool: " + toolName);
        }
        JsonNode arguments = params.get("arguments");
        try {
            Object toolResult = toolOpt.get().execute(arguments);
            String jsonText = toJson(toolResult);
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("content", List.of(Map.of("type", "text", "text", jsonText)));
            payload.put("structuredContent", toolResult);
            payload.put("isError", false);
            return resultResponse(idNode, payload);
        } catch (BadRequestException | ForbiddenException | TooManyRequestsException | UnauthorizedException ex) {
            return resultResponse(idNode, toolErrorPayload(ex.getMessage()));
        } catch (Exception ex) {
            log.error("MCP tool execution failed tool={}", toolName, ex);
            return resultResponse(idNode, toolErrorPayload("工具执行失败，请稍后重试"));
        }
    }

    private Map<String, Object> toolErrorPayload(String message) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("content", List.of(Map.of("type", "text", "text", message != null ? message : "请求失败")));
        payload.put("isError", true);
        return payload;
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize MCP tool result", ex);
        }
    }

    private Map<String, Object> resultResponse(JsonNode idNode, Object result) {
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("jsonrpc", JSONRPC_VERSION);
        resp.put("id", idNode);
        resp.put("result", result);
        return resp;
    }

    private Map<String, Object> errorResponse(JsonNode idNode, int code, String message) {
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("jsonrpc", JSONRPC_VERSION);
        resp.put("id", idNode);
        resp.put("error", Map.of("code", code, "message", message));
        return resp;
    }
}
