package com.khankiddo.learning.conversation;

import com.khankiddo.learning.ai.conversation.model.GrammarAnalysisResult;
import com.khankiddo.learning.ai.conversation.model.GrammarErrorDto;
import com.khankiddo.learning.ai.conversation.model.GrammarSentenceItemDto;
import com.khankiddo.learning.config.ConversationAnalysisProperties;
import com.khankiddo.learning.knowledge.PointDictionary;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GrammarSentenceRebinderTest {

    private static final String DICTIONARY_CLASSPATH = "knowledge/point-dictionary-v1.json";

    @Test
    void overwritesRewrittenOriginalSentenceWithRealInputAndLetsSanitizerDropFabricatedSpan() {
        List<String> realInputs = List.of(
                "I want to learn more econo- uh- knowledge today.",
                "She go to work yesterday.");
        GrammarAnalysisResult raw = GrammarAnalysisResult.builder()
                .items(List.of(
                        GrammarSentenceItemDto.builder()
                                .sentenceIndex(1)
                                .originalSentence("I want to learn more economic knowledge today.")
                                .suggestion("I want to learn more economics knowledge today.")
                                .errors(List.of(GrammarErrorDto.builder()
                                        .pointId("COLLOCATION")
                                        .point("economic knowledge → economics knowledge（洗稿伪造错词）")
                                        .build()))
                                .build(),
                        GrammarSentenceItemDto.builder()
                                .sentenceIndex(2)
                                .originalSentence("She go to work yesterday.")
                                .suggestion("She went to work yesterday.")
                                .errors(List.of(GrammarErrorDto.builder()
                                        .pointId("PAST_SIMPLE_DONE")
                                        .point("go → went（过去时）")
                                        .build()))
                                .build()))
                .build();

        GrammarAnalysisResult rebound = GrammarSentenceRebinder.rebind(raw, realInputs);

        assertThat(rebound.getItems()).hasSize(2);
        assertThat(rebound.getItems().get(0).getOriginalSentence())
                .isEqualTo("I want to learn more econo- uh- knowledge today.");
        assertThat(rebound.getItems().get(1).getOriginalSentence())
                .isEqualTo("She go to work yesterday.");

        GrammarAnalysisSanitizer sanitizer = new GrammarAnalysisSanitizer(
                new ConversationAnalysisProperties(),
                PointDictionary.loadFromClasspath(DICTIONARY_CLASSPATH));
        GrammarAnalysisResult cleaned = sanitizer.sanitize(rebound);

        assertThat(cleaned.getItems()).hasSize(1);
        assertThat(cleaned.getItems().get(0).getOriginalSentence()).isEqualTo("She go to work yesterday.");
    }

    @Test
    void mergesSplitItemsSharingSameSentenceIndexAndPreservesInputOrder() {
        List<String> realInputs = List.of(
                "First real sentence with a apple and two error.",
                "Second real sentence with a orange.");
        GrammarAnalysisResult raw = GrammarAnalysisResult.builder()
                .items(List.of(
                        GrammarSentenceItemDto.builder()
                                .sentenceIndex(2)
                                .originalSentence("rewritten second")
                                .suggestion("Second real sentence with an orange.")
                                .errors(new ArrayList<>(List.of(error("ARTICLE_A_AN", "a orange → an orange（冠词）"))))
                                .build(),
                        GrammarSentenceItemDto.builder()
                                .sentenceIndex(1)
                                .originalSentence("First real sentence with a apple")
                                .suggestion("First real sentence with an apple.")
                                .errors(new ArrayList<>(List.of(error("ARTICLE_A_AN", "a apple → an apple（冠词）"))))
                                .build(),
                        GrammarSentenceItemDto.builder()
                                .sentenceIndex(1)
                                .originalSentence("and two error.")
                                .suggestion("and two errors.")
                                .errors(new ArrayList<>(List.of(error("PLURAL_COUNTABLE", "two error → two errors（复数）"))))
                                .build()))
                .build();

        GrammarAnalysisResult rebound = GrammarSentenceRebinder.rebind(raw, realInputs);

        assertThat(rebound.getItems()).hasSize(2);
        assertThat(rebound.getItems().get(0).getSentenceIndex()).isEqualTo(1);
        assertThat(rebound.getItems().get(0).getOriginalSentence())
                .isEqualTo("First real sentence with a apple and two error.");
        assertThat(rebound.getItems().get(0).getErrors())
                .extracting(GrammarErrorDto::getPointId)
                .containsExactly("ARTICLE_A_AN", "PLURAL_COUNTABLE");
        assertThat(rebound.getItems().get(0).getSuggestion())
                .isEqualTo("First real sentence with an apple. and two errors.");
        assertThat(rebound.getItems().get(1).getSentenceIndex()).isEqualTo(2);
        assertThat(rebound.getItems().get(1).getOriginalSentence())
                .isEqualTo("Second real sentence with a orange.");
    }

    @Test
    void dropsOutOfRangeAndUnmatchedOrAmbiguousMissingIndexItems() {
        List<String> realInputs = List.of(
                "I go home yesterday.",
                "I go home yesterday.",
                "She have a apple.");
        GrammarAnalysisResult raw = GrammarAnalysisResult.builder()
                .items(List.of(
                        GrammarSentenceItemDto.builder()
                                .sentenceIndex(0)
                                .originalSentence("She have a apple.")
                                .suggestion("She has an apple.")
                                .errors(List.of(error("SVA_THIRD_PERSON", "have → has（三单）")))
                                .build(),
                        GrammarSentenceItemDto.builder()
                                .sentenceIndex(4)
                                .originalSentence("She have a apple.")
                                .suggestion("She has an apple.")
                                .errors(List.of(error("SVA_THIRD_PERSON", "have → has（三单）")))
                                .build(),
                        GrammarSentenceItemDto.builder()
                                .sentenceIndex(null)
                                .originalSentence("Totally fabricated sentence.")
                                .suggestion("Fixed.")
                                .errors(List.of(error("STRUCTURE_OTHER", "fabricated → real（编造）")))
                                .build(),
                        GrammarSentenceItemDto.builder()
                                .sentenceIndex(null)
                                .originalSentence("I go home yesterday.")
                                .suggestion("I went home yesterday.")
                                .errors(List.of(error("PAST_SIMPLE_DONE", "go → went（重复原句有歧义）")))
                                .build(),
                        GrammarSentenceItemDto.builder()
                                .sentenceIndex(null)
                                .originalSentence("she have a apple")
                                .suggestion("She has an apple.")
                                .errors(List.of(error("SVA_THIRD_PERSON", "have → has（唯一归一化命中第 3 句）")))
                                .build()))
                .build();

        GrammarAnalysisResult rebound = GrammarSentenceRebinder.rebind(raw, realInputs);

        assertThat(rebound.getItems()).hasSize(1);
        assertThat(rebound.getItems().get(0).getSentenceIndex()).isEqualTo(3);
        assertThat(rebound.getItems().get(0).getOriginalSentence()).isEqualTo("She have a apple.");
    }

    private static GrammarErrorDto error(String pointId, String point) {
        return GrammarErrorDto.builder().pointId(pointId).point(point).build();
    }
}
