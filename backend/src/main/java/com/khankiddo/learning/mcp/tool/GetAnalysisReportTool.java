package com.khankiddo.learning.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.khankiddo.learning.config.McpProperties;
import com.khankiddo.learning.dto.conversation.ConversationAnalysisDetailDto;
import com.khankiddo.learning.exception.BadRequestException;
import com.khankiddo.learning.mcp.McpAnalysisReportFormatter;
import com.khankiddo.learning.memory.dto.AnalysisMemoryInsightsResponse;
import com.khankiddo.learning.memory.service.MemoryInsightService;
import com.khankiddo.learning.security.SecurityUtils;
import com.khankiddo.learning.service.conversation.ConversationAnalysisService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
public class GetAnalysisReportTool implements McpTool {

    private final ConversationAnalysisService conversationAnalysisService;
    private final MemoryInsightService memoryInsightService;
    private final McpAnalysisReportFormatter reportFormatter;
    private final McpProperties mcpProperties;

    @Override
    public String name() {
        return "get_analysis_report";
    }

    @Override
    public String description() {
        return "Fetch a compact Khan Kiddo diagnosis report by analysisId, including scores, "
                + "Top 1-3 habit action cards, Chinese-to-English expressions, and sentence rewrites.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("analysisId", Map.of(
                "type", "string",
                "description", "Analysis report ID owned by the authenticated user."
        ));
        properties.put("maxSentenceItems", Map.of(
                "type", "integer",
                "minimum", 1,
                "maximum", 50,
                "description", "Maximum number of sentence feedback items to return."
        ));
        return Map.of(
                "type", "object",
                "properties", properties,
                "required", List.of("analysisId"),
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
        if (arguments == null || !arguments.hasNonNull("analysisId")) {
            throw new BadRequestException("缺少必需参数 analysisId");
        }
        String analysisId = arguments.get("analysisId").asText().trim();
        if (!StringUtils.hasText(analysisId)) {
            throw new BadRequestException("analysisId 不能为空");
        }
        int maxItems = arguments.hasNonNull("maxSentenceItems")
                ? Math.max(1, Math.min(arguments.get("maxSentenceItems").asInt(), 50))
                : mcpProperties.getMaxDetailItems();
        ConversationAnalysisDetailDto detail = conversationAnalysisService.getDetail(analysisId);
        AnalysisMemoryInsightsResponse insights = null;
        try {
            insights = memoryInsightService.getAnalysisInsights(SecurityUtils.requireUserId(), analysisId);
        } catch (Exception ex) {
            log.debug("MCP memory insights skipped analysisId={}: {}", analysisId, ex.getMessage());
        }
        return reportFormatter.formatDetail(detail, maxItems, insights);
    }
}
