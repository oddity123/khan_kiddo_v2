package com.khankiddo.learning.reading.model;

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
public class ReadingBook {

    private Long id;
    private String bookId;
    private Long userId;
    private String title;
    private String author;
    private String format;
    private String coverTheme;
    private Integer totalChapters;
    private Integer totalWords;
    private Integer currentChapterIndex;
    private BigDecimal scrollProgress;
    private LocalDateTime lastReadAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
