package com.khankiddo.learning.conversation;

import com.khankiddo.learning.ai.conversation.model.GrammarAnalysisResult;
import com.khankiddo.learning.ai.conversation.model.GrammarErrorDto;
import com.khankiddo.learning.ai.conversation.model.GrammarSentenceItemDto;
import com.khankiddo.learning.config.PerformanceScoringProperties;
import com.khankiddo.learning.conversation.scoring.PerformanceScoringInput;
import com.khankiddo.learning.dto.conversation.AnalysisErrorDto;
import com.khankiddo.learning.dto.conversation.AnalysisItemDto;
import com.khankiddo.learning.dto.conversation.ChineseExpressionDto;
import com.khankiddo.learning.dto.conversation.ConversationAnalysisResultDto;
import com.khankiddo.learning.errant.ErrantEditAnnotationService;
import com.khankiddo.learning.knowledge.HabitCardScorer;
import com.khankiddo.learning.knowledge.HabitScoreInput;
import com.khankiddo.learning.knowledge.HabitScoreSupport;
import com.khankiddo.learning.knowledge.KnowledgePointStatsSupport;
import com.khankiddo.learning.knowledge.PointDefinition;
import com.khankiddo.learning.knowledge.PointDictionary;
import com.khankiddo.learning.llm.ResolvedLlmModel;
import com.khankiddo.learning.model.enums.ErrorLevel;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.ObjectUtils;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Stage 2 后处理与结果装配：展示条目映射、ERRANT 操作批注、习惯卡打分、评分分母统计及最终 DTO 组装。
 */
@Component
@RequiredArgsConstructor
public class ConversationAnalysisResultAssembler {

    private final PointDictionary pointDictionary;
    private final ErrantEditAnnotationService errantEditAnnotationService;
    private final HabitCardScorer habitCardScorer;
    private final PerformanceScoringProperties performanceScoringProperties;

    public EnrichedGrammar enrich(GrammarAnalysisResult grammar, List<String> englishSentences) {
        List<AnalysisItemDto> items = toDisplayItems(grammar);
        // Stage2 完成后软依赖 ERRANT：仅补 R/M/U 操作编辑，不影响习惯打分
        errantEditAnnotationService.enrich(items);
        HabitCardScorer.HabitScoreResult habitScoreResult = buildHabitScoreResult(grammar);

        int cleanedErrorItemCount = ObjectUtils.isEmpty(grammar) || CollectionUtils.isEmpty(grammar.getItems())
                ? 0
                : grammar.getItems().size();
        int englishPracticeCount = PerformanceScoringInput.effectiveScoringDenominator(
                englishSentences,
                cleanedErrorItemCount,
                performanceScoringProperties.getMinEffectiveSentenceWords());
        int totalErrors = countErrors(grammar);
        return new EnrichedGrammar(items, habitScoreResult, englishPracticeCount, totalErrors);
    }

    public ConversationAnalysisResultDto assemble(
            String analysisId,
            long startMs,
            ResolvedLlmModel model,
            int userCount,
            EnrichedGrammar enriched,
            List<ChineseExpressionDto> chineseExpressions,
            EducationalSummaryStage.Outcome summaryOutcome) {
        int chineseCount = CollectionUtils.isEmpty(chineseExpressions) ? 0 : chineseExpressions.size();
        Map<String, Object> analysisResults = new LinkedHashMap<>();
        analysisResults.put("items", enriched.items());
        analysisResults.put("totalSentences", userCount);
        analysisResults.put("englishPracticeCount", enriched.englishPracticeCount());
        analysisResults.put("totalErrors", enriched.totalErrors());
        analysisResults.put("chineseExpressionCount", chineseCount);
        analysisResults.put("educationalSummary", summaryOutcome.report());
        analysisResults.put("actionCards", enriched.habitScoreResult().actionCards());
        analysisResults.put("familyDistribution", enriched.habitScoreResult().familyDistribution());
        analysisResults.put("summaryDegraded", summaryOutcome.degraded());
        if (summaryOutcome.degraded()) {
            analysisResults.put("summaryDegradedReason", summaryOutcome.degradedReason());
        }

        long elapsed = System.currentTimeMillis() - startMs;
        return ConversationAnalysisResultDto.builder()
                .analysisId(analysisId)
                .analyzedAt(LocalDateTime.now())
                .processingTimeMs(elapsed)
                .status("success")
                .analysisResults(analysisResults)
                .educationalSummaryJson(summaryOutcome.summaryJson())
                .llmModelId(model.getId())
                .llmModelName(model.getConfig().getModelName())
                .llmProvider(model.getProvider())
                .build();
    }

    List<AnalysisItemDto> toDisplayItems(GrammarAnalysisResult grammar) {
        List<AnalysisItemDto> items = new ArrayList<>();
        if (ObjectUtils.isEmpty(grammar) || CollectionUtils.isEmpty(grammar.getItems())) {
            return items;
        }
        long sentenceId = 1;
        for (GrammarSentenceItemDto raw : grammar.getItems()) {
            List<AnalysisErrorDto> errors = new ArrayList<>();
            if (!CollectionUtils.isEmpty(raw.getErrors())) {
                for (GrammarErrorDto error : raw.getErrors()) {
                    errors.add(toAnalysisErrorDto(error));
                }
            }
            items.add(AnalysisItemDto.builder()
                    .sentenceId(sentenceId++)
                    .originalSentence(raw.getOriginalSentence())
                    .suggestion(raw.getSuggestion())
                    .errors(errors)
                    .build());
        }
        return items;
    }

    private AnalysisErrorDto toAnalysisErrorDto(GrammarErrorDto error) {
        PointDefinition definition = pointDictionary.resolveOrFallback(error.getPointId());
        ErrorLevel level = resolveErrorLevel(definition.errorLevel());
        return AnalysisErrorDto.builder()
                .pointId(definition.pointId())
                .type(definition.titleZh())
                .point(error.getPoint())
                .errorLevel(level.name())
                .familyId(definition.familyId())
                .familyTitleZh(KnowledgePointStatsSupport.familyTitle(pointDictionary, definition.familyId()))
                .channel(definition.channel().getJsonValue())
                .build();
    }

    private static ErrorLevel resolveErrorLevel(String rawLevel) {
        if (!StringUtils.hasText(rawLevel)) {
            return ErrorLevel.STYLE;
        }
        try {
            return ErrorLevel.valueOf(rawLevel.trim());
        } catch (IllegalArgumentException ex) {
            return ErrorLevel.STYLE;
        }
    }

    private HabitCardScorer.HabitScoreResult buildHabitScoreResult(GrammarAnalysisResult grammar) {
        if (ObjectUtils.isEmpty(grammar) || CollectionUtils.isEmpty(grammar.getItems())) {
            return habitCardScorer.score(new HabitScoreInput(List.of()));
        }
        return habitCardScorer.score(new HabitScoreInput(
                HabitScoreSupport.errorHitsFromGrammar(grammar, pointDictionary)));
    }

    private static int countErrors(GrammarAnalysisResult grammar) {
        if (ObjectUtils.isEmpty(grammar) || CollectionUtils.isEmpty(grammar.getItems())) {
            return 0;
        }
        return grammar.getItems().stream()
                .mapToInt(item -> CollectionUtils.isEmpty(item.getErrors()) ? 0 : item.getErrors().size())
                .sum();
    }

    public record EnrichedGrammar(
            List<AnalysisItemDto> items,
            HabitCardScorer.HabitScoreResult habitScoreResult,
            int englishPracticeCount,
            int totalErrors) {
    }
}
