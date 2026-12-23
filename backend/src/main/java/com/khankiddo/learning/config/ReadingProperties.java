package com.khankiddo.learning.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.List;

@Data
@Component
@ConfigurationProperties(prefix = "app.reading")
public class ReadingProperties {

    private List<String> allowedExtensions = List.of("epub");

    private long maxFileSizeBytes = 20L * 1024 * 1024;

    private int maxChapters = 400;

    private int maxChapterChars = 200_000;

    private int maxLookupTextChars = 800;

    private int maxContextSentenceChars = 1500;

    private long lookupCacheMaxSize = 2000;

    private long lookupCacheTtlMinutes = 120;

    private String lookupModelId = "";
}
