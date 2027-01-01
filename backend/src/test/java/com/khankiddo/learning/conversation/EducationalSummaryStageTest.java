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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EducationalSummaryStageTest {

    @Mock
    private EducationalSummaryClient summaryClient;
    @Mock
    private PromptLoader promptLoader;
    @Mock
    private EducationalSummaryParser summaryParser;

    private EducationalSummaryStage stage;
    private ResolvedLlmModel model;

    @BeforeEach
    void setUp() {
        stage = new EducationalSummaryStage(summaryClient, promptLoader, summaryParser);
        model = ResolvedLlmModel.builder().id("m1").provider("doubao").build();
    }

    @Test
    void summarizeSuccessAttachesPhrasesAndReturnsNonDegradedOutcome() {
        GrammarAnalysisResult grammar = GrammarAnalysisResult.builder().build();
        List<ActionCardDto> cards = List.of(ActionCardDto.builder().habitKey("c1").build());
        List<ChineseExpressionDto> zh = List.of(ChineseExpressionDto.builder().front("楼梯").back("stairs").build());
        List<ExpressionPhraseDto> expr = List.of(ExpressionPhraseDto.builder().front("a").back("b").build());
        ActionCardDiagnosisResultDto diagnosis = new ActionCardDiagnosisResultDto();
        EducationalSummaryDto report = EducationalSummaryDto.builder().build();

        when(promptLoader.getEducationalSummaryTemplate()).thenReturn("{topCardsSummary}|{itemsSummary}");
        when(promptLoader.getSystemPromptEducationalSummary()).thenReturn("sys");
        when(summaryParser.formatActionCardsForDiagnosis(cards)).thenReturn("cards");
        when(summaryParser.formatItemsForSummary(grammar)).thenReturn("items");
        when(promptLoader.fillTemplate(anyString(), anyString(), anyString())).thenReturn("filled");
        when(summaryClient.diagnose("sys", "filled", model)).thenReturn(diagnosis);
        when(summaryParser.parseActionCardDiagnosisSummary(diagnosis, grammar, 5, 4, 1, cards))
                .thenReturn(report);
        when(summaryParser.toJson(report)).thenReturn("{\"summary\":1}");

        List<ConversationAnalysisProgress> events = new ArrayList<>();
        EducationalSummaryStage.Outcome outcome = stage.summarize(
                grammar, 5, 4, 1, zh, expr, cards, model, events::add);

        assertThat(outcome.degraded()).isFalse();
        assertThat(outcome.degradedReason()).isNull();
        assertThat(outcome.summaryJson()).isEqualTo("{\"summary\":1}");
        assertThat(outcome.report().getChineseExpressions()).isEqualTo(zh);
        assertThat(outcome.report().getExpressionPhrases()).isEqualTo(expr);
        assertThat(events).extracting(ConversationAnalysisProgress::getMessage)
                .containsExactly("正在生成 Top 习惯诊断...");
    }

    @Test
    void summarizeDegradesToDefaultReportOnRuntimeException() {
        GrammarAnalysisResult grammar = GrammarAnalysisResult.builder().build();
        List<ChineseExpressionDto> zh = List.of(ChineseExpressionDto.builder().front("楼梯").back("stairs").build());
        List<ExpressionPhraseDto> expr = List.of();
        EducationalSummaryDto fallback = EducationalSummaryDto.builder().build();

        when(promptLoader.getEducationalSummaryTemplate()).thenReturn("tpl");
        when(promptLoader.fillTemplate(anyString(), anyString(), anyString())).thenReturn("filled");
        when(promptLoader.getSystemPromptEducationalSummary()).thenReturn("sys");
        when(summaryParser.formatActionCardsForDiagnosis(any())).thenReturn("cards");
        when(summaryParser.formatItemsForSummary(grammar)).thenReturn("items");
        when(summaryClient.diagnose(eq("sys"), eq("filled"), eq(model)))
                .thenThrow(new IllegalStateException());
        when(summaryParser.defaultReport(grammar, 2, 2, 1)).thenReturn(fallback);
        when(summaryParser.toJson(fallback)).thenReturn("{\"fallback\":true}");

        List<ConversationAnalysisProgress> events = new ArrayList<>();
        EducationalSummaryStage.Outcome outcome = stage.summarize(
                grammar, 2, 2, 1, zh, expr, List.of(), model, events::add);

        assertThat(outcome.degraded()).isTrue();
        assertThat(outcome.degradedReason()).isEqualTo("IllegalStateException");
        assertThat(outcome.summaryJson()).isEqualTo("{\"fallback\":true}");
        assertThat(outcome.report().getChineseExpressions()).isEqualTo(zh);
        assertThat(events).extracting(ConversationAnalysisProgress::getMessage)
                .containsExactly("正在生成 Top 习惯诊断...", "Top 习惯诊断生成失败，已使用默认总结");
    }
}
