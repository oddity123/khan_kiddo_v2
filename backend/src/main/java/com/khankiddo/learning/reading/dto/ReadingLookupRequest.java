package com.khankiddo.learning.reading.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class ReadingLookupRequest {

    @NotBlank
    private String mode;

    @NotBlank
    private String text;

    private String contextSentence;

    private String bookId;
}
