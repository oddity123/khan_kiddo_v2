package com.khankiddo.learning.conversation;

import com.khankiddo.learning.dto.conversation.AnalysisErrorDto;
import com.khankiddo.learning.dto.conversation.AnalysisItemDto;
import com.khankiddo.learning.dto.conversation.ConversationAnalysisProgress;
import com.khankiddo.learning.knowledge.PointDictionary;
import com.khankiddo.learning.llm.ResolvedLlmModel;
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
class PhraseCardReviewStageTest {

    @Mock
    private PhraseCardReviewClient phraseCardReviewClient;

    private PhraseCardReviewStage stage;
    private ResolvedLlmModel model;

    @BeforeEach
    void setUp() {
        PointDictionary dictionary = PointDictionary.loadFromClasspath("knowledge/point-dictionary-v1.json");
        stage = new PhraseCardReviewStage(phraseCardReviewClient, new NaturalExpressionCriteria(dictionary));
        model = ResolvedLlmModel.builder().id("m1").provider("doubao").build();
    }

    @Test
    void reviewSkipsClientAndProgressWhenNoChineseAndNoNaturalCandidates() {
        UtteranceRouter.RoutedUtterances routed = new UtteranceRouter.RoutedUtterances(
                List.of("I have two apple."), List.of());
        List<AnalysisItemDto> items = List.of(AnalysisItemDto.builder()
                .sentenceId(1L)
                .originalSentence("I have two apple.")
                .suggestion("I have two apples.")
                .errors(List.of(AnalysisErrorDto.builder()
                        .pointId("PLURAL_COUNTABLE")
                        .point("apple → apples")
                        .build()))
                .build());
        List<ConversationAnalysisProgress> events = new ArrayList<>();

        PhraseReviewOutcome outcome = stage.review(routed, items, model, events::add);

        assertThat(outcome.chineseExpressions()).isEmpty();
        assertThat(outcome.expressionPhrases()).isEmpty();
        assertThat(events).isEmpty();
        verify(phraseCardReviewClient, never()).review(any(), any(), any());
    }

    @Test
    void reviewEmitsProgressAndDelegatesFilteredCandidates() {
        UtteranceRouter.RoutedChineseSentence zh = new UtteranceRouter.RoutedChineseSentence(0, "楼梯怎么说");
        UtteranceRouter.RoutedUtterances routed = new UtteranceRouter.RoutedUtterances(
                List.of("I do a role-play."), List.of(zh));
        List<AnalysisItemDto> items = List.of(AnalysisItemDto.builder()
                .sentenceId(1L)
                .originalSentence("I do a role-play.")
                .suggestion("I do role-plays.")
                .errors(List.of(AnalysisErrorDto.builder()
                        .pointId("COLLOCATION")
                        .point("do a role-play → do role-plays（固定搭配）")
                        .build()))
                .build());
        PhraseReviewOutcome expected = PhraseReviewOutcome.empty();
        when(phraseCardReviewClient.review(eq(List.of(zh)), any(), eq(model))).thenReturn(expected);
        List<ConversationAnalysisProgress> events = new ArrayList<>();

        PhraseReviewOutcome actual = stage.review(routed, items, model, events::add);

        assertThat(actual).isSameAs(expected);
        assertThat(events).extracting(ConversationAnalysisProgress::getMessage)
                .containsExactly("正在生成短语闪卡（中文词汇 + 地道表达）...");
        verify(phraseCardReviewClient).review(
                eq(List.of(zh)),
                eq(List.of(new ExpressionReviewCandidate(
                        1L,
                        "I do a role-play.",
                        "I do role-plays.",
                        "do a role-play → do role-plays（固定搭配）",
                        "COLLOCATION"))),
                eq(model));
    }
}
