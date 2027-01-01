package com.khankiddo.learning.growth;

/**
 * 通用知识卡片生成能力：只产出正反面文案，不负责落库。
 * 持久化由调用方（如 {@link GrowthCardMintGateway}）显式写入 {@link GrowthCardStore}。
 * <p>
 * 系统 / 用户提示词来自 {@code templates/prompts/growth-card-mint/}，经 {@code PromptLoader} 注入。
 */
public interface GrowthCardMintAssistant {

    GrowthCardDraft generate(String systemPrompt, String userMessage);
}
