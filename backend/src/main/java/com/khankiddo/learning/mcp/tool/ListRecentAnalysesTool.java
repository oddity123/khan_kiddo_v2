package com.khankiddo.learning.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.khankiddo.learning.config.McpProperties;
import com.khankiddo.learning.dto.conversation.ConversationAnalysisListResponse;
import com.khankiddo.learning.mcp.McpAnalysisReportFormatter;
import com.khankiddo.learning.service.conversation.ConversationAnalysisService;
import com.khankiddo.learning.util.TextSupport;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class ListRecentAnalysesTool implements McpTool {

    private final ConversationAnalysisService conversationAnalysisService;
    private final McpAnalysisReportFormatter reportFormatter;
    private final McpProperties mcpProperties;

    @Override
    public String name() {
        return "list_recent_analyses";
    }

    @Override
    public String description() {
        return "List the authenticated user's recent Khan Kiddo conversation analysis reports with scores and previews.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("limit", Map.of(
                "type", "integer",
                "minimum", 1,
                "maximum", mcpProperties.getMaxRecentAnalysesLimit(),
                "description", "Number of recent reports to return (default " + mcpProperties.getDefaultRecentAnalysesLimit() + ")."
        ));
        properties.put("keyword", Map.of(
                "type", "string",
                "description", "Optional keyword to filter analysis transcripts."
        ));
        return Map.of(
                "type", "object",
                "properties", properties,
                "additionalProperties", false
        );
    }

    @Override
    public Map<String, Object> annotations() {
        return Map.of(
                "readOnlyHint", true,
                "idempotentHint", true,
                "destructiveHint", false,
                "openWorldHint", false
        );
    }

    @Override
    public Object execute(JsonNode arguments) {
        int defaultLimit = mcpProperties.getDefaultRecentAnalysesLimit();
        int maxLimit = mcpProperties.getMaxRecentAnalysesLimit();
        int limit = arguments != null && arguments.hasNonNull("limit")
                ? Math.max(1, Math.min(arguments.get("limit").asInt(defaultLimit), maxLimit))
                : defaultLimit;
        String keyword = arguments != null && arguments.hasNonNull("keyword")
                ? TextSupport.trimToNull(arguments.get("keyword").asText())
                : null;

        ConversationAnalysisListResponse resp = conversationAnalysisService.list(1, limit, keyword);
        List<Map<String, Object>> records = (resp.getRecords() != null ? resp.getRecords() : List.<ConversationAnalysisListResponse.SummaryRow>of())
                .stream()
                .map(row -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("analysisId", row.getAnalysisId());
                    m.put("status", row.getStatus());
                    m.put("createdAt", row.getCreatedAt());
                    m.put("performanceScore", row.getPerformanceScore());
                    m.put("dimensionScores", reportFormatter.formatDimensionScores(row.getDimensionScores()));
                    m.put("preview", row.getPreview());
                    m.put("reportUrl", reportFormatter.formatReportUrl(row.getAnalysisId()));
                    return m;
                })
                .toList();

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("total", resp.getTotal());
        out.put("records", records);
        return out;
    }
}
