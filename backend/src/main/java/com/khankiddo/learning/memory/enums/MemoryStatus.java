package com.khankiddo.learning.memory.enums;

import org.springframework.util.StringUtils;

/**
 * 薄弱点记忆生命周期状态（最小 4 态闭环）。
 */
public enum MemoryStatus {
    NEW,
    ACTIVE,
    MASTERED,
    ARCHIVED;

    public static MemoryStatus fromString(String raw) {
        if (!StringUtils.hasText(raw)) {
            throw new IllegalArgumentException("status is required");
        }
        return MemoryStatus.valueOf(raw.trim().toUpperCase());
    }
}
