package com.khankiddo.learning.mcp;

import com.khankiddo.learning.config.McpProperties;
import com.khankiddo.learning.dto.conversation.ActionCardDto;
import com.khankiddo.learning.dto.conversation.AnalysisErrorDto;
import com.khankiddo.learning.dto.conversation.AnalysisItemDto;
import com.khankiddo.learning.dto.conversation.ChineseExpressionDto;
import com.khankiddo.learning.dto.conversation.ConversationAnalysisDetailDto;
import com.khankiddo.learning.dto.conversation.EducationalSummaryDto;
import com.khankiddo.learning.dto.conversation.EducationalSummaryOverallDto;
import com.khankiddo.learning.dto.conversation.EducationalSummaryReportDto;
import com.khankiddo.learning.dto.conversation.EducationalSummaryStatsDto;
import com.khankiddo.learning.dto.conversation.PerformanceDimensionScoresDto;
import com.khankiddo.learning.memory.dto.AnalysisMemoryInsightsResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 将分析详情 DTO 裁剪为适合大模型阅读的紧凑结构。
 */
@Component
@RequiredArgsConstructor
public class McpAnalysisReportFormatter {

    private final McpProperties mcpProperties;

    public String formatReportUrl(String analysisId) {
        if (!StringUtils.hasText(analysisId)) {
            return null;
        }
        return mcpProperties.normalizedPublicBaseUrl() + "/conversation/analyses/" + analysisId.trim();
    }

    public Map<String, Object> formatDetail(ConversationAnalysisDetailDto detail, int maxSentenceItems) {
        return formatDetail(detail, maxSentenceItems, null);
    }

    public Map<String, Object> formatDetail(
            ConversationAnalysisDetailDto detail,
            int maxSentenceItems,
            AnalysisMemoryInsightsResponse memoryInsights) {
        int cap = Math.max(1, Math.min(maxSentenceItems, 50));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("analysisId", detail.getAnalysisId());
        out.put("status", detail.getStatus());
        out.put("createdAt", detail.getCreatedAt());
        out.put("reportUrl", formatReportUrl(detail.getAnalysisId()));
        if (StringUtils.hasText(detail.getErrorMessage())) {
            out.put("errorMessage", detail.getErrorMessage());
        }

        EducationalSummaryDto summary = detail.getEducationalSummary();
        EducationalSummaryReportDto report = summary != null ? summary.getReport() : null;
        EducationalSummaryStatsDto stats = report != null ? report.getOverallStats() : null;
        EducationalSummaryOverallDto overall = report != null ? report.getOverallSummary() : null;

        if (stats != null) {
            out.put("performanceScore", stats.getPerformanceScore());
            out.put("dimensionScores", formatDimensionScores(stats.getDimensionScores()));
            out.put("totalSentences", stats.getTotalSentences());
            out.put("totalIssues", stats.getTotalIssues());
            out.put("chineseExpressionCount", stats.getChineseExpressionCount());
            out.put("mainCategory", stats.getMainCategory());
        }
        if (overall != null && StringUtils.hasText(overall.getLevelSummary())) {
            out.put("levelSummary", overall.getLevelSummary());
        }

        out.put("actionCards", formatActionCards(detail.getActionCards()));
        out.put("chineseExpressions", formatChineseExpressions(
                summary != null ? summary.getChineseExpressions() : null, cap));

        List<AnalysisItemDto> items = detail.getItems() != null ? detail.getItems() : List.of();
        out.put("totalSentenceItems", items.size());
        out.put("sentenceFeedback", items.stream()
                .limit(cap)
                .map(this::formatItem)
                .toList());
        out.put("growthCardsCount", CollectionUtils.isEmpty(detail.getGrowthCards())
                ? 0
                : detail.getGrowthCards().size());
        if (memoryInsights != null) {
            out.put("memoryStatus", memoryInsights.getMemoryStatus());
            if (!CollectionUtils.isEmpty(memoryInsights.getRelapses())
                    || !CollectionUtils.isEmpty(memoryInsights.getTransfers())) {
                Map<String, Object> insightsMap = new LinkedHashMap<>();
                insightsMap.put("relapses", memoryInsights.getRelapses().stream().map(r -> {
                    Map<String, Object> rm = new LinkedHashMap<>();
                    rm.put("memoryId", r.getMemoryId());
                    rm.put("title", r.getTitle());
                    rm.put("triggerCue", r.getTriggerCue());
                    rm.put("status", r.getStatus());
                    rm.put("hitCount", r.getHitCount());
                    rm.put("firstTime", r.isFirstTime());
                    rm.put("masteryLevel", r.getMasteryLevel());
                    return rm;
                }).toList());
                insightsMap.put("transfers", memoryInsights.getTransfers().stream().map(t -> {
                    Map<String, Object> tm = new LinkedHashMap<>();
                    tm.put("memoryId", t.getMemoryId());
                    tm.put("title", t.getTitle());
                    tm.put("eventType", t.getEventType());
                    tm.put("quote", t.getQuote());
                    tm.put("masteryLevel", t.getMasteryLevel());
                    return tm;
                }).toList());
                out.put("memoryInsights", insightsMap);
            }
        }
        return out;
    }

    public Map<String, Object> formatDimensionScores(PerformanceDimensionScoresDto scores) {
        if (scores == null) {
            return null;
        }
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("naturalness", scores.getNaturalness());
        map.put("accuracy", scores.getAccuracy());
        map.put("fluency", scores.getFluency());
        map.put("lexical", scores.getLexical());
        return map;
    }

    private List<Map<String, Object>> formatActionCards(List<ActionCardDto> cards) {
        if (CollectionUtils.isEmpty(cards)) {
            return List.of();
        }
        return cards.stream()
                .limit(3)
                .map(card -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("rank", card.getRank());
                    m.put("habitKey", card.getHabitKey());
                    m.put("pointId", card.getPointId());
                    m.put("headlineZh", card.getHeadlineZh());
                    m.put("titleZh", card.getTitleZh());
                    m.put("diagnosisZh", card.getDiagnosisZh());
                    m.put("whyZh", card.getWhyZh());
                    m.put("actionHintZh", card.getActionHintZh());
                    m.put("errorCount", card.getErrorCount());
                    m.put("examples", formatExamples(card.getExamples()));
                    return m;
                })
                .toList();
    }

    private List<Map<String, Object>> formatExamples(List<ActionCardDto.ExampleDto> examples) {
        if (CollectionUtils.isEmpty(examples)) {
            return List.of();
        }
        return examples.stream()
                .limit(5)
                .map(ex -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("originalSentence", ex.getOriginalSentence());
                    m.put("errorPoint", ex.getErrorPoint());
                    m.put("suggestion", ex.getSuggestion());
                    return m;
                })
                .toList();
    }

    private List<Map<String, Object>> formatChineseExpressions(List<ChineseExpressionDto> list, int cap) {
        if (CollectionUtils.isEmpty(list)) {
            return List.of();
        }
        return list.stream()
                .limit(cap)
                .map(item -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("originalSentence", item.getOriginalSentence());
                    m.put("front", item.getFront());
                    m.put("back", item.getBack());
                    m.put("reason", item.getReason());
                    return m;
                })
                .toList();
    }

    private Map<String, Object> formatItem(AnalysisItemDto item) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("originalSentence", item.getOriginalSentence());
        m.put("suggestion", item.getSuggestion());
        List<AnalysisErrorDto> errors = item.getErrors() != null ? item.getErrors() : List.of();
        m.put("errors", errors.stream().map(err -> {
            Map<String, Object> em = new LinkedHashMap<>();
            em.put("pointId", err.getPointId());
            em.put("type", err.getType());
            em.put("point", err.getPoint());
            em.put("familyTitleZh", err.getFamilyTitleZh());
            em.put("errorLevel", err.getErrorLevel());
            return em;
        }).toList());
        return m;
    }
}
