package com.khankiddo.learning.memory.consolidation;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class MemoryConsolidationResult {

    private List<OperationDto> operations;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class OperationDto {
        private String op;
        private Long targetMemoryId;
        private String title;
        private String triggerCue;
        private String anchorPointId;
        private List<Long> itemIds;
        private String canonicalBad;
        private String canonicalGood;
    }
}
