package com.khankiddo.learning.memory.enums;

/**
 * 对话分析的记忆异步处理状态（存储在 conversation_analysis.memory_status）。
 */
public enum MemoryProcessingStatus {
    PENDING,
    DONE,
    FAILED,
    SKIPPED
}
