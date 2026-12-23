package com.khankiddo.learning.reading.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReadingChapter {

    private Long id;
    private String bookId;
    private Integer chapterIndex;
    private String title;
    private String contentHtml;
    private Integer wordCount;
    private LocalDateTime createdAt;
}
