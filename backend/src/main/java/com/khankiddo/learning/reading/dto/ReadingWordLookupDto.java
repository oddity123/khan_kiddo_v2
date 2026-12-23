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
public class ReadingWordLookupDto {

    private String word;
    private String lemma;
    private String phonetic;
    private List<SenseItem> senses;
    private String contextMeaning;
    private List<CollocationItem> collocations;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SenseItem {
        private String partOfSpeech;
        private String meaning;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CollocationItem {
        private String phrase;
        private String meaning;
    }
}
