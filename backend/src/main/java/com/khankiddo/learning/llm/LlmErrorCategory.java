package com.khankiddo.learning.llm;

/**
 * 跨厂商归一后的 LLM 错误分类。
 */
public enum LlmErrorCategory {
    RATE_LIMITED,
    TIMEOUT,
    TRANSIENT_SERVER,
    AUTH_OR_FORBIDDEN,
    BAD_REQUEST,
    OUTPUT_TRUNCATED,
    OUTPUT_INVALID,
    UNKNOWN;

    /** 是否属于可重试的传输/服务侧临时故障。 */
    public boolean isTransportRetryable() {
        return this == RATE_LIMITED || this == TIMEOUT || this == TRANSIENT_SERVER;
    }
}
