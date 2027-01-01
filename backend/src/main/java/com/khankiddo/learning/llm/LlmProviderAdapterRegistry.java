package com.khankiddo.learning.llm;

import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 按 {@code @Order} 顺序解析当前模型对应的 {@link LlmProviderAdapter}。
 */
@Component
public class LlmProviderAdapterRegistry {

    private final List<LlmProviderAdapter> adapters;

    public LlmProviderAdapterRegistry(List<LlmProviderAdapter> adapters) {
        this.adapters = adapters;
    }

    public static LlmProviderAdapterRegistry defaultRegistry() {
        return new LlmProviderAdapterRegistry(List.of(
                new DoubaoProviderAdapter(),
                new DashScopeProviderAdapter(),
                new DefaultOpenAiCompatibleAdapter()));
    }

    public LlmProviderAdapter resolve(ResolvedLlmModel model) {
        return adapters.stream()
                .filter(adapter -> adapter.supports(model))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("未找到可用的 LLM 厂商协议适配器"));
    }
}
