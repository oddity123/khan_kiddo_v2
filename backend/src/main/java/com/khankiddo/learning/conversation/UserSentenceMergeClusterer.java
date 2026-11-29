package com.khankiddo.learning.conversation;

import com.khankiddo.learning.ai.conversation.model.ConversationMessageDto;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * Stage 1.5 候选簇：按时间线硬切，只把至少两句的簇交给模型。
 */
public final class UserSentenceMergeClusterer {

    private UserSentenceMergeClusterer() {
    }

    public record IndexedSentence(int index, String text) {
    }

    /**
     * @param shortAssistantGaps 与句子对齐：第 i 项是 sentences[i] 与 sentences[i+1] 之间的短 AI 文本。
     *                           空字符串是无标签路径的 AI 占位。
     */
    public record Cluster(List<IndexedSentence> sentences, List<List<String>> shortAssistantGaps) {
    }

    public record Plan(List<String> sentences, List<Cluster> candidates) {
    }

    public static Plan cluster(
            List<ConversationMessageDto> messages,
            int shortAssistantMaxChars,
            UtteranceRouter utteranceRouter) {
        if (CollectionUtils.isEmpty(messages) || utteranceRouter == null) {
            return new Plan(List.of(), List.of());
        }
        List<String> sentences = new ArrayList<>();
        List<Cluster> candidates = new ArrayList<>();
        List<IndexedSentence> current = new ArrayList<>();
        List<List<String>> gaps = new ArrayList<>();
        List<String> pendingGap = new ArrayList<>();

        for (ConversationMessageDto message : messages) {
            if (message == null) {
                continue;
            }
            if (isAssistant(message)) {
                // 长度达上限、含提问/示范引语，或已经有一条短 AI 后又来一条 assistant：硬断开。
                if (isHardBreakAssistant(message, shortAssistantMaxChars) || !pendingGap.isEmpty()) {
                    flush(current, gaps, candidates);
                    current = new ArrayList<>();
                    gaps = new ArrayList<>();
                    pendingGap = new ArrayList<>();
                } else {
                    pendingGap.add(shortAssistantText(message));
                }
                continue;
            }
            if (!isUser(message)) {
                continue;
            }
            for (String piece : UserUtteranceSplitSupport.split(message.getContent())) {
                if (current.isEmpty()) {
                    current.add(new IndexedSentence(sentences.size(), piece));
                    sentences.add(piece);
                    pendingGap = new ArrayList<>();
                    continue;
                }
                String previous = current.get(current.size() - 1).text();
                if (utteranceRouter.containsCjk(previous) != utteranceRouter.containsCjk(piece)
                        || isExplicitSentenceRestart(previous, piece)) {
                    flush(current, gaps, candidates);
                    current = new ArrayList<>();
                    gaps = new ArrayList<>();
                    current.add(new IndexedSentence(sentences.size(), piece));
                    sentences.add(piece);
                    pendingGap = new ArrayList<>();
                    continue;
                }
                gaps.add(List.copyOf(pendingGap));
                pendingGap = new ArrayList<>();
                current.add(new IndexedSentence(sentences.size(), piece));
                sentences.add(piece);
            }
        }
        flush(current, gaps, candidates);
        return new Plan(List.copyOf(sentences), List.copyOf(candidates));
    }

    private static void flush(
            List<IndexedSentence> current,
            List<List<String>> gaps,
            List<Cluster> candidates) {
        if (current.size() >= 2) {
            candidates.add(new Cluster(List.copyOf(current), List.copyOf(gaps)));
        }
    }

    private static boolean isUser(ConversationMessageDto message) {
        return "user".equalsIgnoreCase(message.getRole());
    }

    private static boolean isAssistant(ConversationMessageDto message) {
        return "assistant".equalsIgnoreCase(message.getRole());
    }

    /**
     * 前句以明确句末标点收束，且后句以 ASCII 大写另起。
     * 省略号和缩写句号不算收束；后句小写仍视为续说。
     */
    private static boolean isExplicitSentenceRestart(String previous, String next) {
        return endsWithExplicitTerminal(previous) && startsWithAsciiUpper(next);
    }

    private static boolean endsWithExplicitTerminal(String text) {
        if (!StringUtils.hasText(text)) {
            return false;
        }
        String trimmed = text.trim();
        char last = trimmed.charAt(trimmed.length() - 1);
        if (last == '?' || last == '!' || last == '。' || last == '？' || last == '！') {
            return true;
        }
        return UserUtteranceSplitSupport.isIsolatedTerminalPeriod(trimmed);
    }

    private static boolean startsWithAsciiUpper(String text) {
        if (!StringUtils.hasText(text)) {
            return false;
        }
        char first = text.trim().charAt(0);
        return first >= 'A' && first <= 'Z';
    }

    private static boolean isHardBreakAssistant(ConversationMessageDto message, int shortAssistantMaxChars) {
        String content = message.getContent();
        if (content == null) {
            return false;
        }
        String trimmed = content.trim();
        return trimmed.length() >= shortAssistantMaxChars || containsQuestionOrQuote(trimmed);
    }

    private static boolean containsQuestionOrQuote(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '?' || c == '？' || c == '"' || c == '\u201c' || c == '\u201d') {
                return true;
            }
        }
        return false;
    }

    private static String shortAssistantText(ConversationMessageDto message) {
        if (!StringUtils.hasText(message.getContent())) {
            return "";
        }
        return message.getContent().trim();
    }
}
