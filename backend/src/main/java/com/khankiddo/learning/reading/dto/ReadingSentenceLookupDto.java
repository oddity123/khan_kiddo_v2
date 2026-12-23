package com.khankiddo.learning.reading.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReadingSentenceLookupDto {

    private String translation;
    private List<PhraseItem> phrases;
    private String insight;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PhraseItem {
        private String phrase;
        private String meaning;
        private String note;
    }
}
