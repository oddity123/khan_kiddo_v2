package com.khankiddo.learning.prompt;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.lang3.ObjectUtils;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 练习提示词 metadata 的单点编解码。标记为单行纯文本，兼容 ChatGPT API {@code content.parts}
 * 与网页复制粘贴。
 */
public final class PracticePromptMetaSupport {

    static final String MARKER_PREFIX = "[KK_META v1 ";

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private PracticePromptMetaSupport() {
    }

    public static String formatMarker(PracticePromptMeta meta) {
        PracticePromptMeta payload = meta == null
                ? PracticePromptMeta.minimal()
                : new PracticePromptMeta(
                        PracticePromptMeta.TYPE,
                        copyLongs(meta.memoryIds()),
                        copyStrings(meta.cardIds()),
                        copyStrings(meta.pointIds()));
        try {
            return MARKER_PREFIX + MAPPER.writeValueAsString(payload) + "]";
        } catch (Exception ex) {
            return MARKER_PREFIX + "{\"type\":\"" + PracticePromptMeta.TYPE + "\"}]";
        }
    }

    public static boolean containsMetaMarker(String text) {
        return StringUtils.hasText(text) && text.contains(MARKER_PREFIX);
    }

    /**
     * 解析文本中第一处合法标记。格式损坏或 type 不匹配时返回 empty，不抛异常。
     */
    public static Optional<PracticePromptMeta> parseMeta(String text) {
        if (!containsMetaMarker(text)) {
            return Optional.empty();
        }
        int markerStart = text.indexOf(MARKER_PREFIX);
        int jsonStart = markerStart + MARKER_PREFIX.length();
        if (jsonStart >= text.length() || text.charAt(jsonStart) != '{') {
            return Optional.empty();
        }
        int jsonEnd = findJsonObjectEnd(text, jsonStart);
        if (jsonEnd < 0 || jsonEnd + 1 >= text.length() || text.charAt(jsonEnd + 1) != ']') {
            return Optional.empty();
        }
        try {
            PracticePromptMeta parsed = MAPPER.readValue(text.substring(jsonStart, jsonEnd + 1), PracticePromptMeta.class);
            if (parsed == null || !PracticePromptMeta.TYPE.equals(parsed.type())) {
                return Optional.empty();
            }
            return Optional.of(parsed);
        } catch (Exception ex) {
            return Optional.empty();
        }
    }

    private static int findJsonObjectEnd(String text, int jsonStart) {
        int depth = 0;
        boolean inString = false;
        boolean escaped = false;
        for (int i = jsonStart; i < text.length(); i++) {
            char c = text.charAt(i);
            if (inString) {
                if (escaped) {
                    escaped = false;
                } else if (c == '\\') {
                    escaped = true;
                } else if (c == '"') {
                    inString = false;
                }
                continue;
            }
            if (c == '"') {
                inString = true;
                continue;
            }
            if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
        }
        return -1;
    }

    private static List<Long> copyLongs(List<Long> ids) {
        if (CollectionUtils.isEmpty(ids)) {
            return null;
        }
        List<Long> copy = new ArrayList<>();
        for (Long id : ids) {
            if (ObjectUtils.isNotEmpty(id)) {
                copy.add(id);
            }
        }
        return copy.isEmpty() ? null : List.copyOf(copy);
    }

    private static List<String> copyStrings(List<String> ids) {
        if (CollectionUtils.isEmpty(ids)) {
            return null;
        }
        List<String> copy = new ArrayList<>();
        for (String id : ids) {
            if (StringUtils.hasText(id)) {
                copy.add(id.trim());
            }
        }
        return copy.isEmpty() ? null : List.copyOf(copy);
    }
}
