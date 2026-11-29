package com.khankiddo.learning.conversation;

import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * {@link GrammarAnalysisSanitizer} 用的纯函数规则（无 Spring 依赖，便于单测与复用）。
 */
final class GrammarAnalysisSanitizerRules {

    private static final Pattern ELLIPSIS = Pattern.compile("\\.{2,}|…+");

    /** 仅用于口语自修检测时剥离的纯犹豫填充词（不含任何实义词）。 */
    private static final Set<String> SPOKEN_FILLERS = Set.of(
            "uh", "um", "umm", "uhh", "mm", "mmm", "er", "erm");

    private static final List<String> NO_CHANGE_PHRASES = List.of(
            "无需修改",
            "无需改动",
            "用法正确",
            "没有错误",
            "无错误",
            "表达正确",
            "语法正确",
            "no error",
            "already correct",
            "no change needed");

    private GrammarAnalysisSanitizerRules() {
    }

    static boolean isPseudoError(String point) {
        if (!StringUtils.hasText(point)) {
            return true;
        }
        if (containsNoChangePhrase(point)) {
            return true;
        }
        ErrorPointSpanSupport.Span parsed = ErrorPointSpanSupport.parse(point);
        if (parsed == null) {
            return true;
        }
        String normalizedWrong = normalize(parsed.wrong());
        String normalizedCorrect = normalize(parsed.correct());
        return normalizedWrong.equals(normalizedCorrect)
                || stripWhitespaceLower(parsed.wrong()).equals(stripWhitespaceLower(parsed.correct()));
    }

    /**
     * 只做小写并删除空白（含不换行空格 U+00A0）。保留撇号、连字符和其它标点。
     */
    static String stripWhitespaceLower(String raw) {
        if (raw == null) {
            return "";
        }
        String lower = raw.toLowerCase(Locale.ROOT);
        StringBuilder sb = new StringBuilder(lower.length());
        for (int i = 0; i < lower.length(); i++) {
            char c = lower.charAt(i);
            if (Character.isWhitespace(c) || c == '\u00A0') {
                continue;
            }
            sb.append(c);
        }
        return sb.toString();
    }

    /**
     * 口语自修：{@code wrongProbe} 的词序列紧贴 {@code correctProbe}，
     * 或中间隔着同一段 1–2 词前缀后重启（{@code [P] wrong [P] correct}）。
     * 按词对齐，并在剥离纯犹豫填充词（uh/um/mm/er 等）后再次判定，避免填充词夹杂导致漏检。
     */
    static boolean isSelfCorrection(String normalizedOriginal, String wrongProbe, String correctProbe) {
        String original = normalize(normalizedOriginal);
        String wrong = normalize(wrongProbe);
        String correct = normalize(correctProbe);
        if (!StringUtils.hasText(original)
                || !StringUtils.hasText(wrong)
                || !StringUtils.hasText(correct)
                || wrong.equals(correct)) {
            return false;
        }
        String[] words = original.split(" ");
        String[] wrongTokens = wrong.split(" ");
        String[] correctTokens = correct.split(" ");
        if (matchesSelfCorrection(words, wrongTokens, correctTokens)) {
            return true;
        }

        String[] filteredWords = stripSpokenFillers(words);
        String[] filteredWrong = stripSpokenFillers(wrongTokens);
        String[] filteredCorrect = stripSpokenFillers(correctTokens);
        if (filteredWords.length == 0 || filteredWrong.length == 0 || filteredCorrect.length == 0
                || Arrays.equals(filteredWrong, filteredCorrect)) {
            return false;
        }
        if (matchesSelfCorrection(filteredWords, filteredWrong, filteredCorrect)) {
            return true;
        }

        String[] collapsedWords = collapseAdjacentDuplicateTokens(filteredWords);
        String[] collapsedWrong = collapseAdjacentDuplicateTokens(filteredWrong);
        String[] collapsedCorrect = collapseAdjacentDuplicateTokens(filteredCorrect);
        if (collapsedWrong.length == 0 || collapsedCorrect.length == 0
                || Arrays.equals(collapsedWrong, collapsedCorrect)) {
            return false;
        }
        return matchesSelfCorrection(collapsedWords, collapsedWrong, collapsedCorrect);
    }

    private static boolean matchesSelfCorrection(String[] words, String[] wrongTokens, String[] correctTokens) {
        return containsAdjacentTokens(words, wrongTokens, correctTokens)
                || hasSharedPrefixRestart(words, wrongTokens, correctTokens);
    }

    private static String[] stripSpokenFillers(String[] tokens) {
        List<String> kept = new ArrayList<>(tokens.length);
        for (String token : tokens) {
            if (!SPOKEN_FILLERS.contains(token)) {
                kept.add(token);
            }
        }
        return kept.toArray(new String[0]);
    }

    private static String[] collapseAdjacentDuplicateTokens(String[] tokens) {
        List<String> collapsed = new ArrayList<>(tokens.length);
        for (String token : tokens) {
            if (collapsed.isEmpty() || !collapsed.get(collapsed.size() - 1).equals(token)) {
                collapsed.add(token);
            }
        }
        return collapsed.toArray(new String[0]);
    }

    static boolean containsNoChangePhrase(String point) {
        String lower = point.toLowerCase(Locale.ROOT);
        for (String phrase : NO_CHANGE_PHRASES) {
            if (lower.contains(phrase.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    /**
     * 判定 wrong 片段是否含 1–3 词单元的连续直接重复（口语卡顿），
     * 允许前后带上下文词（如 {@code the the book}、{@code I just I just want}），
     * 或三词 ABA 重启（如 {@code usually is usually}）。
     * 不匹配语义叠词（如 {@code repeat again}、{@code return back}）。
     *
     * @param correctFragment 可选；若有文本，要求 correct 词数严格少于 wrong，
     *                        或折叠一处相邻重复后与 correct 一致，避免误杀。
     */
    static boolean isFluencyStutter(String wrongFragment, String correctFragment) {
        String normalizedWrong = normalize(wrongFragment);
        if (!StringUtils.hasText(normalizedWrong)) {
            return false;
        }
        String[] words = normalizedWrong.split(" ");
        if (words.length < 2) {
            return false;
        }

        boolean stutterShape = hasAdjacentUnitRepeat(words)
                || (words.length == 3 && words[0].equals(words[2]));
        if (!stutterShape) {
            return false;
        }

        String normalizedCorrect = normalize(correctFragment);
        if (!StringUtils.hasText(normalizedCorrect)) {
            return true;
        }
        if (wordCount(normalizedCorrect) < wordCount(normalizedWrong)) {
            return true;
        }
        String collapsed = normalize(String.join(" ", collapseFirstAdjacentRepeat(words)));
        return normalizedCorrect.equals(collapsed);
    }

    /** 兼容仅传 wrong 的调用（无 correct 约束）。 */
    static boolean isFluencyStutter(String wrongFragment) {
        return isFluencyStutter(wrongFragment, null);
    }

    /**
     * 在词序列任意位置检测相邻的 1–3 词单元直接重复（不必整段为纯周期）。
     */
    private static boolean hasAdjacentUnitRepeat(String[] words) {
        int maxUnit = Math.min(3, words.length / 2);
        for (int unitLen = 1; unitLen <= maxUnit; unitLen++) {
            for (int start = 0; start + 2 * unitLen <= words.length; start++) {
                if (unitsEqual(words, start, start + unitLen, unitLen)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean unitsEqual(String[] words, int a, int b, int unitLen) {
        for (int i = 0; i < unitLen; i++) {
            if (!words[a + i].equals(words[b + i])) {
                return false;
            }
        }
        return true;
    }

    private static List<String> collapseFirstAdjacentRepeat(String[] words) {
        int maxUnit = Math.min(3, words.length / 2);
        for (int unitLen = 1; unitLen <= maxUnit; unitLen++) {
            for (int start = 0; start + 2 * unitLen <= words.length; start++) {
                if (unitsEqual(words, start, start + unitLen, unitLen)) {
                    List<String> collapsed = new ArrayList<>(words.length - unitLen);
                    collapsed.addAll(Arrays.asList(words).subList(0, start + unitLen));
                    collapsed.addAll(Arrays.asList(words).subList(start + 2 * unitLen, words.length));
                    return collapsed;
                }
            }
        }
        return Arrays.asList(words);
    }

    static int wordCount(String normalizedText) {
        if (!StringUtils.hasText(normalizedText)) {
            return 0;
        }
        return normalizedText.split(" ").length;
    }

    static boolean isShortFluencyFragment(String normalizedOriginal, int minWords) {
        return wordCount(normalizedOriginal) < minWords;
    }

    static String leadingSegment(String fragment) {
        if (!StringUtils.hasText(fragment)) {
            return "";
        }
        return ELLIPSIS.split(fragment, 2)[0].trim();
    }

    private static boolean containsAdjacentTokens(String[] words, String[] wrongTokens, String[] correctTokens) {
        int span = wrongTokens.length + correctTokens.length;
        if (words.length < span) {
            return false;
        }
        for (int start = 0; start + span <= words.length; start++) {
            if (tokensEqual(words, start, wrongTokens)
                    && tokensEqual(words, start + wrongTokens.length, correctTokens)) {
                return true;
            }
        }
        return false;
    }

    /** {@code [P] wrongTokens [P] correctTokens}，P 为 1 或 2 个词。 */
    private static boolean hasSharedPrefixRestart(String[] words, String[] wrongTokens, String[] correctTokens) {
        for (int prefixLen = 1; prefixLen <= 2; prefixLen++) {
            int patternLength = prefixLen + wrongTokens.length + prefixLen + correctTokens.length;
            if (words.length < patternLength) {
                continue;
            }
            for (int start = 0; start + patternLength <= words.length; start++) {
                int wrongStart = start + prefixLen;
                int secondPrefix = wrongStart + wrongTokens.length;
                int correctStart = secondPrefix + prefixLen;
                if (rangeEqual(words, start, words, secondPrefix, prefixLen)
                        && tokensEqual(words, wrongStart, wrongTokens)
                        && tokensEqual(words, correctStart, correctTokens)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean tokensEqual(String[] words, int start, String[] tokens) {
        return rangeEqual(words, start, tokens, 0, tokens.length);
    }

    private static boolean rangeEqual(String[] left, int leftStart, String[] right, int rightStart, int length) {
        for (int i = 0; i < length; i++) {
            if (!left[leftStart + i].equals(right[rightStart + i])) {
                return false;
            }
        }
        return true;
    }

    /** 归一化：小写、非字母数字/CJK 一律折叠为单个空格。 */
    static String normalize(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "";
        }
        String lower = raw.toLowerCase(Locale.ROOT);
        StringBuilder sb = new StringBuilder(lower.length());
        boolean pendingSpace = false;
        for (int i = 0; i < lower.length(); i++) {
            char c = lower.charAt(i);
            if (Character.isLetterOrDigit(c)) {
                if (pendingSpace) {
                    sb.append(' ');
                    pendingSpace = false;
                }
                sb.append(c);
            } else if (sb.length() > 0) {
                pendingSpace = true;
            }
        }
        return sb.toString();
    }
}
