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
public class ReadingBookDetailDto {

    private ReadingBookSummaryDto book;
    private List<ReadingChapterTocDto> chapters;
    private List<ReadingCollectedCardDto> collectedCards;
}
