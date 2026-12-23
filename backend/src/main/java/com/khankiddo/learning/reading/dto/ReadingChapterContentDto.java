package com.khankiddo.learning.reading.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReadingChapterContentDto {

    private String bookId;
    private int chapterIndex;
    private String title;
    private String contentHtml;
    private int wordCount;
    private int totalChapters;
}
