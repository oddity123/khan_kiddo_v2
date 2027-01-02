package com.khankiddo.learning.memory.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 单场分析的跨场记忆追踪透出 DTO（复发/新发现微习惯 + 正向迁移进步）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AnalysisMemoryInsightsResponse {

    private String analysisId;

    /**
     * 记忆异步处理状态：PENDING | DONE | FAILED | SKIPPED
     */
    private String memoryStatus;

    @Builder.Default
    private List<RelapseInsight> relapses = new ArrayList<>();

    @Builder.Default
    private List<TransferInsight> transfers = new ArrayList<>();

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ExampleSnippet {
        private String analysisId;
        private String sentenceId;
        private String originalText;
        private String correctedText;
        private LocalDateTime createdAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RelapseInsight {
        private Long memoryId;
        private String title;
        private String triggerCue;
        private String status;
        private String pointId;
        private Integer hitCount;
        private boolean firstTime;
        private BigDecimal masteryLevel;
        @Builder.Default
        private List<ExampleSnippet> currentExamples = new ArrayList<>();
        private ExampleSnippet previousExample;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TransferInsight {
        private Long memoryId;
        private String title;
        private String triggerCue;
        private String status;
        private String pointId;
        private String eventType;
        private String quote;
        private String correction;
        private BigDecimal masteryLevel;
        private LocalDateTime createdAt;
    }
}
