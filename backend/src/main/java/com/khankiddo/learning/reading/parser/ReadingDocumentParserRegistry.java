package com.khankiddo.learning.reading.parser;

import com.khankiddo.learning.config.ReadingProperties;
import com.khankiddo.learning.exception.BadRequestException;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Component
public class ReadingDocumentParserRegistry {

    private final ReadingProperties properties;
    private final Map<String, ReadingDocumentParser> parsersByExtension;

    public ReadingDocumentParserRegistry(
            ReadingProperties properties,
            List<ReadingDocumentParser> parsers) {
        this.properties = properties;
        Map<String, ReadingDocumentParser> map = new LinkedHashMap<>();
        if (!CollectionUtils.isEmpty(parsers)) {
            for (ReadingDocumentParser parser : parsers) {
                for (String ext : parser.supportedExtensions()) {
                    if (StringUtils.hasText(ext)) {
                        map.put(ext.trim().toLowerCase(Locale.ROOT), parser);
                    }
                }
            }
        }
        this.parsersByExtension = Map.copyOf(map);
    }

    public List<String> allowedExtensions() {
        List<String> configured = properties.getAllowedExtensions();
        if (CollectionUtils.isEmpty(configured)) {
            return List.of("epub");
        }
        return configured.stream()
                .filter(StringUtils::hasText)
                .map(ext -> ext.trim().toLowerCase(Locale.ROOT))
                .distinct()
                .toList();
    }

    public ReadingDocumentParser resolveForFilename(String filename) {
        String ext = extractExtension(filename);
        List<String> allowed = allowedExtensions();
        if (!StringUtils.hasText(ext) || !allowed.contains(ext)) {
            throw new BadRequestException("当前仅支持导入 " + String.join(" / ", allowed) + " 格式文件");
        }
        ReadingDocumentParser parser = parsersByExtension.get(ext);
        if (parser == null) {
            throw new BadRequestException("暂不支持解析该格式: " + ext);
        }
        return parser;
    }

    public static String extractExtension(String filename) {
        if (!StringUtils.hasText(filename)) {
            return "";
        }
        String trimmed = filename.trim();
        int dot = trimmed.lastIndexOf('.');
        if (dot < 0 || dot == trimmed.length() - 1) {
            return "";
        }
        return trimmed.substring(dot + 1).toLowerCase(Locale.ROOT);
    }
}
