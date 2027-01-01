package com.khankiddo.learning.conversation;

import com.khankiddo.learning.ai.conversation.model.GrammarAnalysisResult;
import com.khankiddo.learning.dto.conversation.ActionCardDiagnosisResultDto;
import com.khankiddo.learning.dto.conversation.ActionCardDto;
import com.khankiddo.learning.dto.conversation.ChineseExpressionDto;
import com.khankiddo.learning.dto.conversation.ConversationAnalysisProgress;
import com.khankiddo.learning.dto.conversation.EducationalSummaryDto;
import com.khankiddo.learning.dto.conversation.ExpressionPhraseDto;
import com.khankiddo.learning.llm.ResolvedLlmModel;
import com.khankiddo.learning.prompt.PromptLoader;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.function.Consumer;

/**
 * Stage 3 教育总结门面：组装诊断提示词、调用 {@link EducationalSummaryClient}、解析结果并在异常时降级为默认报告。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EducationalSummaryStage {

    private final EducationalSummaryClient summaryClient;
    private final PromptLoader promptLoader;
    private final EducationalSummaryParser summaryParser;

    public Outcome summarize(
            GrammarAnalysisResult grammar,
            int userCount,
            int englishPracticeCount,
            int chineseExpressionCount,
            List<ChineseExpressionDto> chineseExpressions,
            List<ExpressionPhraseDto> expressionPhrases,
            List<ActionCardDto> actionCards,
            ResolvedLlmModel model,
            Consumer<ConversationAnalysisProgress> onProgress) {
        Consumer<ConversationAnalysisProgress> progress =
                onProgress == null ? p -> {} : onProgress;
        progress.accept(ConversationAnalysisProgress.of(
                ConversationAnalysisProgress.STATUS_SUMMARIZING, "正在生成 Top 习惯诊断..."));
        try {
            String summaryTemplate = promptLoader.getEducationalSummaryTemplate();
            String summaryPrompt = promptLoader.fillTemplate(summaryTemplate, "topCardsSummary",
                    summaryParser.formatActionCardsForDiagnosis(actionCards));
            summaryPrompt = promptLoader.fillTemplate(summaryPrompt, "itemsSummary",
                    summaryParser.formatItemsForSummary(grammar));
            ActionCardDiagnosisResultDto diagnosisResult = summaryClient.diagnose(
                    promptLoader.getSystemPromptEducationalSummary(), summaryPrompt, model);
            EducationalSummaryDto report = summaryParser.parseActionCardDiagnosisSummary(
                    diagnosisResult, grammar, userCount, englishPracticeCount, chineseExpressionCount, actionCards);
            report.setChineseExpressions(chineseExpressions);
            report.setExpressionPhrases(expressionPhrases);
            return new Outcome(report, summaryParser.toJson(report), false, null);
        } catch (RuntimeException ex) {
            log.warn("Top 习惯诊断生成失败，使用默认总结: {}", ex.getMessage(), ex);
            String reason = StringUtils.hasText(ex.getMessage())
                    ? ex.getMessage()
                    : ex.getClass().getSimpleName();
            progress.accept(ConversationAnalysisProgress.builder()
                    .status(ConversationAnalysisProgress.STATUS_SUMMARIZING)
                    .message("Top 习惯诊断生成失败，已使用默认总结")
                    .build());
            EducationalSummaryDto report = summaryParser.defaultReport(
                    grammar, userCount, englishPracticeCount, chineseExpressionCount);
            report.setChineseExpressions(chineseExpressions);
            report.setExpressionPhrases(expressionPhrases);
            return new Outcome(report, summaryParser.toJson(report), true, reason);
        }
    }

    public record Outcome(
            EducationalSummaryDto report,
            String summaryJson,
            boolean degraded,
            String degradedReason) {
    }
}
