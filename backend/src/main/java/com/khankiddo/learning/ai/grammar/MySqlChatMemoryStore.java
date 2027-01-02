package com.khankiddo.learning.ai.grammar;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.ChatMessageDeserializer;
import dev.langchain4j.data.message.ChatMessageSerializer;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.store.memory.chat.ChatMemoryStore;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * 基于 MySQL 的持久化工作记忆存储（替换 Caffeine）+ 滚动摘要压缩。
 * <p>
 * 摘要压缩时保留尾部起始位置严格对齐到 {@link UserMessage}，绝不拆散
 * {@code AiMessage(toolExecutionRequests)} 与紧随的 {@code ToolExecutionResultMessage}。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MySqlChatMemoryStore implements ChatMemoryStore {

    private static final String SUMMARY_PREFIX = "【历史对话摘要】";
    private static final int FALLBACK_SUMMARY_MAX_CHARS = 360;

    private final ChatMemoryMessageMapper mapper;
    private final GrammarStatsProperties properties;
    @Qualifier("openAiChatModel")
    private final ObjectProvider<ChatModel> summaryChatModelProvider;

    @Override
    public List<ChatMessage> getMessages(Object memoryId) {
        Long userId = toUserId(memoryId);
        if (userId == null) {
            return new ArrayList<>();
        }
        List<ChatMemoryMessage> rows = mapper.findByUserIdOrderBySeq(userId);
        if (CollectionUtils.isEmpty(rows)) {
            return new ArrayList<>();
        }
        List<ChatMessage> messages = new ArrayList<>(rows.size());
        for (ChatMemoryMessage row : rows) {
            if (row == null || !StringUtils.hasText(row.getMessageJson())) {
                continue;
            }
            try {
                ChatMessage decoded = ChatMessageDeserializer.messageFromJson(row.getMessageJson());
                if (decoded != null) {
                    messages.add(decoded);
                }
            } catch (Exception ex) {
                log.warn("skipping corrupted chat memory row id={} userId={}: {}",
                        row.getId(), userId, ex.getMessage());
            }
        }
        return messages;
    }

    @Override
    @Transactional
    public void updateMessages(Object memoryId, List<ChatMessage> messages) {
        Long userId = toUserId(memoryId);
        if (userId == null) {
            return;
        }
        List<ChatMessage> normalized = compactIfNeeded(messages);
        mapper.deleteByUserId(userId);
        if (CollectionUtils.isEmpty(normalized)) {
            return;
        }
        List<ChatMemoryMessage> rows = new ArrayList<>(normalized.size());
        for (int i = 0; i < normalized.size(); i++) {
            rows.add(ChatMemoryMessage.builder()
                    .userId(userId)
                    .seqNo(i)
                    .messageJson(ChatMessageSerializer.messageToJson(normalized.get(i)))
                    .build());
        }
        mapper.batchInsert(rows);
    }

    @Override
    @Transactional
    public void deleteMessages(Object memoryId) {
        Long userId = toUserId(memoryId);
        if (userId == null) {
            return;
        }
        mapper.deleteByUserId(userId);
    }

    List<ChatMessage> compactIfNeeded(List<ChatMessage> raw) {
        if (CollectionUtils.isEmpty(raw)) {
            return List.of();
        }
        GrammarStatsProperties.ChatMemory cfg = properties.getChatMemory();
        if (cfg == null || !cfg.isSummaryEnabled()) {
            return raw;
        }
        int trigger = Math.max(4, cfg.getSummaryTriggerMessages());
        int keepRecent = Math.max(2, cfg.getKeepRecentMessages());

        List<SystemMessage> systems = new ArrayList<>();
        List<ChatMessage> nonSystems = new ArrayList<>();
        for (ChatMessage msg : raw) {
            if (msg instanceof SystemMessage sys) {
                systems.add(sys);
            } else if (msg != null) {
                nonSystems.add(msg);
            }
        }
        if (nonSystems.size() <= trigger) {
            return raw;
        }

        int splitIdx = findSafeUserBoundary(nonSystems, Math.max(0, nonSystems.size() - keepRecent));
        if (splitIdx <= 0) {
            return raw;
        }

        List<ChatMessage> oldSlice = nonSystems.subList(0, splitIdx);
        List<ChatMessage> recentSlice = nonSystems.subList(splitIdx, nonSystems.size());
        String summaryText = summarize(oldSlice);

        List<ChatMessage> compacted = new ArrayList<>(systems.size() + 1 + recentSlice.size());
        compacted.addAll(systems);
        compacted.add(UserMessage.from(SUMMARY_PREFIX + "\n" + summaryText));
        compacted.addAll(recentSlice);
        return compacted;
    }

    /**
     * 从 targetIndex 起向后（若无则向前）对齐到 UserMessage，保证不拆散 ToolCall/ToolResult 配对。
     */
    static int findSafeUserBoundary(List<ChatMessage> nonSystems, int targetIndex) {
        int clamped = Math.max(0, Math.min(targetIndex, nonSystems.size() - 1));
        for (int i = clamped; i < nonSystems.size(); i++) {
            if (nonSystems.get(i) instanceof UserMessage && i > 0) {
                return i;
            }
        }
        for (int i = clamped - 1; i > 0; i--) {
            if (nonSystems.get(i) instanceof UserMessage) {
                return i;
            }
        }
        return -1;
    }

    private String summarize(List<ChatMessage> oldMessages) {
        String transcript = formatForSummary(oldMessages);
        ChatModel chatModel = summaryChatModelProvider != null ? summaryChatModelProvider.getIfAvailable() : null;
        if (chatModel != null && StringUtils.hasText(transcript)) {
            try {
                String prompt = "请用不超过200字的中文总结以下英语学习复盘对话的关键信息"
                        + "（用户问过的语法点、重点错误、已给出的建议），不要编造：\n\n" + transcript;
                String generated = chatModel.chat(prompt);
                if (StringUtils.hasText(generated)) {
                    return generated.trim();
                }
            } catch (Exception ex) {
                log.warn("chat memory summarization LLM failed, using deterministic fallback: {}", ex.getMessage());
            }
        }
        return fallbackSummary(oldMessages);
    }

    private static String formatForSummary(List<ChatMessage> messages) {
        StringBuilder sb = new StringBuilder();
        for (ChatMessage msg : messages) {
            if (msg instanceof UserMessage user && StringUtils.hasText(user.singleText())) {
                sb.append("用户: ").append(user.singleText().trim()).append('\n');
            } else if (msg instanceof AiMessage ai && StringUtils.hasText(ai.text())) {
                sb.append("助手: ").append(ai.text().trim()).append('\n');
            }
            if (sb.length() > 2000) {
                break;
            }
        }
        return sb.toString().trim();
    }

    private static String fallbackSummary(List<ChatMessage> messages) {
        StringBuilder sb = new StringBuilder();
        for (ChatMessage msg : messages) {
            if (msg instanceof UserMessage user && StringUtils.hasText(user.singleText())) {
                String text = user.singleText().trim();
                if (text.startsWith(SUMMARY_PREFIX)) {
                    sb.append(text.substring(SUMMARY_PREFIX.length()).trim()).append("；");
                } else {
                    sb.append("曾问：").append(text.length() > 60 ? text.substring(0, 60) + "…" : text).append("；");
                }
            }
            if (sb.length() >= FALLBACK_SUMMARY_MAX_CHARS) {
                break;
            }
        }
        String result = sb.toString().trim();
        return result.isEmpty() ? "已压缩早期对话。" : result;
    }

    private static Long toUserId(Object memoryId) {
        if (memoryId instanceof Long id) {
            return id;
        }
        if (memoryId instanceof Number num) {
            return num.longValue();
        }
        if (memoryId instanceof String str && StringUtils.hasText(str)) {
            try {
                return Long.parseLong(str.trim());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }
}
