package com.khankiddo.learning.conversation;

import com.khankiddo.learning.ai.conversation.model.GrammarAnalysisResult;
import com.khankiddo.learning.ai.conversation.model.GrammarErrorDto;
import com.khankiddo.learning.ai.conversation.model.GrammarSentenceItemDto;
import com.khankiddo.learning.config.ConversationAnalysisProperties;
import com.khankiddo.learning.config.LlmModelProperties;
import com.khankiddo.learning.dto.conversation.ConversationAnalysisRequest;
import com.khankiddo.learning.dto.conversation.ConversationAnalysisResultDto;
import com.khankiddo.learning.dto.conversation.EducationalSummaryDto;
import com.khankiddo.learning.errant.ErrantEditAnnotationService;
import com.khankiddo.learning.growth.NaturalExpressionCandidateFilter;
import com.khankiddo.learning.knowledge.HabitCardScorer;
import com.khankiddo.learning.knowledge.PointDictionary;
import com.khankiddo.learning.llm.EducationalSummaryClient;
import com.khankiddo.learning.llm.GrammarSystemPromptComposer;
import com.khankiddo.learning.llm.LlmModelCatalog;
import com.khankiddo.learning.llm.PhraseCardReviewClient;
import com.khankiddo.learning.llm.ResolvedLlmModel;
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
    private GrammarSystemPromptComposer grammarSystemPromptComposer;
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
        PointDictionary pointDictionary = PointDictionary.loadFromClasspath(DICTIONARY_CLASSPATH);
        pipeline = new ConversationAnalysisPipeline(
                separationCoordinator,
                grammarAnalysisHelper,
                batchAnalyzer,
                summaryClient,
                modelCatalog,
                promptLoader,
                properties,
                summaryParser,
                grammarSystemPromptComposer,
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
        when(grammarSystemPromptComposer.compose(anyString(), any())).thenReturn("composed");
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
    void shell191_englishPracticeCountFloorsAtCleanedErrorItemsWhenStage2Splits() {
        List<String> userSentences = List.of("This is a example bundle of three splits.");
        ConversationAnalysisResultDto result = run(userSentences, List.of(
                errorItem("This is a example one."),
                errorItem("This is a example two."),
                errorItem("This is a example three.")));

        assertThat(result.getAnalysisResults())
                .containsEntry("totalSentences", 1)
                .containsEntry("englishPracticeCount", 3);
        assertThat((List<?>) result.getAnalysisResults().get("items")).hasSize(3);
        verify(summaryParser).defaultReport(any(), eq(1), eq(3), eq(0));
    }

    @Test
    void englishPracticeCountStaysOnUserSentencesWhenCleanedItemsAreFewer() {
        List<String> userSentences = List.of(
                "This is a example one.",
                "This sentence is already long enough.");
        ConversationAnalysisResultDto result = run(userSentences, List.of(
                errorItem("This is a example one.")));

        assertThat(result.getAnalysisResults())
                .containsEntry("totalSentences", 2)
                .containsEntry("englishPracticeCount", 2);
        verify(summaryParser).defaultReport(any(), eq(2), eq(2), eq(0));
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

    private static GrammarSentenceItemDto errorItem(String sentence) {
        return GrammarSentenceItemDto.builder()
                .originalSentence(sentence)
                .suggestion("fixed " + sentence)
                .errors(new ArrayList<>(List.of(GrammarErrorDto.builder()
                        .pointId("ARTICLE_A_AN")
                        .point("a example → an example（元音音素开头用 an）")
                        .build())))
                .build();
    }
}
