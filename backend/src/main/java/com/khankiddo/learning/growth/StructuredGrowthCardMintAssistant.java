package com.khankiddo.learning.growth;

import com.khankiddo.learning.llm.LlmModelCatalog;
import com.khankiddo.learning.llm.LlmTaskRoles;
import com.khankiddo.learning.llm.ResolvedLlmModel;
import com.khankiddo.learning.llm.StructuredLlmCall;
import com.khankiddo.learning.llm.StructuredLlmInvoker;
import com.khankiddo.learning.llm.StructuredOutputContract;
import com.khankiddo.learning.log.ConversationAnalysisCallLog;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 基于统一结构化 LLM 内核的知识卡生成实现：
 * 通过 {@link LlmTaskRoles#GROWTH_CARD_MINT} 解析模型并经 {@link StructuredLlmInvoker} 协商结构化输出。
 */
@Component
@RequiredArgsConstructor
public class StructuredGrowthCardMintAssistant implements GrowthCardMintAssistant {

    public static final String STAGE_GROWTH_CARD_MINT = "growth-card-mint";
    public static final String SCHEMA_NAME = "growth_card_mint";
    public static final String SCHEMA_PATH = "schemas/growth-card-mint-schema.json";
    public static final StructuredOutputContract CONTRACT = StructuredOutputContract.forPath(
            LlmTaskRoles.GROWTH_CARD_MINT,
            SCHEMA_NAME,
            SCHEMA_PATH,
            "键为 front、back（字符串）");

    private final StructuredLlmInvoker structuredLlmInvoker;
    private final LlmModelCatalog modelCatalog;

    @Override
    public GrowthCardDraft generate(String systemPrompt, String userMessage) {
        ResolvedLlmModel model = modelCatalog.resolveForTask(LlmTaskRoles.GROWTH_CARD_MINT);
        return structuredLlmInvoker.invoke(StructuredLlmCall.<GrowthCardDraft>builder()
                .stage(STAGE_GROWTH_CARD_MINT)
                .contract(CONTRACT)
                .model(model)
                .baseSystemPrompt(systemPrompt)
                .userPrompt(userMessage)
                .responseType(GrowthCardDraft.class)
                .mode(ConversationAnalysisCallLog.MODE_CHAT)
                .build());
    }
}
