package com.khankiddo.learning.growth;

import com.khankiddo.learning.dto.conversation.ActionCardDto;
import com.khankiddo.learning.model.ConversationAnalysisItem;
import org.apache.commons.lang3.ObjectUtils;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;
import java.util.Objects;

/**
 * 成长卡 {@code sourceRef} 编解码与 habitKey 解析单点。
 * 约定：{@code vocab:{index}} / {@code habit:{habitKey}} / {@code expr:{sentenceId}} / {@code expr:h:{hash}} /
 * {@code reading:word:{word}[:{hash}]} / {@code reading:sent:{hash}}。
 */
public final class GrowthCardSourceRefs {

    public static final String PREFIX_VOCAB = "vocab:";
    public static final String PREFIX_HABIT = "habit:";
    public static final String PREFIX_EXPR = "expr:";
    public static final String PREFIX_EXPR_HASH = "expr:h:";
    public static final String PREFIX_READING_ANALYSIS = "reading:";
    public static final String PREFIX_READING_WORD = "reading:word:";
    public static final String PREFIX_READING_SENTENCE = "reading:sent:";

    private GrowthCardSourceRefs() {
    }

    /** habitKey 优先，否则回退 pointId。 */
    public static String resolveHabitKey(ActionCardDto habit) {
        if (ObjectUtils.isEmpty(habit)) {
            return null;
        }
        return StringUtils.hasText(habit.getHabitKey()) ? habit.getHabitKey() : habit.getPointId();
    }

    public static String vocab(Integer originalIndex) {
        return PREFIX_VOCAB + originalIndex;
    }

    public static String habit(ActionCardDto habit) {
        return PREFIX_HABIT + resolveHabitKey(habit);
    }

    public static String habit(String habitKey) {
        return PREFIX_HABIT + habitKey;
    }

    public static String expression(ConversationAnalysisItem item) {
        if (ObjectUtils.isEmpty(item)) {
            return null;
        }
        if (item.getSentenceId() != null) {
            return PREFIX_EXPR + item.getSentenceId();
        }
        String seed = StringUtils.hasText(item.getOriginalSentence())
                ? item.getOriginalSentence().trim()
                : item.getPointId();
        return PREFIX_EXPR_HASH + Integer.toHexString(Objects.hash(
                seed,
                item.getPointId(),
                item.getErrorPoint()));
    }

    public static boolean isVocab(String sourceRef) {
        return StringUtils.hasText(sourceRef) && sourceRef.startsWith(PREFIX_VOCAB);
    }

    public static boolean isHabit(String sourceRef) {
        return StringUtils.hasText(sourceRef) && sourceRef.startsWith(PREFIX_HABIT);
    }

    /** 任意 expression 前缀（含 hash）。 */
    public static boolean isExpr(String sourceRef) {
        return StringUtils.hasText(sourceRef) && sourceRef.startsWith(PREFIX_EXPR);
    }

    /** {@code expr:{sentenceId}}，不含 hash 形态。 */
    public static boolean isExprSentence(String sourceRef) {
        return isExpr(sourceRef) && !sourceRef.startsWith(PREFIX_EXPR_HASH);
    }

    public static String vocabIndexText(String sourceRef) {
        if (!isVocab(sourceRef)) {
            return null;
        }
        return sourceRef.substring(PREFIX_VOCAB.length()).trim();
    }

    public static String habitKeyOf(String sourceRef) {
        if (!isHabit(sourceRef)) {
            return null;
        }
        return sourceRef.substring(PREFIX_HABIT.length()).trim();
    }

    public static String sentenceIdOf(String sourceRef) {
        if (!isExprSentence(sourceRef)) {
            return null;
        }
        return sourceRef.substring(PREFIX_EXPR.length()).trim();
    }

    public static String readingAnalysisId(String bookId) {
        if (!StringUtils.hasText(bookId)) {
            return null;
        }
        return PREFIX_READING_ANALYSIS + bookId.trim();
    }

    public static String readingWord(String word, String contextSentence) {
        String normalizedWord = normalizeReadingToken(word);
        if (normalizedWord.length() > 40) {
            normalizedWord = normalizedWord.substring(0, 40);
        }
        if (!StringUtils.hasText(contextSentence)) {
            return PREFIX_READING_WORD + normalizedWord;
        }
        String ctxHash = shortSha256Hex(normalizeReadingToken(contextSentence), 12);
        return PREFIX_READING_WORD + normalizedWord + ":" + ctxHash;
    }

    public static String readingSentence(String sentence) {
        String normalized = normalizeReadingToken(sentence);
        return PREFIX_READING_SENTENCE + shortSha256Hex(normalized, 24);
    }

    public static boolean isReading(String sourceRef) {
        return StringUtils.hasText(sourceRef) && sourceRef.startsWith(PREFIX_READING_ANALYSIS);
    }

    private static String normalizeReadingToken(String text) {
        if (!StringUtils.hasText(text)) {
            return "";
        }
        return text.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    private static String shortSha256Hex(String text, int hexLen) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(hexLen);
            for (int i = 0; i < hash.length && sb.length() < hexLen; i++) {
                int v = hash[i] & 0xFF;
                if (v < 16) {
                    sb.append('0');
                }
                sb.append(Integer.toHexString(v));
            }
            return sb.length() > hexLen ? sb.substring(0, hexLen) : sb.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }
}
