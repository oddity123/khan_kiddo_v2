package com.khankiddo.learning.memory.consolidation;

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
 * 单次结构化 LLM 调用：将本场错句与已有微习惯列表归并为 ADD / MERGE / UPDATE / NOOP 操作。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MemoryConsolidationLlmClient {

    public static final String STAGE_MEMORY_CONSOLIDATION = "memory_consolidation";
    public static final StructuredOutputContract CONTRACT = StructuredOutputContract.standard(
            "memory-consolidation",
            StructuredJsonResponseFormat.MEMORY_CONSOLIDATION_SCHEMA_NAME,
            SchemaLoader::getMemoryConsolidationSchema,
            "键为 operations（数组）");

    private final StructuredLlmInvoker structuredLlmInvoker;
    private final LlmModelCatalog modelCatalog;
    private final PromptLoader promptLoader;

    public List<MemoryConsolidationResult.OperationDto> consolidate(
            MemoryConsolidationContextPrefetcher.ConsolidationContext context) {
        if (context == null || context.trackableItemsById() == null || context.trackableItemsById().isEmpty()) {
            return List.of();
        }
        ResolvedLlmModel model = modelCatalog.resolveForTask(LlmTaskRoles.MEMORY_CONSOLIDATION);
        try {
            String userPrompt = promptLoader.fillTemplate(
                    promptLoader.getMemoryConsolidationTemplate(),
                    "context",
                    buildContextBlock(context));
            MemoryConsolidationResult parsed = structuredLlmInvoker.invoke(
                    StructuredLlmCall.<MemoryConsolidationResult>builder()
                            .stage(STAGE_MEMORY_CONSOLIDATION)
                            .contract(CONTRACT)
                            .model(model)
                            .baseSystemPrompt(promptLoader.getSystemPromptMemoryConsolidation())
                            .userPrompt(userPrompt)
                            .responseType(MemoryConsolidationResult.class)
                            .build());
            return parsed == null || CollectionUtils.isEmpty(parsed.getOperations())
                    ? List.of()
                    : parsed.getOperations();
        } catch (Exception ex) {
            log.warn("memory consolidation LLM failed analysisId={}: {}",
                    context.analysisId(), ex.getMessage());
            return List.of();
        }
    }

    static String buildContextBlock(MemoryConsolidationContextPrefetcher.ConsolidationContext context) {
        StringBuilder sb = new StringBuilder();
        sb.append("## 已有口语微习惯列表（NEW / ACTIVE / PRACTICING）\n");
        if (CollectionUtils.isEmpty(context.existingMemories())) {
            sb.append("（暂无已有微习惯）\n");
        } else {
            for (WeaknessMemory memory : context.existingMemories()) {
                sb.append("- [id=").append(memory.getId())
                        .append("] status=").append(TextSupport.nullToEmpty(memory.getStatus()))
                        .append(" | pointId=").append(TextSupport.nullToEmpty(memory.getPointId()))
                        .append(" | hitCount=").append(memory.getHitCount() == null ? 0 : memory.getHitCount())
                        .append(" | title=").append(TextSupport.nullToEmpty(memory.getTitle()));
                if (StringUtils.hasText(memory.getTriggerCue())) {
                    sb.append(" | triggerCue=").append(memory.getTriggerCue());
                }
                if (StringUtils.hasText(memory.getCanonicalBad())) {
                    sb.append(" | canonicalBad=").append(memory.getCanonicalBad());
                }
                sb.append('\n');
            }
        }

        sb.append("\n## 本场待归并错句（含唯一 itemId）\n");
        for (ConversationAnalysisItem item : context.trackableItemsById().values()) {
            sb.append("- [itemId=").append(item.getId())
                    .append("] pointId=").append(TextSupport.nullToEmpty(item.getPointId()))
                    .append(" | original=").append(TextSupport.nullToEmpty(item.getOriginalSentence()))
                    .append(" | errorPoint=").append(TextSupport.nullToEmpty(item.getErrorPoint()))
                    .append(" | suggestion=").append(TextSupport.nullToEmpty(item.getSuggestion()))
                    .append('\n');
        }

        if (!CollectionUtils.isEmpty(context.crossSessionExamples())) {
            sb.append("\n## 跨场相似历史错句参考（仅辅助判断复发，勿把以下句填入 itemIds）\n");
            for (String example : context.crossSessionExamples()) {
                sb.append("- ").append(example).append('\n');
            }
        }
        return sb.toString().trim();
    }
}
