package com.khankiddo.learning.conversation;

import com.khankiddo.learning.ai.conversation.model.GrammarAnalysisResult;
import com.khankiddo.learning.ai.conversation.model.GrammarErrorDto;
import com.khankiddo.learning.ai.conversation.model.GrammarSentenceItemDto;
import com.khankiddo.learning.config.ConversationAnalysisProperties;
import com.khankiddo.learning.dto.conversation.ConversationAnalysisProgress;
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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ConversationGrammarStageTest {

    @Mock
    private PromptLoader promptLoader;
    @Mock
    private GrammarAnalysisUserPromptBuilder userPromptBuilder;
    @Mock
    private ConversationGrammarAnalysisHelper grammarAnalysisHelper;
    @Mock
    private ConversationBatchGrammarAnalyzer batchAnalyzer;
    @Mock
    private GrammarAnalysisSanitizer sanitizer;

    private ConversationAnalysisProperties properties;
    private ConversationGrammarStage stage;
    private ResolvedLlmModel model;

    @BeforeEach
    void setUp() {
        properties = new ConversationAnalysisProperties();
        properties.setBatchThreshold(2);
        stage = new ConversationGrammarStage(
                promptLoader,
                userPromptBuilder,
                grammarAnalysisHelper,
                batchAnalyzer,
                sanitizer,
                properties);
        model = ResolvedLlmModel.builder().id("m1").provider("doubao").build();
    }

    @Test
    void emptySentencesSkipsLlmAndReportsParsingSkip() {
        List<ConversationAnalysisProgress> events = new ArrayList<>();

        GrammarAnalysisResult result = stage.analyze(List.of(), model, "a1", events::add);

        assertThat(result.getItems()).isEmpty();
        assertThat(events).extracting(ConversationAnalysisProgress::getMessage)
                .containsExactly("无纯英文句，跳过语法分析");
        verify(grammarAnalysisHelper, never()).analyzeGrammar(any(), any(), any(), any());
        verify(batchAnalyzer, never()).analyzeInBatches(any(), any(), any(), any(), any());
    }

    @Test
    void belowThresholdRunsSingleModeRebindsAndSanitizes() {
        List<String> sentences = List.of("This is a example.");
        when(promptLoader.getSystemPromptConversationAnalysis()).thenReturn("sys");
        when(userPromptBuilder.buildFromUserSentences(sentences)).thenReturn("usr");
        GrammarAnalysisResult raw = GrammarAnalysisResult.builder()
                .items(new ArrayList<>(List.of(GrammarSentenceItemDto.builder()
                        .sentenceIndex(1)
                        .originalSentence("rewritten")
                        .suggestion("This is an example.")
                        .errors(new ArrayList<>(List.of(GrammarErrorDto.builder()
                                .pointId("ARTICLE_A_AN")
                                .point("a example → an example")
                                .build())))
                        .build())))
                .build();
        when(grammarAnalysisHelper.analyzeGrammar(eq("sys"), eq("usr"), eq(model), any())).thenReturn(raw);
        when(sanitizer.sanitize(any())).thenAnswer(inv -> inv.getArgument(0));

        List<ConversationAnalysisProgress> events = new ArrayList<>();
        GrammarAnalysisResult result = stage.analyze(sentences, model, "a1", events::add);

        assertThat(result.getItems()).hasSize(1);
        assertThat(result.getItems().get(0).getOriginalSentence()).isEqualTo("This is a example.");
        assertThat(events).extracting(ConversationAnalysisProgress::getMessage)
                .contains("AI 分析成功，正在解析结果...");
        verify(batchAnalyzer, never()).analyzeInBatches(any(), any(), any(), any(), any());
        verify(sanitizer).sanitize(any());
    }

    @Test
    void aboveThresholdDelegatesToBatchAnalyzerAndSanitizes() {
        List<String> sentences = List.of("One.", "Two.", "Three.");
        when(promptLoader.getSystemPromptConversationAnalysis()).thenReturn("sys");
        GrammarAnalysisResult batched = GrammarAnalysisResult.builder().build();
        when(batchAnalyzer.analyzeInBatches(eq(sentences), eq("sys"), eq(model), eq("a1"), any()))
                .thenReturn(batched);
        when(sanitizer.sanitize(batched)).thenReturn(batched);

        GrammarAnalysisResult result = stage.analyze(sentences, model, "a1", null);

        assertThat(result).isSameAs(batched);
        verify(batchAnalyzer).analyzeInBatches(eq(sentences), eq("sys"), eq(model), eq("a1"), any());
        verify(grammarAnalysisHelper, never()).analyzeGrammar(any(), any(), any(), any());
        verify(sanitizer).sanitize(batched);
    }
}
