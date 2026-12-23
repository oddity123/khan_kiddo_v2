package com.khankiddo.learning.reading.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class ReadingCollectRequest {

    @NotBlank
    private String bookId;

    @NotBlank
    private String mode;

    @NotBlank
    private String front;

    private String back;

    private String reason;

    private String contextSentence;

    private String chapterTitle;
}
