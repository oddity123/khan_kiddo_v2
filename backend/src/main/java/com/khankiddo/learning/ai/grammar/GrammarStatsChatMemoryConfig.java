package com.khankiddo.learning.ai.grammar;

import dev.langchain4j.memory.chat.ChatMemoryProvider;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.store.memory.chat.ChatMemoryStore;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 语法检索助手的持久化工作记忆（MySQL ChatMemoryStore + 滚动摘要压缩）。
 */
@Configuration
@RequiredArgsConstructor
public class GrammarStatsChatMemoryConfig {

    public static final String GRAMMAR_STATS_CHAT_MEMORY_PROVIDER =
            "grammarStatsChatMemoryProvider";

    private final GrammarStatsProperties properties;
    private final MySqlChatMemoryStore chatMemoryStore;

    @Bean(GRAMMAR_STATS_CHAT_MEMORY_PROVIDER)
    public ChatMemoryProvider grammarStatsChatMemoryProvider() {
        return createProvider(chatMemoryStore, properties.getChatMemory());
    }

    static ChatMemoryProvider createProvider(
            ChatMemoryStore store, GrammarStatsProperties.ChatMemory chatMemory) {
        return memoryId -> MessageWindowChatMemory.builder()
                .id(memoryId)
                .maxMessages(chatMemory.getMaxMessages())
                .chatMemoryStore(store)
                .build();
    }
}
