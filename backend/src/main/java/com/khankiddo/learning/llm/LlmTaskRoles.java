package com.khankiddo.learning.llm;

/**
 * 后台/系统 LLM 任务角色标识（对应 {@code app.llm.task-models.<role>}）。
 * 未配置时一律回落 {@code app.llm.default-model-id}。
 */
public final class LlmTaskRoles {

    public static final String SEPARATION = "separation";
    public static final String MEMORY_CONSOLIDATION = "memory-consolidation";
    public static final String MEMORY_ASSESSMENT = "memory-assessment";
    public static final String GROWTH_CARD_MINT = "growth-card-mint";

    private LlmTaskRoles() {
    }
}
