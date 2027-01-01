package com.khankiddo.learning.conversation;

import com.khankiddo.learning.ai.conversation.model.GrammarAnalysisResult;
import com.khankiddo.learning.ai.conversation.model.GrammarErrorDto;
import com.khankiddo.learning.ai.conversation.model.GrammarSentenceItemDto;
import com.khankiddo.learning.config.LlmModelProperties;
import com.khankiddo.learning.config.PerformanceScoringProperties;
import com.khankiddo.learning.dto.conversation.ActionCardDto;
import com.khankiddo.learning.dto.conversation.ChineseExpressionDto;
import com.khankiddo.learning.dto.conversation.ConversationAnalysisResultDto;
import com.khankiddo.learning.dto.conversation.EducationalSummaryDto;
import com.khankiddo.learning.errant.ErrantEditAnnotationService;
import com.khankiddo.learning.knowledge.HabitCardScorer;
import com.khankiddo.learning.knowledge.PointDictionary;
import com.khankiddo.learning.llm.ResolvedLlmModel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ConversationAnalysisResultAssemblerTest {

    @Mock
    private ErrantEditAnnotationService errantEditAnnotationService;
    @Mock
    private HabitCardScorer habitCardScorer;

    private ConversationAnalysisResultAssembler assembler;

    @BeforeEach
    void setUp() {
        PointDictionary pointDictionary = PointDictionary.loadFromClasspath("knowledge/point-dictionary-v1.json");
        assembler = new ConversationAnalysisResultAssembler(
                pointDictionary,
                errantEditAnnotationService,
                habitCardScorer,
                new PerformanceScoringProperties());
    }

    @Test
    void enrichAndAssembleBuildsCompleteResultAndIncludesDegradedReasonWhenDegraded() {
        GrammarAnalysisResult grammar = GrammarAnalysisResult.builder()
                .items(List.of(GrammarSentenceItemDto.builder()
                        .originalSentence("This is a example.")
                        .suggestion("This is an example.")
                        .errors(List.of(GrammarErrorDto.builder()
                                .pointId("ARTICLE_A_AN")
                                .point("a example → an example（冠词）")
                                .build()))
                        .build()))
                .build();
        ActionCardDto card = ActionCardDto.builder().habitKey("ARTICLE_A_AN").build();
        when(habitCardScorer.score(any())).thenReturn(
                new HabitCardScorer.HabitScoreResult(card, List.of(card), List.of()));

        ConversationAnalysisResultAssembler.EnrichedGrammar enriched =
                assembler.enrich(grammar, List.of("Yeah.", "This is a example."));

        assertThat(enriched.items()).hasSize(1);
        assertThat(enriched.items().get(0).getSentenceId()).isEqualTo(1L);
        assertThat(enriched.items().get(0).getErrors().get(0).getPointId()).isEqualTo("ARTICLE_A_AN");
        assertThat(enriched.totalErrors()).isEqualTo(1);
        assertThat(enriched.englishPracticeCount()).isEqualTo(1);
        verify(errantEditAnnotationService).enrich(enriched.items());

        LlmModelProperties.ModelConfig config = new LlmModelProperties.ModelConfig();
        config.setModelName("doubao-seed");
        ResolvedLlmModel model = ResolvedLlmModel.builder()
                .id("doubao-1")
                .provider("doubao")
                .config(config)
                .build();
        EducationalSummaryDto report = EducationalSummaryDto.builder().build();
        EducationalSummaryStage.Outcome summaryOutcome =
                new EducationalSummaryStage.Outcome(report, "{\"ok\":true}", true, "timeout");

        ConversationAnalysisResultDto dto = assembler.assemble(
                "analysis-1",
                System.currentTimeMillis() - 10,
                model,
                3,
                enriched,
                List.of(ChineseExpressionDto.builder().front("楼梯").back("stairs").build()),
                summaryOutcome);

        assertThat(dto.getAnalysisId()).isEqualTo("analysis-1");
        assertThat(dto.getStatus()).isEqualTo("success");
        assertThat(dto.getEducationalSummaryJson()).isEqualTo("{\"ok\":true}");
        assertThat(dto.getLlmModelId()).isEqualTo("doubao-1");
        assertThat(dto.getLlmModelName()).isEqualTo("doubao-seed");
        assertThat(dto.getLlmProvider()).isEqualTo("doubao");
        assertThat(dto.getAnalysisResults())
                .containsEntry("totalSentences", 3)
                .containsEntry("englishPracticeCount", 1)
                .containsEntry("totalErrors", 1)
                .containsEntry("chineseExpressionCount", 1)
                .containsEntry("summaryDegraded", true)
                .containsEntry("summaryDegradedReason", "timeout")
                .containsEntry("educationalSummary", report);
    }
}
