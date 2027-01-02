package com.khankiddo.learning.ai.grammar;

import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

@SpringBootTest
@ActiveProfiles("test")
class MySqlChatMemoryStoreTest {

    @Autowired
    private ChatMemoryMessageMapper mapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    private MySqlChatMemoryStore store;
    private GrammarStatsProperties properties;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("DELETE FROM chat_memory_message");
        properties = new GrammarStatsProperties();
        properties.getChatMemory().setSummaryEnabled(true);
        properties.getChatMemory().setSummaryTriggerMessages(6);
        properties.getChatMemory().setKeepRecentMessages(3);

        @SuppressWarnings("unchecked")
        ObjectProvider<ChatModel> emptyProvider = mock(ObjectProvider.class);
        store = new MySqlChatMemoryStore(mapper, properties, emptyProvider);
    }

    @Test
    void persistsAcrossReloadAndCompactsWithoutSplittingToolPairs() {
        List<ChatMessage> messages = new ArrayList<>();
        messages.add(UserMessage.from("第 1 轮问题"));
        messages.add(AiMessage.from("第 1 轮回答"));
        messages.add(UserMessage.from("第 2 轮问题"));
        messages.add(AiMessage.from("第 2 轮回答"));
        messages.add(UserMessage.from("第 3 轮问题"));
        ToolExecutionRequest req = ToolExecutionRequest.builder()
                .id("call-1").name("list_weakness_memories").arguments("{}").build();
        messages.add(AiMessage.from(req));
        messages.add(ToolExecutionResultMessage.from(req, "result-1"));
        messages.add(AiMessage.from("第 3 轮最终回答"));

        store.updateMessages(99L, messages);

        List<ChatMessage> reloaded = store.getMessages(99L);
        assertTrue(reloaded.get(0) instanceof UserMessage);
        assertTrue(((UserMessage) reloaded.get(0)).singleText().contains("历史对话摘要"));
        // 保留尾部必须从 UserMessage 开始，不能以 ToolExecutionResultMessage 截断开头
        assertTrue(reloaded.get(1) instanceof UserMessage);
        assertEquals("第 3 轮问题", ((UserMessage) reloaded.get(1)).singleText());
        assertEquals(5, reloaded.size());

        store.deleteMessages(99L);
        assertTrue(store.getMessages(99L).isEmpty());
    }
}
