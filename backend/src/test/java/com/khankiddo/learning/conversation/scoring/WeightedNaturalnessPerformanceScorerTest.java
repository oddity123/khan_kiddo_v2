package com.khankiddo.learning.conversation.scoring;

import com.khankiddo.learning.config.PerformanceScoringProperties;
import com.khankiddo.learning.knowledge.PointDictionary;
import com.khankiddo.learning.knowledge.PointScoringSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class WeightedNaturalnessPerformanceScorerTest {

    private static final PointDictionary DICTIONARY =
            PointDictionary.loadFromClasspath("knowledge/point-dictionary-v1.json");

    private WeightedNaturalnessPerformanceScorer scorer;

    @BeforeEach
    void setUp() {
        PerformanceScoringProperties properties = calibratedProperties();
        scorer = new WeightedNaturalnessPerformanceScorer(properties, DICTIONARY);
    }

    @Test
    void noErrors_returnsMaxScore() {
        PerformanceScoreResult result = scorer.score(new PerformanceScoringInput(10, List.of()));
        assertThat(result.overall()).isEqualTo(98);
        assertThat(result.naturalness()).isEqualTo(98);
    }

    @Test
    void sameInput_producesDeterministicScore() {
        PerformanceScoringInput input = new PerformanceScoringInput(
                8,
                List.of(
                        new PerformanceScoringInput.SentenceErrors(
                                List.of("COLLOCATION", "PAST_SIMPLE_DONE")),
                        new PerformanceScoringInput.SentenceErrors(
                                List.of("ARTICLE_GENERIC_ZERO"))));
        PerformanceScoreResult first = scorer.score(input);
        PerformanceScoreResult second = scorer.score(input);
        assertThat(second).isEqualTo(first);
        assertThat(first.overall()).isBetween(45, 98);
    }

    @Test
    void severeErrors_scoreLowerThanMinorErrors() {
        PerformanceScoringInput severe = new PerformanceScoringInput(
                5,
                List.of(new PerformanceScoringInput.SentenceErrors(
                        List.of("AUX_MODAL_BASE", "PAST_SIMPLE_DONE", "FLUENCY_INCOMPLETE"))));
        PerformanceScoringInput minor = new PerformanceScoringInput(
                5,
                List.of(new PerformanceScoringInput.SentenceErrors(
                        List.of("ARTICLE_GENERIC_ZERO", "FLUENCY_REDUNDANCY"))));
        assertThat(scorer.score(severe).overall()).isLessThan(scorer.score(minor).overall());
    }

    @Test
    void overall_isWeightedAverageOfDimensionScores() {
        PerformanceScoringInput input = new PerformanceScoringInput(
                10,
                List.of(
                        new PerformanceScoringInput.SentenceErrors(List.of("COLLOCATION")),
                        new PerformanceScoringInput.SentenceErrors(List.of("PAST_SIMPLE_DONE")),
                        new PerformanceScoringInput.SentenceErrors(List.of("FLUENCY_INCOMPLETE")),
                        new PerformanceScoringInput.SentenceErrors(List.of("LEXICAL_GAP"))));

        PerformanceScoreResult result = scorer.score(input);

        double expectedOverall = (result.naturalness() * 0.40
                + result.accuracy() * 0.25
                + result.fluency() * 0.20
                + result.lexical() * 0.15) / 1.0;
        assertThat(result.overall()).isEqualTo((int) Math.round(expectedOverall));
    }

    @Test
    void fatalTense_triggersSeverePenaltyInAccuracyDimension() {
        PerformanceScoringInput tenseOnly = new PerformanceScoringInput(
                5,
                List.of(new PerformanceScoringInput.SentenceErrors(List.of("PAST_SIMPLE_DONE"))));
        PerformanceScoringInput articleOnly = new PerformanceScoringInput(
                5,
                List.of(new PerformanceScoringInput.SentenceErrors(List.of("ARTICLE_GENERIC_ZERO"))));

        assertThat(scorer.score(tenseOnly).accuracy()).isLessThan(scorer.score(articleOnly).accuracy());
    }

    @Test
    void preposition_isBasicNotFatal() {
        assertThat(PointScoringSupport.isFatal(DICTIONARY.require("PREP_FIXED"))).isFalse();
        assertThat(PointScoringSupport.errorLevel(DICTIONARY.require("PREP_FIXED"))).isEqualTo("BASIC");
    }

    @Test
    void naturalnessPenalty_doesNotDeflateAccuracyWhenOnlyCollocationPresent() {
        PerformanceScoringInput collocationOnly = new PerformanceScoringInput(
                8,
                List.of(new PerformanceScoringInput.SentenceErrors(List.of("COLLOCATION"))));

        PerformanceScoreResult result = scorer.score(collocationOnly);

        assertThat(result.naturalness()).isLessThan(98);
        assertThat(result.accuracy()).isEqualTo(98);
    }

    @Test
    void shortConversation_isSmootherThanWithoutSmoothing() {
        PerformanceScoringProperties smooth = calibratedProperties();
        smooth.setDensitySmoothingK(2.0);

        PerformanceScoringProperties harsh = calibratedProperties();
        harsh.setDensitySmoothingK(0.0);

        PerformanceScoringInput input = new PerformanceScoringInput(
                1,
                List.of(new PerformanceScoringInput.SentenceErrors(
                        List.of("FLUENCY_INCOMPLETE", "AUX_MODAL_BASE"))));

        int smoothScore = new WeightedNaturalnessPerformanceScorer(smooth, DICTIONARY).score(input).overall();
        int harshScore = new WeightedNaturalnessPerformanceScorer(harsh, DICTIONARY).score(input).overall();
        assertThat(smoothScore).isGreaterThan(harshScore);
    }

    /**
     * 典型队列区分度：零错 / 轻错 / 中等偏轻 / 中等偏重 / 重错应拉开，且 0 错仍为满分。
     */
    @Test
    void typicalQueues_separateLightMediumHeavyScores() {
        int zero = scorer.score(new PerformanceScoringInput(10, List.of())).overall();
        int sparseLight = scorer.score(sparseLightQueue()).overall();
        int light = scorer.score(lightQueue()).overall();
        int medium = scorer.score(mediumQueue()).overall();
        int heavy = scorer.score(heavyQueue()).overall();

        assertThat(zero).isEqualTo(98);
        assertThat(sparseLight).isBetween(90, 94);
        assertThat(light).isBetween(78, 84);
        assertThat(medium).isBetween(69, 76);
        assertThat(heavy).isBetween(52, 62);
        assertThat(light - heavy).isGreaterThanOrEqualTo(20);
        assertThat(sparseLight).isGreaterThan(light);
        assertThat(light).isGreaterThan(medium);
        assertThat(medium).isGreaterThan(heavy);

        System.out.printf("score bands: zero=%d sparseLight=%d light=%d medium=%d heavy=%d diff(L-H)=%d%n",
                zero, sparseLight, light, medium, heavy, light - heavy);
    }

    @Test
    void sparseFatalOnly_doesNotCliffDiveOverall() {
        // 10 句里仅 5 处 PAST_SIMPLE_DONE（无其他错）不应因 severe 断崖暴跌
        List<PerformanceScoringInput.SentenceErrors> sentences = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            sentences.add(new PerformanceScoringInput.SentenceErrors(List.of("PAST_SIMPLE_DONE")));
        }
        int overall = scorer.score(new PerformanceScoringInput(10, sentences)).overall();
        assertThat(overall).isGreaterThanOrEqualTo(84);
        System.out.printf("sparseFatal overall=%d%n", overall);
    }

    @Test
    void denseNonFatalHeavy_scoresClearlyBelowLight() {
        // 高密度非 FATAL 重错场也能明显低于轻错场（区分度交给密度曲线）
        int light = scorer.score(lightQueue()).overall();
        int denseNonFatal = scorer.score(denseNonFatalHeavyQueue()).overall();
        assertThat(denseNonFatal).isLessThan(light);
        assertThat(light - denseNonFatal).isGreaterThanOrEqualTo(15);
        System.out.printf("denseNonFatal=%d light=%d diff=%d%n", denseNonFatal, light, light - denseNonFatal);
    }

    @Test
    void effectiveScoringDenominator_excludesUltraShortRepliesAndFloorsAtErrorsOrOne() {
        List<String> mixed = List.of(
                "Yeah.",
                "oh-oh",
                "We?",
                "Negotiate",
                "I don't",
                "I went home.",
                "She likes reading books every day.");

        assertThat(PerformanceScoringInput.countEffectiveSentences(mixed, 3)).isEqualTo(2);
        assertThat(PerformanceScoringInput.effectiveScoringDenominator(mixed, 1, 3)).isEqualTo(2);
        assertThat(PerformanceScoringInput.effectiveScoringDenominator(mixed, 4, 3)).isEqualTo(4);

        List<String> allShort = List.of("Yeah.", "OK.", "oh-oh");
        assertThat(PerformanceScoringInput.countEffectiveSentences(allShort, 3)).isZero();
        assertThat(PerformanceScoringInput.effectiveScoringDenominator(allShort, 0, 3)).isEqualTo(1);
        assertThat(PerformanceScoringInput.effectiveScoringDenominator(allShort, 2, 3)).isEqualTo(2);
    }

    @Test
    void mixingShortRepliesDoesNotDiluteHeavyErrorScoreWhenUsingEffectiveDenominator() {
        PerformanceScoringInput heavy = heavyQueue();
        List<String> sentencesWithShortNoise = new ArrayList<>();
        for (int i = 0; i < 27; i++) {
            sentencesWithShortNoise.add("I think this sentence has enough words.");
        }
        for (int i = 0; i < 25; i++) {
            sentencesWithShortNoise.add(i % 2 == 0 ? "Yeah." : "oh-oh");
        }

        int effectiveDenominator = PerformanceScoringInput.effectiveScoringDenominator(
                sentencesWithShortNoise, heavy.sentencesWithErrors().size(), 3);
        int scoreWithoutNoise = scorer.score(heavy).overall();
        int scoreWithFilteredNoise = scorer.score(
                new PerformanceScoringInput(effectiveDenominator, heavy.sentencesWithErrors())).overall();
        int dilutedScoreIfUnfiltered = scorer.score(
                new PerformanceScoringInput(sentencesWithShortNoise.size(), heavy.sentencesWithErrors())).overall();

        assertThat(effectiveDenominator).isEqualTo(27);
        assertThat(scoreWithFilteredNoise).isEqualTo(scoreWithoutNoise);
        assertThat(dilutedScoreIfUnfiltered).isGreaterThan(scoreWithFilteredNoise);
    }

    @Test
    void otherLeavesMatchOwnFamilyProfileAndUnclassifiedSkipsAccuracyPenalty() {
        PerformanceScoringInput articleOther = new PerformanceScoringInput(
                10, List.of(new PerformanceScoringInput.SentenceErrors(List.of("ARTICLE_OTHER"))));
        PerformanceScoringInput articleSpecific = new PerformanceScoringInput(
                10, List.of(new PerformanceScoringInput.SentenceErrors(List.of("ARTICLE_GENERIC_ZERO"))));
        assertThat(scorer.score(articleOther)).isEqualTo(scorer.score(articleSpecific));

        PerformanceScoringInput fluencyOther = new PerformanceScoringInput(
                10, List.of(new PerformanceScoringInput.SentenceErrors(List.of("FLUENCY_OTHER"))));
        PerformanceScoringInput fluencyIncomplete = new PerformanceScoringInput(
                10, List.of(new PerformanceScoringInput.SentenceErrors(List.of("FLUENCY_INCOMPLETE"))));
        PerformanceScoreResult fluencyOtherScore = scorer.score(fluencyOther);
        assertThat(fluencyOtherScore.naturalness()).isEqualTo(98);
        assertThat(fluencyOtherScore.fluency()).isGreaterThan(scorer.score(fluencyIncomplete).fluency());

        PerformanceScoringInput unknownPoint = new PerformanceScoringInput(
                10, List.of(new PerformanceScoringInput.SentenceErrors(List.of("NOT_A_REAL_POINT"))));
        assertThat(scorer.score(unknownPoint).accuracy()).isEqualTo(98);
    }

    /** 25 句 / 5 处轻错（真正高分段好学生样本） */
    private static PerformanceScoringInput sparseLightQueue() {
        return new PerformanceScoringInput(25, List.of(
                new PerformanceScoringInput.SentenceErrors(List.of("ARTICLE_FIRST_MENTION")),
                new PerformanceScoringInput.SentenceErrors(List.of("COLLOCATION")),
                new PerformanceScoringInput.SentenceErrors(List.of("PLURAL_COUNTABLE")),
                new PerformanceScoringInput.SentenceErrors(List.of("PREP_FIXED")),
                new PerformanceScoringInput.SentenceErrors(List.of("LEXICAL_GAP"))));
    }

    /** ~17 句 / 13 错轻错形态（搭配占比适中，不以 6 条 COLLOCATION 主导） */
    private static PerformanceScoringInput lightQueue() {
        List<PerformanceScoringInput.SentenceErrors> sentences = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            sentences.add(new PerformanceScoringInput.SentenceErrors(List.of("COLLOCATION")));
        }
        sentences.add(new PerformanceScoringInput.SentenceErrors(List.of("LEXICAL_GAP")));
        sentences.add(new PerformanceScoringInput.SentenceErrors(List.of("LEXICAL_GAP")));
        sentences.add(new PerformanceScoringInput.SentenceErrors(List.of("PREP_FIXED")));
        sentences.add(new PerformanceScoringInput.SentenceErrors(List.of("ARTICLE_GENERIC_ZERO")));
        sentences.add(new PerformanceScoringInput.SentenceErrors(List.of("ARTICLE_FIRST_MENTION")));
        sentences.add(new PerformanceScoringInput.SentenceErrors(List.of("ARTICLE_A_AN")));
        sentences.add(new PerformanceScoringInput.SentenceErrors(List.of("PLURAL_COUNTABLE")));
        sentences.add(new PerformanceScoringInput.SentenceErrors(List.of("FLUENCY_REDUNDANCY")));
        sentences.add(new PerformanceScoringInput.SentenceErrors(List.of("WORD_FORM_POS")));
        sentences.add(new PerformanceScoringInput.SentenceErrors(List.of("FEEL_ED_ADJ")));
        return new PerformanceScoringInput(17, sentences);
    }

    /** ~17 句 / ~22 错（中等） */
    private static PerformanceScoringInput mediumQueue() {
        List<PerformanceScoringInput.SentenceErrors> sentences = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            sentences.add(new PerformanceScoringInput.SentenceErrors(List.of("LEXICAL_GAP")));
        }
        for (int i = 0; i < 3; i++) {
            sentences.add(new PerformanceScoringInput.SentenceErrors(List.of("FLUENCY_INCOMPLETE")));
        }
        for (int i = 0; i < 4; i++) {
            sentences.add(new PerformanceScoringInput.SentenceErrors(List.of("STRUCTURE_OTHER")));
        }
        sentences.add(new PerformanceScoringInput.SentenceErrors(List.of("SVA_THIRD_PERSON")));
        sentences.add(new PerformanceScoringInput.SentenceErrors(List.of("SVA_THIRD_PERSON")));
        for (int i = 0; i < 4; i++) {
            sentences.add(new PerformanceScoringInput.SentenceErrors(List.of("ARTICLE_GENERIC_ZERO")));
        }
        sentences.add(new PerformanceScoringInput.SentenceErrors(
                List.of("FLUENCY_REDUNDANCY", "FLUENCY_REDUNDANCY")));
        sentences.add(new PerformanceScoringInput.SentenceErrors(List.of("COLLOCATION")));
        return new PerformanceScoringInput(17, sentences);
    }

    /** ~27 句 / ~80 错含多条 FATAL（shell#149 重错形态） */
    private static PerformanceScoringInput heavyQueue() {
        List<PerformanceScoringInput.SentenceErrors> sentences = new ArrayList<>();
        for (int i = 0; i < 9; i++) {
            sentences.add(new PerformanceScoringInput.SentenceErrors(List.of(
                    "PAST_SIMPLE_DONE", "SVA_THIRD_PERSON", "WORD_FORM_POS", "COLLOCATION")));
        }
        for (int i = 0; i < 6; i++) {
            sentences.add(new PerformanceScoringInput.SentenceErrors(List.of(
                    "FLUENCY_INCOMPLETE", "FLUENCY_REDUNDANCY", "STRUCTURE_OTHER", "PREP_FIXED")));
        }
        for (int i = 0; i < 5; i++) {
            sentences.add(new PerformanceScoringInput.SentenceErrors(List.of(
                    "COLLOCATION", "WORD_FORM_POS", "FEEL_ED_ADJ", "ARTICLE_GENERIC_ZERO")));
        }
        return new PerformanceScoringInput(27, sentences);
    }

    /** 高密度非 FATAL 重错场（无 PAST_SIMPLE_DONE / SVA 等 FATAL） */
    private static PerformanceScoringInput denseNonFatalHeavyQueue() {
        List<PerformanceScoringInput.SentenceErrors> sentences = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            sentences.add(new PerformanceScoringInput.SentenceErrors(List.of(
                    "COLLOCATION",
                    "LEXICAL_GAP",
                    "FLUENCY_INCOMPLETE",
                    "ARTICLE_GENERIC_ZERO",
                    "WORD_FORM_POS",
                    "STRUCTURE_OTHER")));
        }
        return new PerformanceScoringInput(27, sentences);
    }

    /** 与 performance-scoring.yml / Properties 默认值对齐的单测配置。 */
    private static PerformanceScoringProperties calibratedProperties() {
        PerformanceScoringProperties properties = new PerformanceScoringProperties();
        properties.setBaseScore(98);
        properties.setMinScore(45);
        properties.setMaxScore(98);
        properties.setDensityDecay(0.70);
        properties.setDensityMultiplier(54);
        properties.setDensitySmoothingK(2.0);
        properties.setMaxWeightedPenaltyPerSentence(6.0);
        properties.setSevereSentencePenalty(12.0);
        properties.setNaturalnessSentencePenalty(8.0);
        properties.setDefaultProfileWeight(1.0);
        properties.setProfileWeights(defaultProfileWeights());
        properties.setDimensions(defaultDimensions());
        return properties;
    }

    private static Map<String, Double> defaultProfileWeights() {
        Map<String, Double> weights = new LinkedHashMap<>();
        weights.put("INCOMPLETE", 3.5);
        weights.put("COLLOCATION", 3.0);
        weights.put("STRUCTURE", 2.8);
        weights.put("WORD_CHOICE", 2.4);
        weights.put("CLAUSE", 2.4);
        weights.put("TENSE", 2.2);
        weights.put("AGREEMENT", 2.1);
        weights.put("PREPOSITION", 1.9);
        weights.put("WORD_FORM", 1.6);
        weights.put("PRONOUN", 1.5);
        weights.put("FLUENCY", 1.5);
        weights.put("ARTICLE", 1.2);
        weights.put("PLURAL", 1.2);
        weights.put("REDUNDANCY", 1.1);
        return weights;
    }

    private static Map<String, PerformanceScoringProperties.DimensionConfig> defaultDimensions() {
        Map<String, PerformanceScoringProperties.DimensionConfig> dims = new LinkedHashMap<>();
        dims.put("naturalness", dimension(0.40, List.of("COLLOCATION", "WORD_CHOICE", "REDUNDANCY")));
        dims.put("accuracy", dimension(0.25, List.of(
                "TENSE", "AGREEMENT", "PREPOSITION", "STRUCTURE", "CLAUSE",
                "PLURAL", "ARTICLE", "PRONOUN", "WORD_FORM")));
        dims.put("fluency", dimension(0.20, List.of("INCOMPLETE", "FLUENCY", "REDUNDANCY")));
        dims.put("lexical", dimension(0.15, List.of("WORD_CHOICE", "COLLOCATION")));
        return dims;
    }

    private static PerformanceScoringProperties.DimensionConfig dimension(double weight, List<String> profiles) {
        PerformanceScoringProperties.DimensionConfig config = new PerformanceScoringProperties.DimensionConfig();
        config.setWeightInOverall(weight);
        config.setProfiles(profiles);
        return config;
    }
}
