package com.khankiddo.learning.reading.lookup;

import com.khankiddo.learning.exception.BadRequestException;
import org.springframework.util.StringUtils;

import java.util.Locale;

public enum ReadingLookupMode {
    WORD("word"),
    SENTENCE("sentence");

    private final String wireValue;

    ReadingLookupMode(String wireValue) {
        this.wireValue = wireValue;
    }

    public String wireValue() {
        return wireValue;
    }

    public static ReadingLookupMode fromString(String raw) {
        if (!StringUtils.hasText(raw)) {
            throw new BadRequestException("查词/解读模式不能为空");
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        for (ReadingLookupMode mode : values()) {
            if (mode.wireValue.equals(normalized)) {
                return mode;
            }
        }
        throw new BadRequestException("不支持的查词/解读模式: " + raw);
    }
}
