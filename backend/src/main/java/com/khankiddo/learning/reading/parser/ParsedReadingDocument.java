package com.khankiddo.learning.reading.parser;

import java.util.List;

public record ParsedReadingDocument(
        String title,
        String author,
        String format,
        List<ParsedReadingChapter> chapters,
        int totalWords) {
}
