package com.khankiddo.learning.memory.consolidation;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.khankiddo.learning.llm.LlmChatModelFactory;
import com.khankiddo.learning.llm.LlmModelCatalog;
import com.khankiddo.learning.llm.ResolvedLlmModel;
import com.khankiddo.learning.llm.StructuredJsonResponseFormat;
import com.khankiddo.learning.llm.StructuredOutputContract;
import com.khankiddo.learning.llm.StructuredOutputNegotiator;
import com.khankiddo.learning.log.ConversationAnalysisCallLog;
import com.khankiddo.learning.memory.domain.WeaknessMemory;
import com.khankiddo.learning.model.ConversationAnalysisItem;
import com.khankiddo.learning.prompt.PromptLoader;
import com.khankiddo.learning.util.SchemaLoader;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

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

    private final LlmChatModelFactory chatModelFactory;
    private final LlmModelCatalog modelCatalog;
    private final PromptLoader promptLoader;
    private final ObjectMapper objectMapper;
    private final StructuredOutputNegotiator outputNegotiator;

    public List<MemoryConsolidationResult.OperationDto> consolidate(
            MemoryConsolidationContextPrefetcher.ConsolidationContext context) {
        if (context == null || context.trackableItemsById() == null || context.trackableItemsById().isEmpty()) {
            return List.of();
        }
        ResolvedLlmModel model = modelCatalog.resolveOrDefault(null);
        long startedAt = System.currentTimeMillis();
        try {
            String userPrompt = promptLoader.fillTemplate(
                    promptLoader.getMemoryConsolidationTemplate(),
                    "context",
                    buildContextBlock(context));
            ChatModel chatModel = chatModelFactory.chat(model, CONTRACT);
            String systemPrompt = outputNegotiator.composeSystemPrompt(
                    promptLoader.getSystemPromptMemoryConsolidation(), model, CONTRACT);
            ChatRequest request = ChatRequest.builder()
                    .messages(SystemMessage.from(systemPrompt), UserMessage.from(userPrompt))
                    .build();
            ChatResponse response = chatModel.chat(request);
            String json = response.aiMessage().text();
            MemoryConsolidationResult parsed = objectMapper.readValue(json, MemoryConsolidationResult.class);
            ConversationAnalysisCallLog.record(
                    STAGE_MEMORY_CONSOLIDATION,
                    model.getId(),
                    1,
                    System.currentTimeMillis() - startedAt,
                    ConversationAnalysisCallLog.RESULT_OK);
            return parsed == null || CollectionUtils.isEmpty(parsed.getOperations())
                    ? List.of()
                    : parsed.getOperations();
        } catch (Exception ex) {
            ConversationAnalysisCallLog.record(
                    STAGE_MEMORY_CONSOLIDATION,
                    model != null ? model.getId() : null,
                    1,
                    System.currentTimeMillis() - startedAt,
                    ConversationAnalysisCallLog.resultOf(ex));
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
                        .append("] status=").append(nullToEmpty(memory.getStatus()))
                        .append(" | pointId=").append(nullToEmpty(memory.getPointId()))
                        .append(" | hitCount=").append(memory.getHitCount() == null ? 0 : memory.getHitCount())
                        .append(" | title=").append(nullToEmpty(memory.getTitle()));
                if (memory.getTriggerCue() != null && !memory.getTriggerCue().isBlank()) {
                    sb.append(" | triggerCue=").append(memory.getTriggerCue());
                }
                if (memory.getCanonicalBad() != null && !memory.getCanonicalBad().isBlank()) {
                    sb.append(" | canonicalBad=").append(memory.getCanonicalBad());
                }
                sb.append('\n');
            }
        }

        sb.append("\n## 本场待归并错句（含唯一 itemId）\n");
        for (ConversationAnalysisItem item : context.trackableItemsById().values()) {
            sb.append("- [itemId=").append(item.getId())
                    .append("] pointId=").append(nullToEmpty(item.getPointId()))
                    .append(" | original=").append(nullToEmpty(item.getOriginalSentence()))
                    .append(" | errorPoint=").append(nullToEmpty(item.getErrorPoint()))
                    .append(" | suggestion=").append(nullToEmpty(item.getSuggestion()))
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

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }
}
