package com.khankiddo.learning.conversation;

import com.khankiddo.learning.ai.conversation.model.GrammarAnalysisResult;
import com.khankiddo.learning.ai.conversation.model.GrammarErrorDto;
import com.khankiddo.learning.ai.conversation.model.GrammarSentenceItemDto;
import com.khankiddo.learning.config.ConversationAnalysisProperties;
import com.khankiddo.learning.knowledge.PointDictionary;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GrammarAnalysisSanitizerTest {

    private static final String DICTIONARY_CLASSPATH = "knowledge/point-dictionary-v1.json";

    private ConversationAnalysisProperties properties;
    private GrammarAnalysisSanitizer sanitizer;

    @BeforeEach
    void setUp() {
        properties = new ConversationAnalysisProperties();
        sanitizer = new GrammarAnalysisSanitizer(properties, PointDictionary.loadFromClasspath(DICTIONARY_CLASSPATH));
    }

    private static GrammarErrorDto error(String pointId, String point) {
        return GrammarErrorDto.builder().pointId(pointId).point(point).build();
    }

    private static GrammarSentenceItemDto item(String original, String suggestion, GrammarErrorDto... errors) {
        List<GrammarErrorDto> list = new ArrayList<>(List.of(errors));
        return GrammarSentenceItemDto.builder()
                .originalSentence(original)
                .suggestion(suggestion)
                .errors(list)
                .build();
    }

    private static GrammarAnalysisResult result(GrammarSentenceItemDto... items) {
        return GrammarAnalysisResult.builder().items(new ArrayList<>(List.of(items))).build();
    }

    @Test
    void keepsError_whenWrongFragmentAppearsInOriginal() {
        GrammarAnalysisResult grammar = result(item(
                "And today I want to recap some phrase and vocabulary I learned.",
                "And today I want to recap some phrases and vocabulary I learned.",
                error("PLURAL_COUNTABLE", "phrase → phrases（some 后接可数名词复数）")));

        GrammarAnalysisResult cleaned = sanitizer.sanitize(grammar);

        assertThat(cleaned.getItems()).hasSize(1);
        assertThat(cleaned.getItems().get(0).getErrors()).hasSize(1);
    }

    @Test
    void dropsError_whenWrongFragmentNotInOriginal() {
        GrammarAnalysisResult grammar = result(item(
                "I like this book very much.",
                "I really like this book.",
                error("LEXICAL_GAP", "totally different phrase → something else（凭空捏造）")));

        GrammarAnalysisResult cleaned = sanitizer.sanitize(grammar);

        assertThat(cleaned.getItems()).isEmpty();
    }

    @Test
    void dropsSelfCorrection_butKeepsRealError() {
        GrammarAnalysisResult grammar = result(item(
                "It have It has a example.",
                "Here's an example.",
                error("SVA_THIRD_PERSON", "It have → It has（主谓一致）"),
                error("ARTICLE_A_AN", "a example → an example（元音音素开头用 an）")));

        GrammarAnalysisResult cleaned = sanitizer.sanitize(grammar);

        assertThat(cleaned.getItems()).hasSize(1);
        List<GrammarErrorDto> errors = cleaned.getItems().get(0).getErrors();
        assertThat(errors).hasSize(1);
        assertThat(errors.get(0).getPointId()).isEqualTo("ARTICLE_A_AN");
    }

    @Test
    void keepsLexicalGap_whenFragmentInOriginal() {
        GrammarAnalysisResult grammar = result(item(
                "I sit down on a 楼梯.",
                "I sat down on the stairs.",
                error("LEXICAL_GAP", "楼梯 → stairs（用中文表达，需替换为英文）")));

        GrammarAnalysisResult cleaned = sanitizer.sanitize(grammar);

        assertThat(cleaned.getItems()).hasSize(1);
        assertThat(cleaned.getItems().get(0).getErrors()).hasSize(1);
        assertThat(cleaned.getItems().get(0).getErrors().get(0).getPointId())
                .isEqualTo("LEXICAL_GAP");
    }

    @Test
    void dropsPseudoError_whenPointHasNoArrow() {
        GrammarAnalysisResult grammar = result(item(
                "Some raw sentence.",
                "Some suggestion.",
                error("STRUCTURE_OTHER", "无法解析的说明文本")));

        GrammarAnalysisResult cleaned = sanitizer.sanitize(grammar);

        assertThat(cleaned.getItems()).isEmpty();
    }

    @Test
    void keepsNoArrow_whenPseudoErrorDropDisabled() {
        properties.setSanitizerDropPseudoErrors(false);
        GrammarAnalysisResult grammar = result(item(
                "Some raw sentence.",
                "Some suggestion.",
                error("STRUCTURE_OTHER", "无法解析的说明文本")));

        GrammarAnalysisResult cleaned = sanitizer.sanitize(grammar);

        assertThat(cleaned.getItems()).hasSize(1);
        assertThat(cleaned.getItems().get(0).getErrors()).hasSize(1);
    }

    @Test
    void dropsPseudoError_whenWrongEqualsCorrect() {
        GrammarAnalysisResult grammar = result(item(
                "I already said it correctly.",
                "I already said it correctly.",
                error("STRUCTURE_OTHER", "said it → said it（无需改动）")));

        GrammarAnalysisResult cleaned = sanitizer.sanitize(grammar);

        assertThat(cleaned.getItems()).isEmpty();
    }

    @Test
    void dropsPseudoError_whenPointSaysNoChangeNeeded() {
        GrammarAnalysisResult grammar = result(item(
                "This sentence is fine already.",
                "This sentence is fine already.",
                error("STRUCTURE_OTHER", "fine → fine（用法正确，already correct）")));

        GrammarAnalysisResult cleaned = sanitizer.sanitize(grammar);

        assertThat(cleaned.getItems()).isEmpty();
    }

    @Test
    void dropsFluencyStutter_wordRepeat() {
        GrammarAnalysisResult grammar = result(item(
                "I love the local local local food.",
                "I love the local food.",
                error("FLUENCY_REDUNDANCY", "local local local → local（口头重复）")));

        GrammarAnalysisResult cleaned = sanitizer.sanitize(grammar);

        assertThat(cleaned.getItems()).isEmpty();
    }

    @Test
    void dropsFluencyStutter_phraseRepeat() {
        GrammarAnalysisResult grammar = result(item(
                "I just I just want to go.",
                "I just want to go.",
                error("FLUENCY_REDUNDANCY", "I just I just → I just（口头重复）")));

        GrammarAnalysisResult cleaned = sanitizer.sanitize(grammar);

        assertThat(cleaned.getItems()).isEmpty();
    }

    @Test
    void dropsFluencyStutter_abaRestart() {
        GrammarAnalysisResult grammar = result(item(
                "It usually is usually busy.",
                "It is usually busy.",
                error("FLUENCY_REDUNDANCY", "usually is usually → usually is（口头卡顿）")));

        GrammarAnalysisResult cleaned = sanitizer.sanitize(grammar);

        assertThat(cleaned.getItems()).isEmpty();
    }

    @Test
    void dropsFluencyStutter_withTrailingContextWord() {
        GrammarAnalysisResult grammar = result(item(
                "I read the the book yesterday.",
                "I read the book yesterday.",
                error("FLUENCY_REDUNDANCY", "the the book → the book（口头重复）")));

        GrammarAnalysisResult cleaned = sanitizer.sanitize(grammar);

        assertThat(cleaned.getItems()).isEmpty();
    }

    @Test
    void dropsFluencyStutter_phraseRepeatWithTrailingContext() {
        GrammarAnalysisResult grammar = result(item(
                "I just I just want to go home.",
                "I just want to go home.",
                error("FLUENCY_REDUNDANCY", "I just I just want → I just want（口头重复）")));

        GrammarAnalysisResult cleaned = sanitizer.sanitize(grammar);

        assertThat(cleaned.getItems()).isEmpty();
    }

    @Test
    void dropsFluencyStutter_andAndWithTrailingContext() {
        GrammarAnalysisResult grammar = result(item(
                "and and I went there.",
                "And I went there.",
                error("FLUENCY_REDUNDANCY", "and and I → and I（口头重复）")));

        GrammarAnalysisResult cleaned = sanitizer.sanitize(grammar);

        assertThat(cleaned.getItems()).isEmpty();
    }

    @Test
    void dropsFluencyStutter_whenPointIdHasWhitespace() {
        GrammarAnalysisResult grammar = result(item(
                "taste taste is weird.",
                "Taste is weird.",
                error("  FLUENCY_REDUNDANCY  ", "taste taste → taste（口头重复）")));

        GrammarAnalysisResult cleaned = sanitizer.sanitize(grammar);

        assertThat(cleaned.getItems()).isEmpty();
    }

    @Test
    void keepsSemanticRedundancy_notStutter() {
        GrammarAnalysisResult grammar = result(item(
                "Please repeat again the answer.",
                "Please repeat the answer.",
                error("FLUENCY_REDUNDANCY", "repeat again → repeat（语义叠词）")));

        GrammarAnalysisResult cleaned = sanitizer.sanitize(grammar);

        assertThat(cleaned.getItems()).hasSize(1);
        assertThat(cleaned.getItems().get(0).getErrors()).hasSize(1);
    }

    @Test
    void keepsReturnBack_notStutter() {
        GrammarAnalysisResult grammar = result(item(
                "I will return back tomorrow.",
                "I will return tomorrow.",
                error("FLUENCY_REDUNDANCY", "return back → return（语义叠词）")));

        GrammarAnalysisResult cleaned = sanitizer.sanitize(grammar);

        assertThat(cleaned.getItems()).hasSize(1);
    }

    @Test
    void keepsStutter_whenStutterDropDisabled() {
        properties.setSanitizerDropFluencyStutter(false);
        GrammarAnalysisResult grammar = result(item(
                "taste taste is weird.",
                "Taste is weird.",
                error("FLUENCY_REDUNDANCY", "taste taste → taste（口头重复）")));

        GrammarAnalysisResult cleaned = sanitizer.sanitize(grammar);

        assertThat(cleaned.getItems()).hasSize(1);
    }

    @Test
    void dropsShortFluencyFragment() {
        GrammarAnalysisResult grammar = result(item(
                "From",
                "From there we continued.",
                error("FLUENCY_INCOMPLETE", "From → From there（句子中断）")));

        GrammarAnalysisResult cleaned = sanitizer.sanitize(grammar);

        assertThat(cleaned.getItems()).isEmpty();
    }

    @Test
    void dropsShortFluencyFragment_twoTokens() {
        GrammarAnalysisResult grammar = result(item(
                "B S",
                "Business school.",
                error("FLUENCY_INCOMPLETE", "B S → Business school（碎片）")));

        GrammarAnalysisResult cleaned = sanitizer.sanitize(grammar);

        assertThat(cleaned.getItems()).isEmpty();
    }

    @Test
    void keepsRealIncompleteSentence_threeOrMoreWords() {
        GrammarAnalysisResult grammar = result(item(
                "We are going to",
                "We are going to visit the market.",
                error("FLUENCY_INCOMPLETE", "We are going to → We are going to visit the market（思路中断）")));

        GrammarAnalysisResult cleaned = sanitizer.sanitize(grammar);

        assertThat(cleaned.getItems()).hasSize(1);
        assertThat(cleaned.getItems().get(0).getErrors()).hasSize(1);
    }

    @Test
    void keepsShortFragment_whenFragmentDropDisabled() {
        properties.setSanitizerDropShortFluencyFragment(false);
        GrammarAnalysisResult grammar = result(item(
                "Follow-up.",
                "Follow-up question.",
                error("FLUENCY_INCOMPLETE", "Follow-up → Follow-up question（碎片）")));

        GrammarAnalysisResult cleaned = sanitizer.sanitize(grammar);

        assertThat(cleaned.getItems()).hasSize(1);
    }

    @Test
    void keepsFluencyIncomplete_whenOriginalSentenceBlank() {
        // 空原句不做短碎片拦截（与 span 校验一致：无原文上下文时跳过）
        GrammarAnalysisResult grammar = result(item(
                "   ",
                "We are going to visit the market.",
                error("FLUENCY_INCOMPLETE", "We are going to → We are going to visit the market（思路中断）")));

        GrammarAnalysisResult cleaned = sanitizer.sanitize(grammar);

        assertThat(cleaned.getItems()).hasSize(1);
        assertThat(cleaned.getItems().get(0).getErrors()).hasSize(1);
    }

    @Test
    void replacesUnknownPointIdWithFallback() {
        GrammarAnalysisResult grammar = result(item(
                "Some raw sentence here.",
                "Some suggestion here.",
                error("NOT_REAL", "raw → cleaned（未知知识点）")));

        GrammarAnalysisResult cleaned = sanitizer.sanitize(grammar);

        assertThat(cleaned.getItems()).hasSize(1);
        List<GrammarErrorDto> errors = cleaned.getItems().get(0).getErrors();
        assertThat(errors).hasSize(1);
        assertThat(errors.get(0).getPointId()).isEqualTo(PointDictionary.FALLBACK_POINT_ID);
    }

    @Test
    void replacesBlankOrNullPointIdWithFallback() {
        GrammarAnalysisResult grammar = result(item(
                "Some raw sentence here.",
                "Some suggestion here.",
                error("", "raw → cleaned（空白 pointId）"),
                error(null, "sentence → fixed（空 pointId）")));

        GrammarAnalysisResult cleaned = sanitizer.sanitize(grammar);

        assertThat(cleaned.getItems()).hasSize(1);
        List<GrammarErrorDto> errors = cleaned.getItems().get(0).getErrors();
        assertThat(errors).hasSize(2);
        assertThat(errors).allSatisfy(e -> assertThat(e.getPointId()).isEqualTo(PointDictionary.FALLBACK_POINT_ID));
    }

    @Test
    void keepsValidPointIdUnchanged() {
        GrammarAnalysisResult grammar = result(item(
                "And today I want to recap some phrase and vocabulary I learned.",
                "And today I want to recap some phrases and vocabulary I learned.",
                error("PLURAL_COUNTABLE", "phrase → phrases（some 后接可数名词复数）")));

        GrammarAnalysisResult cleaned = sanitizer.sanitize(grammar);

        assertThat(cleaned.getItems()).hasSize(1);
        assertThat(cleaned.getItems().get(0).getErrors().get(0).getPointId()).isEqualTo("PLURAL_COUNTABLE");
    }

    @Test
    void keepsApostropheAndHyphenCorrections_dropsSpacingOnlyPseudoErrors() {
        GrammarAnalysisResult grammar = result(
                item("I think it's ready.",
                        "I think its ready.",
                        error("WORD_FORM_POS", "it's → its（撇号）")),
                item("I dont know the answer.",
                        "I don't know the answer.",
                        error("WORD_FORM_POS", "dont → don't（撇号）")),
                item("Im happy today.",
                        "I'm happy today.",
                        error("WORD_FORM_POS", "Im → I'm（撇号）")),
                item("The kids room is messy.",
                        "The kid's room is messy.",
                        error("WORD_FORM_POS", "kids → kid's（撇号）")),
                item("This is a wellknown fact.",
                        "This is a well-known fact.",
                        error("WORD_FORM_POS", "wellknown → well-known（连字符）")),
                item("I want toexpand my vocabulary.",
                        "I want to expand my vocabulary.",
                        error("WORD_FORM_POS", "toexpand → to expand（只是空格）")),
                item("I go there everyday now.",
                        "I go there every day now.",
                        error("WORD_FORM_POS", "everyday → every day（只是空格）")));

        GrammarAnalysisResult cleaned = sanitizer.sanitize(grammar);

        assertThat(cleaned.getItems()).extracting(kept -> kept.getErrors().get(0).getPoint())
                .containsExactly(
                        "it's → its（撇号）",
                        "dont → don't（撇号）",
                        "Im → I'm（撇号）",
                        "kids → kid's（撇号）",
                        "wellknown → well-known（连字符）");
    }

    @Test
    void unknownPointIdLosesSameSpanDedupeToFluencyRedundancy() {
        GrammarAnalysisResult grammar = result(item(
                "Please repeat again the answer.",
                "Please repeat the answer.",
                error("UNKNOWN_FAKE_ID", "repeat again → repeat（编造知识点）"),
                error("FLUENCY_REDUNDANCY", "repeat again → repeat（语义叠词）")));

        GrammarAnalysisResult cleaned = sanitizer.sanitize(grammar);

        assertThat(cleaned.getItems()).hasSize(1);
        assertThat(cleaned.getItems().get(0).getErrors()).extracting(GrammarErrorDto::getPointId)
                .containsExactly("FLUENCY_REDUNDANCY");
    }

    @Test
    void unclassifiedPointIdLosesSameSpanDedupeToFluencyRedundancy() {
        GrammarAnalysisResult grammar = result(item(
                "Please repeat again the answer.",
                "Please repeat the answer.",
                error("UNCLASSIFIED", "repeat again → repeat（模型越界输出兜底值）"),
                error("FLUENCY_REDUNDANCY", "repeat again → repeat（语义叠词）")));

        GrammarAnalysisResult cleaned = sanitizer.sanitize(grammar);

        assertThat(cleaned.getItems()).hasSize(1);
        assertThat(cleaned.getItems().get(0).getErrors()).extracting(GrammarErrorDto::getPointId)
                .containsExactly("FLUENCY_REDUNDANCY");
    }

    @Test
    void shell191_dropsWhitespaceEquivalentPseudoErrors() {
        GrammarAnalysisResult grammar = result(
                item("I want toexpand my vocabulary.",
                        "I want to expand my vocabulary.",
                        error("WORD_FORM_POS", "toexpand → to expand（只是空格）")),
                item("I go there everyday now.",
                        "I go there every day now.",
                        error("WORD_FORM_POS", "everyday → every day（只是空格）")));

        GrammarAnalysisResult cleaned = sanitizer.sanitize(grammar);

        assertThat(cleaned.getItems()).isEmpty();
    }

    @Test
    void shell191_dropsSharedPrefixSelfCorrection() {
        GrammarAnalysisResult grammar = result(
                item("improve theirs improve their individual competitiveness",
                        "improve their individual competitiveness",
                        error("PRONOUN_NUMBER", "theirs → their（1 词前缀后重启）")),
                item("I want to theirs want to their skills.",
                        "I want to their skills.",
                        error("PRONOUN_NUMBER", "theirs → their（2 词前缀后重启）")));

        GrammarAnalysisResult cleaned = sanitizer.sanitize(grammar);

        assertThat(cleaned.getItems()).isEmpty();
    }

    @Test
    void dropsSelfCorrection_whenSeparatedBySpokenFillers() {
        GrammarAnalysisResult grammar = result(
                item("I must uh um to mm to go I must uh go.",
                        "I must go.",
                        error("AUX_MODAL_BASE", "must to go → must go（情态动词后不加 to）"),
                        error("AUX_MODAL_BASE", "to mm to go → go（带填充词与重复重启）")),
                item("It have uh um it has a book.",
                        "It has a book.",
                        error("SVA_THIRD_PERSON", "It have → It has（隔着 uh um 立刻自修）")));

        GrammarAnalysisResult cleaned = sanitizer.sanitize(grammar);

        assertThat(cleaned.getItems()).isEmpty();
    }

    @Test
    void keepsRealError_whenSentenceContainsSpokenFillersWithoutSelfCorrection() {
        GrammarAnalysisResult grammar = result(
                item("I want to uh go there yesterday.",
                        "I wanted to go there yesterday.",
                        error("PAST_SIMPLE_DONE", "want to → wanted to（过去时）")),
                item("She uh go to school every day.",
                        "She goes to school every day.",
                        error("SVA_THIRD_PERSON", "go → goes（第三人称单数）")));

        GrammarAnalysisResult cleaned = sanitizer.sanitize(grammar);

        assertThat(cleaned.getItems()).hasSize(2);
        assertThat(cleaned.getItems().get(0).getErrors()).extracting(GrammarErrorDto::getPointId)
                .containsExactly("PAST_SIMPLE_DONE");
        assertThat(cleaned.getItems().get(1).getErrors()).extracting(GrammarErrorDto::getPointId)
                .containsExactly("SVA_THIRD_PERSON");
    }

    @Test
    void shell191_keepsDistantRepeatAndInWordFragment() {
        GrammarAnalysisResult grammar = result(
                item("Theirs is useful in team sports but their is only a determiner.",
                        "Their is useful in team sports but their is only a determiner.",
                        error("PRONOUN_NUMBER", "theirs → their（相距甚远）")),
                item("I need a tomato too.",
                        "I need a tomato too.",
                        error("LEXICAL_GAP", "to → too（只命中词内片段）")));

        GrammarAnalysisResult cleaned = sanitizer.sanitize(grammar);

        assertThat(cleaned.getItems()).hasSize(2);
        assertThat(cleaned.getItems().get(0).getErrors()).extracting(GrammarErrorDto::getPointId)
                .containsExactly("PRONOUN_NUMBER");
        assertThat(cleaned.getItems().get(1).getErrors()).extracting(GrammarErrorDto::getPointId)
                .containsExactly("LEXICAL_GAP");
    }

    @Test
    void shell191_dedupesRepeatAgain_keepsFluencyOverLexical() {
        GrammarAnalysisResult grammar = result(item(
                "Please repeat again the answer.",
                "Please repeat the answer.",
                error("LEXICAL_GAP", "repeat again → say it again（换词）"),
                error("FLUENCY_REDUNDANCY", "repeat again → repeat（语义叠词）")));

        GrammarAnalysisResult cleaned = sanitizer.sanitize(grammar);

        assertThat(cleaned.getItems()).hasSize(1);
        assertThat(cleaned.getItems().get(0).getErrors()).extracting(GrammarErrorDto::getPointId)
                .containsExactly("FLUENCY_REDUNDANCY");
    }

    @Test
    void shell191_sameSpanPrefersSpecificRuleThenFallbackThenFirstFluency() {
        GrammarAnalysisResult grammar = result(
                item("Please repeat again the answer.",
                        "Please repeat the answer.",
                        error("LEXICAL_GAP", "repeat again → say it again（换词）"),
                        error("FLUENCY_REDUNDANCY", "repeat again → repeat（语义叠词）"),
                        error("WORD_FORM_POS", "repeat again → repeating（兜底叶子）"),
                        error("ARTICLE_A_AN", "repeat again → repeat（具体规则）")),
                item("Please repeat again tomorrow.",
                        "Please repeat tomorrow.",
                        error("FLUENCY_REDUNDANCY", "repeat again → repeat（语义叠词）"),
                        error("WORD_FORM_POS", "repeat again → repeating（兜底叶子）")),
                item("Please repeat again later.",
                        "Please repeat later.",
                        error("FLUENCY_INCOMPLETE", "repeat again → repeat（同级先出现）"),
                        error("FLUENCY_REDUNDANCY", "repeat again → repeat（同级后出现）")));

        GrammarAnalysisResult cleaned = sanitizer.sanitize(grammar);

        assertThat(cleaned.getItems()).hasSize(3);
        assertThat(cleaned.getItems().get(0).getErrors()).extracting(GrammarErrorDto::getPointId)
                .containsExactly("ARTICLE_A_AN");
        assertThat(cleaned.getItems().get(1).getErrors()).extracting(GrammarErrorDto::getPointId)
                .containsExactly("WORD_FORM_POS");
        assertThat(cleaned.getItems().get(2).getErrors()).extracting(GrammarErrorDto::getPointId)
                .containsExactly("FLUENCY_INCOMPLETE");
    }

    @Test
    void shell191_unparsedSpanStaysBesideDedupedWrong() {
        properties.setSanitizerDropPseudoErrors(false);
        GrammarAnalysisResult grammar = result(item(
                "Please repeat again the answer.",
                "Please repeat the answer.",
                error("FLUENCY_OTHER", "无法解析的说明"),
                error("LEXICAL_GAP", "repeat again → say it again（换词）"),
                error("FLUENCY_REDUNDANCY", "repeat again → repeat（语义叠词）")));

        GrammarAnalysisResult cleaned = sanitizer.sanitize(grammar);

        assertThat(cleaned.getItems()).hasSize(1);
        assertThat(cleaned.getItems().get(0).getErrors()).extracting(GrammarErrorDto::getPointId)
                .containsExactly("FLUENCY_OTHER", "FLUENCY_REDUNDANCY");
    }

    @Test
    void disabledSanitizer_keepsEverything() {
        properties.setSanitizerEnabled(false);
        GrammarAnalysisResult grammar = result(item(
                "I like this book.",
                "I really like this book.",
                error("LEXICAL_GAP", "not present at all → x（凭空捏造）")));

        GrammarAnalysisResult cleaned = sanitizer.sanitize(grammar);

        assertThat(cleaned.getItems()).hasSize(1);
        assertThat(cleaned.getItems().get(0).getErrors()).hasSize(1);
    }
}
