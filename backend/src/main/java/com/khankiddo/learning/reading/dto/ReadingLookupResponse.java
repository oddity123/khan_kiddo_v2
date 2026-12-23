package com.khankiddo.learning.reading.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReadingLookupResponse {

    private String mode;
    private String text;
    private ReadingWordLookupDto wordResult;
    private ReadingSentenceLookupDto sentenceResult;
}
