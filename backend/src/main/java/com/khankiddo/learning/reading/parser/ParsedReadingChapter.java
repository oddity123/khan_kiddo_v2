package com.khankiddo.learning.reading.parser;

public record ParsedReadingChapter(
        String title,
        String contentHtml,
        int wordCount) {
}
