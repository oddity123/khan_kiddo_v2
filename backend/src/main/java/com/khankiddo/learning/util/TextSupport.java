package com.khankiddo.learning.util;

import org.springframework.util.StringUtils;

import java.util.Locale;

/**
 * 通用文本小工具：空白 trim 与去标点归一化对比。
 */
public final class TextSupport {

    private TextSupport() {
    }

    /** trim；无有效文本时返回 {@code null}。 */
    public static String trimToNull(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        return value.trim();
    }

    /** {@code null} 转为空串，保留其余原文。 */
    public static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    /** trim；无有效文本时返回空串。 */
    public static String trimToEmpty(String value) {
        return StringUtils.hasText(value) ? value.trim() : "";
    }

    /** 按字符上限截断；空值或 {@code maxChars <= 0} 时原样返回。 */
    public static String truncate(String value, int maxChars) {
        if (value == null || maxChars <= 0 || value.length() <= maxChars) {
            return value;
        }
        return value.substring(0, maxChars);
    }

    /** 去首尾空白并剥离全部尾随 {@code '/'}；无有效文本时返回空串。 */
    public static String stripTrailingSlashes(String value) {
        if (!StringUtils.hasText(value)) {
            return "";
        }
        String trimmed = value.trim();
        int end = trimmed.length();
        while (end > 0 && trimmed.charAt(end - 1) == '/') {
            end--;
        }
        return end == trimmed.length() ? trimmed : trimmed.substring(0, end);
    }

    /**
     * 两侧归一化后均非空且不相等，视为有实质差异（忽略大小写与标点）。
     */
    public static boolean hasSubstantiveDiff(String left, String right) {
        String a = normalizeKey(left);
        String b = normalizeKey(right);
        if (!StringUtils.hasText(a) || !StringUtils.hasText(b)) {
            return false;
        }
        return !a.equals(b);
    }

    /**
     * 小写 + 仅保留字母数字，其它字符压成单词间空格。
     */
    public static String normalizeKey(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "";
        }
        String lower = raw.toLowerCase(Locale.ROOT);
        StringBuilder sb = new StringBuilder(lower.length());
        boolean pendingSpace = false;
        for (int i = 0; i < lower.length(); i++) {
            char c = lower.charAt(i);
            if (Character.isLetterOrDigit(c)) {
                if (pendingSpace && !sb.isEmpty()) {
                    sb.append(' ');
                }
                pendingSpace = false;
                sb.append(c);
            } else if (!sb.isEmpty()) {
                pendingSpace = true;
            }
        }
        return sb.toString();
    }
}
