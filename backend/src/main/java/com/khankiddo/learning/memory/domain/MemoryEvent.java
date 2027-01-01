package com.khankiddo.learning.memory.domain;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 薄弱点记忆生命周期事件与溯源指针记录（N:1 weakness_memory）。
 * <p>
 * HIT 事件仅存储 {@code analysisItemId} 外键指针（quote / correction 为 NULL），
 * 读查询通过 {@code LEFT JOIN conversation_analysis_item} 透明回查正本。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MemoryEvent {

    private Long id;
    private Long memoryId;
    private Long userId;
    private String analysisId;
    private Long analysisItemId;
    private String eventType;
    private String dedupKey;
    /** 仅非 HIT 信号落库；HIT 事件落库为 NULL。 */
    private String quote;
    /** 仅非 HIT 信号落库；HIT 事件落库为 NULL。 */
    private String correction;
    private BigDecimal confidence;
    private LocalDateTime createdAt;

    // 读查询 LEFT JOIN conversation_analysis_item 自动填充（非落库）
    private String sentenceId;
    private String originalText;
    private String correctedText;
    private String pointId;
}
