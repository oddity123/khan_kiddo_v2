package com.khankiddo.learning.growth;

import com.khankiddo.learning.util.TextSupport;

/**
 * 焦点短语文本对立：委托 {@link TextSupport} 执行去标点归一化与「实质差异」判定。
 */
public final class FocusPhraseTextSupport {

    private FocusPhraseTextSupport() {
    }

    /**
     * 两侧归一化后均非空且不相等，视为有实质差异（忽略大小写与标点）。
     */
    public static boolean hasSubstantiveDiff(String left, String right) {
        return TextSupport.hasSubstantiveDiff(left, right);
    }

    /**
     * 小写 + 仅保留字母数字，其它字符压成单词间空格。
     */
    public static String normalizeKey(String raw) {
        return TextSupport.normalizeKey(raw);
    }
}
