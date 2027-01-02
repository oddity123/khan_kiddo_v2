package com.khankiddo.learning.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

@Data
@Component
@ConfigurationProperties(prefix = "app.analysis-task")
public class AnalysisTaskProperties {

    public static final Set<String> DEFAULT_ALLOWED_SOURCE_TYPES = Set.of(
            "chatgpt_history",
            "chatgpt_share",
            "chatgpt_mcp"
    );

    private boolean enabled = true;

    /** 扩展轮询建议间隔（毫秒），经 config 暴露。 */
    private long pollIntervalMs = 2000;

    /** 扩展轮询建议总超时（毫秒）。 */
    private long pollTimeoutMs = 900_000;

    /** 允许提交的异步分析任务来源类型。 */
    private List<String> allowedSourceTypes = List.of(
            "chatgpt_history",
            "chatgpt_share",
            "chatgpt_mcp"
    );

    public Set<String> normalizedAllowedSourceTypes() {
        if (CollectionUtils.isEmpty(allowedSourceTypes)) {
            return DEFAULT_ALLOWED_SOURCE_TYPES;
        }
        Set<String> normalized = allowedSourceTypes.stream()
                .filter(StringUtils::hasText)
                .map(s -> s.trim().toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());
        return normalized.isEmpty() ? DEFAULT_ALLOWED_SOURCE_TYPES : normalized;
    }
}
