package com.khankiddo.learning.service.conversation;

import com.khankiddo.learning.conversation.EducationalSummaryParser;
import com.khankiddo.learning.dto.admin.AdminAnalysisListResponse;
import com.khankiddo.learning.dto.conversation.ActionCardDiagnosisDto;
import com.khankiddo.learning.dto.conversation.ActionCardDto;
import com.khankiddo.learning.dto.conversation.AnalysisErrorDto;
import com.khankiddo.learning.dto.conversation.AnalysisItemDto;
import com.khankiddo.learning.dto.conversation.ConversationAnalysisDetailDto;
import com.khankiddo.learning.dto.conversation.ConversationAnalysisListResponse;
import com.khankiddo.learning.dto.conversation.EducationalSummaryDto;
import com.khankiddo.learning.dto.conversation.EducationalSummaryReportDto;
import com.khankiddo.learning.dto.conversation.EducationalSummaryStatsDto;
import com.khankiddo.learning.dto.growth.GrowthCardDto;
import com.khankiddo.learning.errant.ErrantEditAnnotationsCodec;
import com.khankiddo.learning.exception.BadRequestException;
import com.khankiddo.learning.growth.GrowthCardReviewService;
import com.khankiddo.learning.knowledge.HabitCardScorer;
import com.khankiddo.learning.knowledge.HabitScoreInput;
import com.khankiddo.learning.knowledge.HabitScoreSupport;
import com.khankiddo.learning.knowledge.KnowledgePointStatsSupport;
import com.khankiddo.learning.knowledge.PointDefinition;
import com.khankiddo.learning.knowledge.PointDictionary;
import com.khankiddo.learning.knowledge.PointScoringSupport;
import com.khankiddo.learning.mapper.ConversationAnalysisItemMapper;
import com.khankiddo.learning.mapper.ConversationAnalysisMapper;
import com.khankiddo.learning.model.ConversationAnalysis;
import com.khankiddo.learning.model.ConversationAnalysisItem;
import com.khankiddo.learning.model.ConversationAnalysisWithUsername;
import com.khankiddo.learning.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.ObjectUtils;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 对话分析读操作查询与详情装配服务：列表、管理员列表、详情、习惯卡打分与诊断合并。
 */
@Component
@RequiredArgsConstructor
public class ConversationAnalysisQueryService {

    private final ConversationAnalysisMapper analysisMapper;
    private final ConversationAnalysisItemMapper itemMapper;
    private final EducationalSummaryParser summaryParser;
    private final PointDictionary pointDictionary;
    private final HabitCardScorer habitCardScorer;
    private final GrowthCardReviewService growthCardReviewService;
    private final ErrantEditAnnotationsCodec errantEditAnnotationsCodec;

    public ConversationAnalysisDetailDto getDetail(String analysisId) {
        Long userId = SecurityUtils.requireUserId();
        ConversationAnalysis analysis = analysisMapper.findByAnalysisIdAndUserId(analysisId, userId)
                .orElseThrow(() -> new BadRequestException("分析记录不存在"));
        return buildDetailFromAnalysis(analysis, analysisId);
    }

    public ConversationAnalysisDetailDto getDetailAsAdmin(String analysisId) {
        SecurityUtils.requireAdmin();
        ConversationAnalysis analysis = analysisMapper.findByAnalysisId(analysisId)
                .orElseThrow(() -> new BadRequestException("分析记录不存在"));
        return buildDetailFromAnalysis(analysis, analysisId);
    }

    public ConversationAnalysisListResponse listForUser(Long userId, int page, int size, String keyword) {
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), 50);
        int offset = (safePage - 1) * safeSize;

        List<ConversationAnalysis> records = StringUtils.hasText(keyword)
                ? analysisMapper.findByConditions(userId, "success", null, null, keyword.trim())
                : analysisMapper.findByUserId(userId, safeSize, offset);

        long total = StringUtils.hasText(keyword)
                ? records.size()
                : analysisMapper.countByUserId(userId);

        List<ConversationAnalysisListResponse.SummaryRow> rows = records.stream()
                .map(record -> {
                    EducationalSummaryStatsDto stats = summaryParser.readPersistedStats(record.getEducationalSummary());
                    ConversationAnalysisListResponse.SummaryRow.SummaryRowBuilder rowBuilder =
                            ConversationAnalysisListResponse.SummaryRow.builder()
                                    .analysisId(record.getAnalysisId())
                                    .status(record.getStatus())
                                    .processingTimeMs(record.getProcessingTimeMs())
                                    .createdAt(record.getCreatedAt())
                                    .preview(buildPreview(record.getConversationContent()))
                                    .contentCharCount(contentCharCount(record.getConversationContent()))
                                    .llmModelId(record.getLlmModelId())
                                    .llmModelName(record.getLlmModelName())
                                    .llmProvider(record.getLlmProvider());
                    if (ObjectUtils.isNotEmpty(stats)) {
                        rowBuilder.performanceScore(stats.getPerformanceScore())
                                .dimensionScores(stats.getDimensionScores());
                    }
                    return rowBuilder.build();
                })
                .collect(Collectors.toList());

        return ConversationAnalysisListResponse.builder().total(total).records(rows).build();
    }

    public AdminAnalysisListResponse listAllAsAdmin(int page, int size, String keyword, String username) {
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), 50);
        int offset = (safePage - 1) * safeSize;
        String trimmedKeyword = StringUtils.hasText(keyword) ? keyword.trim() : null;
        String trimmedUsername = StringUtils.hasText(username) ? username.trim() : null;

        List<ConversationAnalysisWithUsername> records =
                analysisMapper.findAllWithUsername(trimmedKeyword, trimmedUsername, safeSize, offset);
        long total = analysisMapper.countAllWithKeyword(trimmedKeyword, trimmedUsername);

        List<AdminAnalysisListResponse.SummaryRow> rows = records.stream()
                .map(record -> {
                    EducationalSummaryStatsDto stats = summaryParser.readPersistedStats(record.getEducationalSummary());
                    AdminAnalysisListResponse.SummaryRow.SummaryRowBuilder rowBuilder =
                            AdminAnalysisListResponse.SummaryRow.builder()
                                    .analysisId(record.getAnalysisId())
                                    .userId(record.getUserId())
                                    .username(record.getUsername())
                                    .status(record.getStatus())
                                    .processingTimeMs(record.getProcessingTimeMs())
                                    .createdAt(record.getCreatedAt())
                                    .preview(buildPreview(record.getConversationContent()))
                                    .contentCharCount(contentCharCount(record.getConversationContent()))
                                    .llmModelId(record.getLlmModelId())
                                    .llmModelName(record.getLlmModelName())
                                    .llmProvider(record.getLlmProvider());
                    if (ObjectUtils.isNotEmpty(stats)) {
                        rowBuilder.performanceScore(stats.getPerformanceScore())
                                .dimensionScores(stats.getDimensionScores());
                    }
                    return rowBuilder.build();
                })
                .collect(Collectors.toList());

        return AdminAnalysisListResponse.builder().total(total).records(rows).build();
    }

    /**
     * 由持久化的错误行（含 {@code pointId}）组装打分器输入。中文表达不参与习惯竞争。
     */
    HabitCardScorer.HabitScoreResult buildHabitScoreResult(List<ConversationAnalysisItem> rows) {
        return buildHabitScoreResult(rows, List.of());
    }

    HabitCardScorer.HabitScoreResult buildHabitScoreResult(
            List<ConversationAnalysisItem> rows,
            List<ActionCardDiagnosisDto> diagnoses) {
        if (!HabitScoreSupport.hasAnyPointId(rows)) {
            return new HabitCardScorer.HabitScoreResult(null, List.of(), List.of());
        }

        HabitCardScorer.HabitScoreResult result = habitCardScorer.score(new HabitScoreInput(
                HabitScoreSupport.errorHitsFromItems(rows, pointDictionary)));
        return mergeActionCardDiagnoses(result, diagnoses);
    }

    private ConversationAnalysisDetailDto buildDetailFromAnalysis(ConversationAnalysis analysis, String analysisId) {
        List<ConversationAnalysisItem> rows = itemMapper.findByAnalysisId(analysisId);
        Map<Long, AnalysisItemDto> grouped = new LinkedHashMap<>();
        for (ConversationAnalysisItem row : rows) {
            AnalysisItemDto item = grouped.computeIfAbsent(row.getSentenceId(), id -> AnalysisItemDto.builder()
                    .sentenceId(id)
                    .originalSentence(row.getOriginalSentence())
                    .suggestion(row.getSuggestion())
                    .errors(new ArrayList<>())
                    .build());
            PointDefinition definition = StringUtils.hasText(row.getPointId())
                    ? pointDictionary.resolveOrFallback(row.getPointId())
                    : null;
            String displayType = definition != null ? definition.titleZh() : null;
            String errorLevel = definition != null
                    ? PointScoringSupport.errorLevel(definition)
                    : "STYLE";
            item.getErrors().add(AnalysisErrorDto.builder()
                    .pointId(definition != null ? definition.pointId() : row.getPointId())
                    .type(displayType)
                    .point(row.getErrorPoint())
                    .errorLevel(errorLevel)
                    .familyId(definition != null ? definition.familyId() : null)
                    .familyTitleZh(definition != null
                            ? KnowledgePointStatsSupport.familyTitle(pointDictionary, definition.familyId())
                            : null)
                    .channel(definition != null ? definition.channel().getJsonValue() : null)
                    .build());
        }

        List<AnalysisItemDto> items = new ArrayList<>(grouped.values());
        errantEditAnnotationsCodec.mergeIntoItems(items, analysis.getEditAnnotations());
        EducationalSummaryDto summaryRoot = summaryParser.fromJson(analysis.getEducationalSummary());
        EducationalSummaryDto enrichedSummary = summaryParser.hasPersistedScores(summaryRoot)
                ? summaryRoot
                : summaryParser.enrichReportWithScores(
                        summaryRoot, items, resolveTotalSentences(summaryRoot, items.size()));

        HabitCardScorer.HabitScoreResult habitScoreResult =
                buildHabitScoreResult(rows, enrichedSummary.getActionCardDiagnoses());

        Optional<GrowthCardDto> habitCard = growthCardReviewService.findHabitCardForAnalysis(analysisId);
        String habitGrowthMintStatus = growthCardReviewService.resolveHabitMintStatus(habitCard.isPresent());
        List<GrowthCardDto> growthCards = growthCardReviewService.listByAnalysis(analysisId);

        return ConversationAnalysisDetailDto.builder()
                .analysisId(analysis.getAnalysisId())
                .conversationContent(analysis.getConversationContent())
                .status(analysis.getStatus())
                .errorMessage(analysis.getErrorMessage())
                .processingTimeMs(analysis.getProcessingTimeMs())
                .createdAt(analysis.getCreatedAt())
                .llmModelId(analysis.getLlmModelId())
                .llmModelName(analysis.getLlmModelName())
                .llmProvider(analysis.getLlmProvider())
                .educationalSummary(enrichedSummary)
                .items(items)
                .errorTypeDistribution(List.of())
                .actionCards(habitScoreResult.actionCards())
                .familyDistribution(habitScoreResult.familyDistribution())
                .habitGrowthMintStatus(habitGrowthMintStatus)
                .growthCards(growthCards)
                .build();
    }

    private HabitCardScorer.HabitScoreResult mergeActionCardDiagnoses(
            HabitCardScorer.HabitScoreResult result,
            List<ActionCardDiagnosisDto> diagnoses) {
        if (ObjectUtils.isEmpty(result)
                || CollectionUtils.isEmpty(result.actionCards())
                || CollectionUtils.isEmpty(diagnoses)) {
            return result;
        }
        Map<Integer, ActionCardDiagnosisDto> byRank = new HashMap<>();
        Map<String, ActionCardDiagnosisDto> byHabitKey = new HashMap<>();
        Map<String, ActionCardDiagnosisDto> byPointId = new HashMap<>();
        for (ActionCardDiagnosisDto diagnosis : diagnoses) {
            if (!StringUtils.hasText(diagnosis.getDiagnosisZh())) {
                continue;
            }
            if (diagnosis.getRank() != null) {
                byRank.put(diagnosis.getRank(), diagnosis);
            }
            if (StringUtils.hasText(diagnosis.getHabitKey())) {
                byHabitKey.put(diagnosis.getHabitKey(), diagnosis);
            }
            if (StringUtils.hasText(diagnosis.getPointId())) {
                byPointId.put(diagnosis.getPointId(), diagnosis);
            }
        }
        for (ActionCardDto card : result.actionCards()) {
            ActionCardDiagnosisDto diagnosis = Optional.ofNullable(byHabitKey.get(card.getHabitKey()))
                    .orElseGet(() -> Optional.ofNullable(byPointId.get(card.getPointId()))
                            .orElse(byRank.get(card.getRank())));
            if (diagnosis != null && StringUtils.hasText(diagnosis.getDiagnosisZh())) {
                card.setDiagnosisZh(diagnosis.getDiagnosisZh().trim());
            }
        }
        return result;
    }

    private int resolveTotalSentences(EducationalSummaryDto summaryRoot, int fallbackFromItems) {
        if (ObjectUtils.isEmpty(summaryRoot) || ObjectUtils.isEmpty(summaryRoot.getReport())) {
            return Math.max(1, fallbackFromItems);
        }
        EducationalSummaryReportDto report = summaryRoot.getReport();
        EducationalSummaryStatsDto stats = report.getOverallStats();
        if (ObjectUtils.isEmpty(stats) || stats.getTotalSentences() == null) {
            return Math.max(1, fallbackFromItems);
        }
        return Math.max(1, stats.getTotalSentences());
    }

    private String buildPreview(String content) {
        if (!StringUtils.hasText(content)) {
            return "";
        }
        String normalized = content.replaceAll("\\s+", " ").trim();
        return normalized.length() <= 80 ? normalized : normalized.substring(0, 80) + "...";
    }

    private int contentCharCount(String content) {
        return StringUtils.hasText(content) ? content.length() : 0;
    }
}
