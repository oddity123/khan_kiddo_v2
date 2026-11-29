package com.khankiddo.learning.conversation;

import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 用户话轮按明确句末标点切句。缩写与小数点不切开；无句末标点保持整轮。
 */
final class UserUtteranceSplitSupport {

    private static final String[] ABBREVIATIONS = {
            "mr.", "mrs.", "ms.", "dr.", "prof.", "sr.", "jr.", "st.", "vs.", "etc.",
            "e.g.", "i.e.", "u.s.", "u.k.", "a.m.", "p.m."
    };

    private UserUtteranceSplitSupport() {
    }

    /**
     * 末尾是孤立句号（不是 {@code ..}/{@code ...}，也不是缩写里的点）。
     */
    static boolean isIsolatedTerminalPeriod(String text) {
        if (!StringUtils.hasText(text)) {
            return false;
        }
        String trimmed = text.trim();
        int end = trimmed.length() - 1;
        if (trimmed.charAt(end) != '.') {
            return false;
        }
        return !isEllipsisPeriod(trimmed, end) && !isAbbreviationPeriod(trimmed, end);
    }

    static List<String> split(String text) {
        if (!StringUtils.hasText(text)) {
            return List.of();
        }
        String normalized = text.trim();
        List<String> parts = new ArrayList<>();
        int start = 0;
        for (int i = 0; i < normalized.length(); i++) {
            char c = normalized.charAt(i);
            if (!isSentenceEnd(c) || !shouldSplitAt(normalized, i)) {
                continue;
            }
            String piece = normalized.substring(start, i + 1).trim();
            if (StringUtils.hasText(piece)) {
                parts.add(piece);
            }
            start = i + 1;
            while (start < normalized.length() && Character.isWhitespace(normalized.charAt(start))) {
                start++;
            }
            i = start - 1;
        }
        if (start < normalized.length()) {
            String tail = normalized.substring(start).trim();
            if (StringUtils.hasText(tail)) {
                parts.add(tail);
            }
        }
        return parts.isEmpty() ? List.of(normalized) : parts;
    }

    private static boolean isSentenceEnd(char c) {
        return c == '.' || c == '?' || c == '!' || c == '。' || c == '？' || c == '！';
    }

    private static boolean shouldSplitAt(String text, int index) {
        char c = text.charAt(index);
        if (c == '.' && (isEllipsisPeriod(text, index)
                || isDecimalPoint(text, index)
                || isAbbreviationPeriod(text, index))) {
            return false;
        }
        if (c == '.' || c == '?' || c == '!') {
            return index + 1 >= text.length() || Character.isWhitespace(text.charAt(index + 1));
        }
        return true;
    }

    /** {@code ..} / {@code ...} 是停顿，不是句末。 */
    private static boolean isEllipsisPeriod(String text, int index) {
        boolean previousDot = index > 0 && text.charAt(index - 1) == '.';
        boolean nextDot = index + 1 < text.length() && text.charAt(index + 1) == '.';
        return previousDot || nextDot;
    }

    private static boolean isDecimalPoint(String text, int index) {
        return index > 0
                && index + 1 < text.length()
                && Character.isDigit(text.charAt(index - 1))
                && Character.isDigit(text.charAt(index + 1));
    }

    private static boolean isAbbreviationPeriod(String text, int index) {
        String lower = text.toLowerCase(Locale.ROOT);
        for (String abbreviation : ABBREVIATIONS) {
            int from = 0;
            while (from <= lower.length() - abbreviation.length()) {
                int found = lower.indexOf(abbreviation, from);
                if (found < 0) {
                    break;
                }
                int end = found + abbreviation.length();
                boolean boundaryBefore = found == 0 || !Character.isLetterOrDigit(lower.charAt(found - 1));
                boolean boundaryAfter = end >= lower.length() || !Character.isLetterOrDigit(lower.charAt(end));
                if (boundaryBefore && boundaryAfter && index >= found && index < end) {
                    return true;
                }
                from = found + 1;
            }
        }
        return false;
    }
}
