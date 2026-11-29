package com.khankiddo.learning.conversation;

import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * {@link GrammarAnalysisSanitizer} 用的纯函数规则（无 Spring 依赖，便于单测与复用）。
 */
final class GrammarAnalysisSanitizerRules {

    private static final Pattern ELLIPSIS = Pattern.compile("\\.{2,}|…+");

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
        return normalize(parsed.wrong()).equals(normalize(parsed.correct()));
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
