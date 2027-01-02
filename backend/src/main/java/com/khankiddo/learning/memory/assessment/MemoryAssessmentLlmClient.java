package com.khankiddo.learning.memory.assessment;

import com.khankiddo.learning.llm.LlmModelCatalog;
import com.khankiddo.learning.llm.LlmTaskRoles;
import com.khankiddo.learning.llm.ResolvedLlmModel;
import com.khankiddo.learning.llm.StructuredJsonResponseFormat;
import com.khankiddo.learning.llm.StructuredLlmCall;
import com.khankiddo.learning.llm.StructuredLlmInvoker;
import com.khankiddo.learning.llm.StructuredOutputContract;
import com.khankiddo.learning.memory.domain.WeaknessMemory;
import com.khankiddo.learning.model.ConversationAnalysisItem;
import com.khankiddo.learning.prompt.PromptLoader;
import com.khankiddo.learning.util.SchemaLoader;
import com.khankiddo.learning.util.TextSupport;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * 单次结构化 LLM 调用：针对本场对话评估指定目标薄弱点的掌握表现（不直接改状态，由 Java 聚合）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MemoryAssessmentLlmClient {

    public static final String STAGE_MEMORY_ASSESSMENT = "memory_assessment";
    public static final StructuredOutputContract CONTRACT = StructuredOutputContract.standard(
            "memory-assessment",
            StructuredJsonResponseFormat.MEMORY_ASSESSMENT_SCHEMA_NAME,
            SchemaLoader::getMemoryAssessmentSchema,
            "键为 evaluations（数组）");

    private final StructuredLlmInvoker structuredLlmInvoker;
    private final LlmModelCatalog modelCatalog;
    private final PromptLoader promptLoader;

    public List<MemoryAssessmentResult.EvaluationDto> evaluate(AssessmentPromptContext context) {
        if (context == null
                || CollectionUtils.isEmpty(context.targets())
                || !StringUtils.hasText(context.cleanedTranscript())) {
            return List.of();
        }
        ResolvedLlmModel model = modelCatalog.resolveForTask(LlmTaskRoles.MEMORY_ASSESSMENT);
        try {
            String userPrompt = promptLoader.fillTemplate(
                    promptLoader.getMemoryAssessmentTemplate(),
                    "context",
                    buildContextBlock(context));
            MemoryAssessmentResult parsed = structuredLlmInvoker.invoke(
                    StructuredLlmCall.<MemoryAssessmentResult>builder()
                            .stage(STAGE_MEMORY_ASSESSMENT)
                            .contract(CONTRACT)
                            .model(model)
                            .baseSystemPrompt(promptLoader.getSystemPromptMemoryAssessment())
                            .userPrompt(userPrompt)
                            .responseType(MemoryAssessmentResult.class)
                            .build());
            return parsed == null || CollectionUtils.isEmpty(parsed.getEvaluations())
                    ? List.of()
                    : parsed.getEvaluations();
        } catch (Exception ex) {
            log.warn("memory assessment LLM failed analysisId={}: {}",
                    context.analysisId(), ex.getMessage(), ex);
            return List.of();
        }
    }

    private static String buildContextBlock(AssessmentPromptContext context) {
        StringBuilder sb = new StringBuilder();
        sb.append("## 待评估目标薄弱点列表\n");
        for (AssessmentTarget target : context.targets()) {
            WeaknessMemory memory = target.memory();
            sb.append("- targetMemoryId=").append(memory.getId())
                    .append(" | pointId=").append(TextSupport.nullToEmpty(memory.getPointId()))
                    .append(" | type=").append(TextSupport.nullToEmpty(memory.getMemoryType()))
                    .append(" | title=").append(TextSupport.nullToEmpty(memory.getTitle()));
            if (StringUtils.hasText(memory.getTriggerCue())) {
                sb.append(" | triggerCue=").append(memory.getTriggerCue());
            }
            if (StringUtils.hasText(memory.getCanonicalBad())) {
                sb.append(" | canonicalBad=").append(memory.getCanonicalBad());
            }
            sb.append(" | hasActivePracticeSession=").append(target.hasActiveSession())
                    .append('\n');
            if (!CollectionUtils.isEmpty(target.stage2Errors())) {
                sb.append("  Stage2 已检出同点错句：\n");
                for (ConversationAnalysisItem err : target.stage2Errors()) {
                    sb.append("  * ").append(TextSupport.nullToEmpty(err.getOriginalSentence()))
                            .append(" -> ").append(TextSupport.nullToEmpty(err.getSuggestion()))
                            .append('\n');
                }
            }
        }
        sb.append("\n## 本场对话实录（已剔除注入的开场模板）\n");
        sb.append(context.cleanedTranscript());
        return sb.toString().trim();
    }

    public record AssessmentTarget(
            WeaknessMemory memory,
            boolean hasActiveSession,
            List<ConversationAnalysisItem> stage2Errors
    ) {
    }

    public record AssessmentPromptContext(
            String analysisId,
            List<AssessmentTarget> targets,
            String cleanedTranscript
    ) {
    }
}
