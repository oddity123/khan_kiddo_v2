package com.khankiddo.learning.conversation;

import com.khankiddo.learning.ai.conversation.model.GrammarAnalysisResult;
import com.khankiddo.learning.ai.conversation.model.GrammarErrorDto;
import com.khankiddo.learning.ai.conversation.model.GrammarSentenceItemDto;
import com.khankiddo.learning.config.ConversationAnalysisProperties;
import com.khankiddo.learning.config.LlmModelProperties;
import com.khankiddo.learning.config.PerformanceScoringProperties;
import com.khankiddo.learning.dto.conversation.AnalysisItemDto;
import com.khankiddo.learning.dto.conversation.ConversationAnalysisRequest;
import com.khankiddo.learning.dto.conversation.ConversationAnalysisResultDto;
import com.khankiddo.learning.dto.conversation.EducationalSummaryDto;
import com.khankiddo.learning.errant.ErrantEditAnnotationService;
import com.khankiddo.learning.growth.NaturalExpressionCandidateFilter;
import com.khankiddo.learning.knowledge.HabitCardScorer;
import com.khankiddo.learning.knowledge.PointDictionary;
import com.khankiddo.learning.llm.EducationalSummaryClient;
import com.khankiddo.learning.llm.LlmModelCatalog;
import com.khankiddo.learning.llm.PhraseCardReviewClient;
import com.khankiddo.learning.llm.ResolvedLlmModel;
import com.khankiddo.learning.llm.StructuredOutputNegotiator;
import com.khankiddo.learning.llm.UserSentenceMergeClient;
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
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Stage2 拆句后，评分分母 {@code englishPracticeCount} 不低于清洗后仍有错误的句数。
 */
@ExtendWith(MockitoExtension.class)
class ConversationAnalysisPipelineTest {

    private static final String DICTIONARY_CLASSPATH = "knowledge/point-dictionary-v1.json";

    @Mock
    private ConversationSeparationCoordinator separationCoordinator;
    @Mock
    private ConversationGrammarAnalysisHelper grammarAnalysisHelper;
    @Mock
    private ConversationBatchGrammarAnalyzer batchAnalyzer;
    @Mock
    private EducationalSummaryClient summaryClient;
    @Mock
    private LlmModelCatalog modelCatalog;
    @Mock
    private PromptLoader promptLoader;
    @Mock
    private EducationalSummaryParser summaryParser;
    @Mock
    private StructuredOutputNegotiator structuredOutputNegotiator;
    @Mock
    private GrammarAnalysisUserPromptBuilder grammarUserPromptBuilder;
    @Mock
    private UserSentenceMergeClient userSentenceMergeClient;
    @Mock
    private PhraseCardReviewClient phraseCardReviewClient;
    @Mock
    private NaturalExpressionCandidateFilter naturalExpressionCandidateFilter;
    @Mock
    private HabitCardScorer habitCardScorer;
    @Mock
    private ErrantEditAnnotationService errantEditAnnotationService;

    private ConversationAnalysisPipeline pipeline;

    @BeforeEach
    void setUp() {
        ConversationAnalysisProperties properties = new ConversationAnalysisProperties();
        PerformanceScoringProperties performanceScoringProperties = new PerformanceScoringProperties();
        PointDictionary pointDictionary = PointDictionary.loadFromClasspath(DICTIONARY_CLASSPATH);
        pipeline = new ConversationAnalysisPipeline(
                separationCoordinator,
                grammarAnalysisHelper,
                batchAnalyzer,
                summaryClient,
                modelCatalog,
                promptLoader,
                properties,
                performanceScoringProperties,
                summaryParser,
                structuredOutputNegotiator,
                grammarUserPromptBuilder,
                new GrammarAnalysisSanitizer(properties, pointDictionary),
                new UtteranceRouter(),
                userSentenceMergeClient,
                phraseCardReviewClient,
                naturalExpressionCandidateFilter,
                pointDictionary,
                habitCardScorer,
                errantEditAnnotationService);

        LlmModelProperties.ModelConfig config = new LlmModelProperties.ModelConfig();
        config.setModelName("test-model");
        when(modelCatalog.resolveOrDefault(any())).thenReturn(ResolvedLlmModel.builder()
                .id("test-model")
                .displayName("Test")
                .provider("doubao")
                .config(config)
                .build());
        when(promptLoader.getSystemPromptConversationAnalysis()).thenReturn("grammar-system");
        when(structuredOutputNegotiator.composeSystemPrompt(anyString(), any(), any())).thenReturn("composed");
        when(grammarUserPromptBuilder.buildFromUserSentences(any())).thenReturn("grammar-user");
        when(habitCardScorer.score(any())).thenReturn(
                new HabitCardScorer.HabitScoreResult(null, List.of(), List.of()));
        when(promptLoader.getEducationalSummaryTemplate()).thenReturn("summary");
        when(promptLoader.fillTemplate(anyString(), anyString(), anyString())).thenReturn("filled");
        when(promptLoader.getSystemPromptEducationalSummary()).thenReturn("summary-system");
        when(summaryParser.formatActionCardsForDiagnosis(any())).thenReturn("cards");
        when(summaryParser.formatItemsForSummary(any())).thenReturn("items");
        when(summaryClient.diagnose(anyString(), anyString(), any())).thenThrow(new RuntimeException("summary down"));
        when(summaryParser.defaultReport(any(), anyInt(), anyInt(), anyInt()))
                .thenReturn(EducationalSummaryDto.builder().build());
        when(summaryParser.toJson(any())).thenReturn("{}");
    }

    @Test
    void rebindsAndMergesSplitStage2ItemsSharingSameSentenceIndex() {
        List<String> userSentences = List.of("This is a example with two error.");
        ConversationAnalysisResultDto result = run(userSentences, List.of(
                errorItem(1, "rewritten first half", "ARTICLE_A_AN", "a example → an example（冠词）"),
                errorItem(1, "rewritten second half", "PLURAL_COUNTABLE", "two error → two errors（复数）")));

        assertThat(result.getAnalysisResults())
                .containsEntry("totalSentences", 1)
                .containsEntry("englishPracticeCount", 1);
        @SuppressWarnings("unchecked")
        List<AnalysisItemDto> items = (List<AnalysisItemDto>) result.getAnalysisResults().get("items");
        assertThat(items).hasSize(1);
        assertThat(items.get(0).getOriginalSentence()).isEqualTo("This is a example with two error.");
        assertThat(items.get(0).getErrors()).hasSize(2);
        verify(summaryParser).defaultReport(any(), eq(1), eq(1), eq(0));
    }

    @Test
    void englishPracticeCountExcludesUltraShortRepliesWhileTotalSentencesKeepsAllUserSentences() {
        List<String> userSentences = List.of(
                "Yeah.",
                "oh-oh",
                "We?",
                "Negotiate",
                "This is a example one.",
                "This sentence is already long enough.");
        ConversationAnalysisResultDto result = run(userSentences, List.of(
                errorItem(5, "This is a example one.", "ARTICLE_A_AN", "a example → an example（冠词）")));

        assertThat(result.getAnalysisResults())
                .containsEntry("totalSentences", 6)
                .containsEntry("englishPracticeCount", 2);
        verify(summaryParser).defaultReport(any(), eq(6), eq(2), eq(0));
    }

    @Test
    void englishPracticeCountFloorsAtCleanedErrorItemsWhenShortSentencesHaveErrors() {
        List<String> userSentences = List.of(
                "a example",
                "two error",
                "Yeah.");
        ConversationAnalysisResultDto result = run(userSentences, List.of(
                errorItem(1, "a example", "ARTICLE_A_AN", "a example → an example（冠词）"),
                errorItem(2, "two error", "PLURAL_COUNTABLE", "two error → two errors（复数）")));

        assertThat(result.getAnalysisResults())
                .containsEntry("totalSentences", 3)
                .containsEntry("englishPracticeCount", 2);
        assertThat((List<?>) result.getAnalysisResults().get("items")).hasSize(2);
        verify(summaryParser).defaultReport(any(), eq(3), eq(2), eq(0));
    }

    private ConversationAnalysisResultDto run(
            List<String> userSentences,
            List<GrammarSentenceItemDto> items) {
        when(separationCoordinator.separate(anyString(), any())).thenReturn(
                new ConversationSeparationCoordinator.Outcome(List.of(), userSentences, 0));
        when(userSentenceMergeClient.merge(any(), any(), any())).thenReturn(userSentences);
        when(grammarAnalysisHelper.analyzeGrammar(anyString(), anyString(), any(), any())).thenReturn(
                GrammarAnalysisResult.builder().items(new ArrayList<>(items)).build());

        ConversationAnalysisRequest request = new ConversationAnalysisRequest();
        request.setConversationContent("hello there friend");
        request.setModelId("test-model");
        return pipeline.run(request, "analysis-191", progress -> {
        });
    }

    private static GrammarSentenceItemDto errorItem(
            Integer sentenceIndex,
            String sentence,
            String pointId,
            String point) {
        return GrammarSentenceItemDto.builder()
                .sentenceIndex(sentenceIndex)
                .originalSentence(sentence)
                .suggestion("fixed " + sentence)
                .errors(new ArrayList<>(List.of(GrammarErrorDto.builder()
                        .pointId(pointId)
                        .point(point)
                        .build())))
                .build();
    }
}
