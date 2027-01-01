package com.khankiddo.learning.llm;

/**
 * 语义化的模型推理/深度思考开关，由各 {@link LlmProviderAdapter} 翻译为厂商私有请求参数。
 */
public enum LlmThinkingMode {
    /** 遵循厂商适配器默认行为（如豆包默认关闭，DashScope/标准 OpenAI 不下发）。 */
    DEFAULT,
    /** 显式关闭深度思考（Doubao: thinking.type=disabled；DashScope: enable_thinking=false）。 */
    DISABLED,
    /** 显式开启深度思考（Doubao: thinking.type=enabled；DashScope: enable_thinking=true）。 */
    ENABLED
}
