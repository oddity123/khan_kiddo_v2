package com.khankiddo.learning.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.khankiddo.learning.analysistask.AnalysisTaskService;
import com.khankiddo.learning.analysistask.dto.AnalysisTaskResponse;
import com.khankiddo.learning.analysistask.dto.CreateAnalysisTaskRequest;
import com.khankiddo.learning.config.AnalysisTaskProperties;
import com.khankiddo.learning.exception.BadRequestException;
import com.khankiddo.learning.mcp.McpAnalysisReportFormatter;
import com.khankiddo.learning.util.TextSupport;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class SubmitConversationAnalysisTool implements McpTool {

    private static final String SOURCE_TYPE = "chatgpt_mcp";

    private final AnalysisTaskService analysisTaskService;
    private final AnalysisTaskProperties analysisTaskProperties;
    private final McpAnalysisReportFormatter reportFormatter;

    @Override
    public String name() {
        return "submit_conversation_analysis";
    }

    @Override
    public String description() {
        return "Submit an English speaking conversation transcript to Khan Kiddo for asynchronous diagnosis. "
                + "Pass the verbatim transcript using 'User:' and 'Assistant:' labels without pre-correcting user mistakes.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("conversationContent", Map.of(
                "type", "string",
                "description", "Full verbatim conversation transcript (e.g. 'User: ...\\n\\nAssistant: ...'). Do not correct errors before submitting."
        ));
        properties.put("sourceConversationId", Map.of(
                "type", "string",
                "description", "Optional external conversation identifier for idempotent deduplication."
        ));
        properties.put("modelId", Map.of(
                "type", "string",
                "description", "Optional Khan Kiddo analysis model ID."
        ));
        return Map.of(
                "type", "object",
                "properties", properties,
                "required", List.of("conversationContent"),
                "additionalProperties", false
        );
    }

    @Override
    public Map<String, Object> annotations() {
        return Map.of(
                "readOnlyHint", false,
                "idempotentHint", true,
                "destructiveHint", false,
                "openWorldHint", false
        );
    }

    @Override
    public Object execute(JsonNode arguments) {
        if (arguments == null || !arguments.hasNonNull("conversationContent")) {
            throw new BadRequestException("缺少必需参数 conversationContent");
        }
        String content = arguments.get("conversationContent").asText();
        if (!StringUtils.hasText(content)) {
            throw new BadRequestException("conversationContent 不能为空");
        }
        CreateAnalysisTaskRequest req = new CreateAnalysisTaskRequest();
        req.setConversationContent(content);
        req.setSourceType(SOURCE_TYPE);
        if (arguments.hasNonNull("sourceConversationId")) {
            req.setSourceConversationId(TextSupport.trimToNull(arguments.get("sourceConversationId").asText()));
        }
        if (arguments.hasNonNull("modelId")) {
            req.setModelId(TextSupport.trimToNull(arguments.get("modelId").asText()));
        }

        AnalysisTaskResponse task = analysisTaskService.create(req);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("taskId", task.getTaskId());
        out.put("status", task.getStatus());
        out.put("sourceType", task.getSourceType());
        if (StringUtils.hasText(task.getSourceConversationId())) {
            out.put("sourceConversationId", task.getSourceConversationId());
        }
        if (StringUtils.hasText(task.getAnalysisId())) {
            out.put("analysisId", task.getAnalysisId());
            out.put("reportUrl", reportFormatter.formatReportUrl(task.getAnalysisId()));
        }
        out.put("pollIntervalMs", analysisTaskProperties.getPollIntervalMs());
        out.put("nextStep", StringUtils.hasText(task.getAnalysisId())
                ? "Call get_analysis_report with analysisId to read the diagnosis report."
                : "Poll get_analysis_task_status with taskId until status is SUCCEEDED or FAILED.");
        return out;
    }
}
