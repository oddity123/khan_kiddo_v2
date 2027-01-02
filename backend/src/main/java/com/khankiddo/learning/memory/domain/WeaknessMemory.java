package com.khankiddo.learning.memory.domain;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 口语薄弱点长期记忆主表实体：语义微习惯（打破 userId+pointId 唯一约束）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WeaknessMemory {

    private Long id;
    private Long userId;
    private String title;
    /**
     * 开口前 1 秒自检提示
     */
    private String triggerCue;
    /**
     * 最具代表性的典型错句（0-JOIN 展示）
     */
    private String canonicalBad;
    /**
     * 最具代表性的对应地道改写
     */
    private String canonicalGood;
    private String memoryType;
    private String familyId;
    private String pointId;
    private String status;
    private Integer hitCount;
    private Integer recentHitCount;
    /** 累计带练标记次数（用于冷却与观察，不阻塞 MASTERED 晋升）。 */
    private Integer practicedCount;
    private Integer correctCount;
    private BigDecimal masteryLevel;
    private Integer consecutiveCorrect;
    private LocalDateTime firstSeenAt;
    private LocalDateTime lastSeenAt;
    private LocalDateTime lastPracticedAt;
    private LocalDateTime nextReviewAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
