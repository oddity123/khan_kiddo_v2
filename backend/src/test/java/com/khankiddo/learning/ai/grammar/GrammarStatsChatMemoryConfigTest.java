package com.khankiddo.learning.ai.grammar;

import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.memory.ChatMemory;
import dev.langchain4j.memory.chat.ChatMemoryProvider;
import dev.langchain4j.service.spring.AiService;
import dev.langchain4j.store.memory.chat.ChatMemoryStore;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GrammarStatsChatMemoryConfigTest {

    @Test
    void provider_shouldPersistViaStorePerUserId() {
        Map<Object, List<ChatMessage>> db = new ConcurrentHashMap<>();
        ChatMemoryStore store = new ChatMemoryStore() {
            @Override
            public List<ChatMessage> getMessages(Object memoryId) {
                return new ArrayList<>(db.getOrDefault(memoryId, List.of()));
            }

            @Override
            public void updateMessages(Object memoryId, List<ChatMessage> messages) {
                db.put(memoryId, new ArrayList<>(messages));
            }

            @Override
            public void deleteMessages(Object memoryId) {
                db.remove(memoryId);
            }
        };

        ChatMemoryProvider provider = GrammarStatsChatMemoryConfig.createProvider(
                store, new GrammarStatsProperties().getChatMemory());

        ChatMemory first = provider.get(7L);
        first.add(UserMessage.from("我最近常犯什么错？"));

        // 模拟重启后新建 provider，仍能读回历史消息
        ChatMemoryProvider reloadedProvider = GrammarStatsChatMemoryConfig.createProvider(
                store, new GrammarStatsProperties().getChatMemory());
        assertEquals(1, reloadedProvider.get(7L).messages().size());
        assertEquals(0, reloadedProvider.get(8L).messages().size());
    }

    @Test
    void assistant_shouldWirePersistentMemoryAndUserMemoryTools() {
        AiService aiService = GrammarStatsAssistant.class.getAnnotation(AiService.class);

        assertEquals(
                GrammarStatsChatMemoryConfig.GRAMMAR_STATS_CHAT_MEMORY_PROVIDER,
                aiService.chatMemoryProvider());
        assertEquals(3, aiService.tools().length);
    }
}
