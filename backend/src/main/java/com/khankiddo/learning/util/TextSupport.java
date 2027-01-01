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
