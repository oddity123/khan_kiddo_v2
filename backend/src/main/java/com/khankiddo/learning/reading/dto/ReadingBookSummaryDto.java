package com.khankiddo.learning.reading.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReadingBookSummaryDto {

    private String bookId;
    private String title;
    private String author;
    private String format;
    private String coverTheme;
    private int totalChapters;
    private int totalWords;
    private int currentChapterIndex;
    private BigDecimal scrollProgress;
    private LocalDateTime lastReadAt;
    private LocalDateTime createdAt;
}
