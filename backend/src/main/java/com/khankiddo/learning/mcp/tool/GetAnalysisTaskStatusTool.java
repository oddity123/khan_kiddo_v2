package com.khankiddo.learning.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.khankiddo.learning.analysistask.AnalysisTaskService;
import com.khankiddo.learning.analysistask.AnalysisTaskStatus;
import com.khankiddo.learning.analysistask.dto.AnalysisTaskResponse;
import com.khankiddo.learning.config.McpProperties;
import com.khankiddo.learning.dto.conversation.ConversationAnalysisDetailDto;
import com.khankiddo.learning.exception.BadRequestException;
import com.khankiddo.learning.mcp.McpAnalysisReportFormatter;
import com.khankiddo.learning.service.conversation.ConversationAnalysisService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class GetAnalysisTaskStatusTool implements McpTool {

    private final AnalysisTaskService analysisTaskService;
    private final ConversationAnalysisService conversationAnalysisService;
    private final McpAnalysisReportFormatter reportFormatter;
    private final McpProperties mcpProperties;

    @Override
    public String name() {
        return "get_analysis_task_status";
    }

    @Override
    public String description() {
        return "Check the status of a Khan Kiddo conversation analysis task. "
                + "When status is SUCCEEDED, optionally returns the compact diagnosis report summary.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("taskId", Map.of(
                "type", "string",
                "description", "Task ID returned by submit_conversation_analysis."
        ));
        properties.put("includeReportSummary", Map.of(
                "type", "boolean",
                "description", "When true (default), attaches reportSummary automatically if task succeeded."
        ));
        properties.put("maxSentenceItems", Map.of(
                "type", "integer",
                "minimum", 1,
                "maximum", 50,
                "description", "Maximum number of sentence feedback items to include in reportSummary."
        ));
        return Map.of(
                "type", "object",
                "properties", properties,
                "required", List.of("taskId"),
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
        if (arguments == null || !arguments.hasNonNull("taskId")) {
            throw new BadRequestException("缺少必需参数 taskId");
        }
        String taskId = arguments.get("taskId").asText().trim();
        if (!StringUtils.hasText(taskId)) {
            throw new BadRequestException("taskId 不能为空");
        }
        boolean includeSummary = !arguments.hasNonNull("includeReportSummary")
                || arguments.get("includeReportSummary").asBoolean(true);
        int maxItems = arguments.hasNonNull("maxSentenceItems")
                ? Math.max(1, Math.min(arguments.get("maxSentenceItems").asInt(), 50))
                : mcpProperties.getMaxDetailItems();

        AnalysisTaskResponse task = analysisTaskService.getOwned(taskId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("taskId", task.getTaskId());
        out.put("status", task.getStatus());
        if (StringUtils.hasText(task.getAnalysisId())) {
            out.put("analysisId", task.getAnalysisId());
            out.put("reportUrl", reportFormatter.formatReportUrl(task.getAnalysisId()));
        }
        if (StringUtils.hasText(task.getErrorMessage())) {
            out.put("errorMessage", task.getErrorMessage());
        }
        out.put("createdAt", task.getCreatedAt());
        out.put("startedAt", task.getStartedAt());
        out.put("finishedAt", task.getFinishedAt());

        if (includeSummary
                && AnalysisTaskStatus.SUCCEEDED.equals(task.getStatus())
                && StringUtils.hasText(task.getAnalysisId())) {
            ConversationAnalysisDetailDto detail = conversationAnalysisService.getDetail(task.getAnalysisId());
            out.put("reportSummary", reportFormatter.formatDetail(detail, maxItems));
        }
        return out;
    }
}
