package com.khankiddo.learning.knowledge;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HabitCardScorerTest {

    @Test
    void rarePrepositionNeverEntersTop() {
        PointDictionary dict = PointDictionary.loadFromClasspath("knowledge/point-dictionary-v1.json");
        HabitCardScorer scorer = new HabitCardScorer(dict);
        assertEquals(CardPolicy.RARE, dict.require("PREP_FIXED").cardPolicy());

        List<HabitScoreInput.ErrorHit> hits = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            hits.add(hit("PREP_FIXED", "BASIC", "interested for", "interested in", "I am interested for it."));
        }
        hits.add(hit("FEEL_ED_ADJ", "NATURAL", "excited feeling", "excited", "I am excited feeling."));
        hits.add(hit("FEEL_ED_ADJ", "NATURAL", "bored feeling", "bored", "I felt bored feeling."));

        HabitCardScorer.HabitScoreResult result = scorer.score(new HabitScoreInput(hits));

        assertTrue(result.actionCards().stream().noneMatch(c -> "PREP_FIXED".equals(c.getPointId())));
        assertTrue(result.actionCards().stream().anyMatch(c -> "FAM_WORD_FORM".equals(c.getHabitKey())));
        assertEquals("FEEL_ED_ADJ", result.topHabit().getPointId());
    }

    @Test
    void lexicalIsSingleCandidateEvenIfManyHits() {
        PointDictionary dict = PointDictionary.loadFromClasspath("knowledge/point-dictionary-v1.json");
        HabitCardScorer scorer = new HabitCardScorer(dict);

        List<HabitScoreInput.ErrorHit> hits = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            hits.add(hit("LEXICAL_GAP", "NATURAL", "thing", "specific term", "I need that thing."));
        }

        HabitCardScorer.HabitScoreResult result = scorer.score(new HabitScoreInput(hits));

        long lexicalCardCount = result.actionCards().stream()
                .filter(c -> c.getChannel() == PointChannel.LEXICAL)
                .count();
        assertEquals(1, lexicalCardCount);
        assertEquals(10, result.topHabit().getErrorCount());
        assertEquals("LEXICAL", result.topHabit().getHabitKey());
    }

    @Test
    void requiresAtLeastTwoHits() {
        PointDictionary dict = PointDictionary.loadFromClasspath("knowledge/point-dictionary-v1.json");
        HabitCardScorer scorer = new HabitCardScorer(dict);

        List<HabitScoreInput.ErrorHit> hits = List.of(
                hit("FEEL_ED_ADJ", "NATURAL", "excited feeling", "excited", "I am excited feeling.")
        );

        HabitCardScorer.HabitScoreResult result = scorer.score(new HabitScoreInput(hits));

        assertTrue(result.actionCards().isEmpty());
        assertNull(result.topHabit());
    }

    @Test
    void familyCatchAllDoesNotStealHeadlineWhenSpecificLeavesExist() {
        PointDictionary dict = PointDictionary.loadFromClasspath("knowledge/point-dictionary-v1.json");
        HabitCardScorer scorer = new HabitCardScorer(dict);

        List<HabitScoreInput.ErrorHit> hits = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            hits.add(hit("WORD_FORM_POS", "BASIC", "accurate → check", "check", "and accurate the accuracy"));
        }
        hits.add(hit("GERUND_AS_SUBJECT", "BASIC", "improve → improving", "improving", "improve quality is urgent"));
        hits.add(hit("GERUND_AS_SUBJECT", "BASIC", "interrupt → interrupting", "interrupting", "interrupt is not fluent"));
        hits.add(hit("FEEL_ED_ADJ", "NATURAL", "exciting → excited", "excited", "I'm so exciting."));

        HabitCardScorer.HabitScoreResult result = scorer.score(new HabitScoreInput(hits));

        assertEquals("FAM_WORD_FORM", result.topHabit().getHabitKey());
        assertEquals("GERUND_AS_SUBJECT", result.topHabit().getPointId());
        assertTrue(result.topHabit().getHeadlineZh().contains("词形与词类容易用错"));
        assertTrue(result.topHabit().getWhyZh().contains("其中可先练"));
        assertTrue(result.topHabit().getWhyZh().contains("动词做主语"));
        assertTrue(!result.topHabit().getWhyZh().contains("FEEL_ED_ADJ"));
        assertTrue(!result.topHabit().getHeadlineZh().contains("其它词性"));
        String firstPoint = result.topHabit().getExamples().get(0).getErrorPoint();
        assertTrue(firstPoint.contains("improve") || firstPoint.contains("interrupt"));
        String practiceOriginal = result.topHabit().getPracticePrompt().getOriginalSentence();
        assertTrue(practiceOriginal.contains("improve") || practiceOriginal.contains("interrupt"));
    }

    @Test
    void familyCardUsesFamilyHeadlineEvenWhenTipLeafDominatesScore() {
        PointDictionary dict = PointDictionary.loadFromClasspath("knowledge/point-dictionary-v1.json");
        HabitCardScorer scorer = new HabitCardScorer(dict);

        List<HabitScoreInput.ErrorHit> hits = List.of(
                hit("GERUND_AS_SUBJECT", "BASIC", "improve → improving", "improving", "improve quality is urgent"),
                hit("GERUND_AS_SUBJECT", "BASIC", "interrupt → interrupting", "interrupting", "interrupt is not fluent"),
                hit("FEEL_ED_ADJ", "NATURAL", "exciting → excited", "excited", "I'm so exciting."),
                hit("FEEL_ED_ADJ", "NATURAL", "boring → bored", "bored", "I am so boring.")
        );

        HabitCardScorer.HabitScoreResult result = scorer.score(new HabitScoreInput(hits));

        assertEquals("FAM_WORD_FORM", result.topHabit().getHabitKey());
        assertEquals("GERUND_AS_SUBJECT", result.topHabit().getPointId());
        assertEquals("本次最该改：词形与词类容易用错", result.topHabit().getHeadlineZh());
        assertEquals("词形与词类", result.topHabit().getTitleZh());
        assertTrue(result.topHabit().getWhyZh().startsWith("其中可先练："));
        assertTrue(result.topHabit().getWhyZh().contains("动词做主语"));
    }

    @Test
    void emptyHitsProducesEmptyResult() {
        PointDictionary dict = PointDictionary.loadFromClasspath("knowledge/point-dictionary-v1.json");
        HabitCardScorer scorer = new HabitCardScorer(dict);

        HabitCardScorer.HabitScoreResult result = scorer.score(new HabitScoreInput(List.of()));

        assertNull(result.topHabit());
        assertTrue(result.actionCards().isEmpty());
        assertTrue(result.familyDistribution().isEmpty());
    }

    @Test
    void fluencyAtMostOneSlotAndDoesNotBeatFatalAgreementOrArticles() {
        PointDictionary dict = PointDictionary.loadFromClasspath("knowledge/point-dictionary-v1.json");
        HabitCardScorer scorer = new HabitCardScorer(dict);

        List<HabitScoreInput.ErrorHit> hits = new ArrayList<>();
        // 复现 shell #149 / jerrick #44：双流利度（5 中断=6.50 + 8 重复=5.20）对抗 5 FATAL 主谓一致(13.50) + 6 冠词(7.80)
        for (int i = 0; i < 5; i++) {
            hits.add(hit("FLUENCY_INCOMPLETE", "BASIC", "We are going to → We are going to visit it", "We are going to visit it.", "We are going to"));
        }
        for (int i = 0; i < 8; i++) {
            hits.add(hit("FLUENCY_REDUNDANCY", "STYLE", "repeat again → repeat", "Please repeat.", "Please repeat again."));
        }
        for (int i = 0; i < 5; i++) {
            hits.add(hit("SVA_THIRD_PERSON", "FATAL", "he go → he goes", "He goes there.", "He go there."));
        }
        for (int i = 0; i < 6; i++) {
            hits.add(hit("ARTICLE_FIRST_MENTION", "BASIC", "buy book → buy a book", "I buy a book.", "I buy book."));
        }

        HabitCardScorer.HabitScoreResult result = scorer.score(new HabitScoreInput(hits));

        assertEquals(3, result.actionCards().size());
        long fluencyCount = result.actionCards().stream()
                .filter(c -> c.getChannel() == PointChannel.FLUENCY)
                .count();
        assertEquals(1, fluencyCount);
        assertEquals("FAM_AGREEMENT", result.actionCards().get(0).getHabitKey());
        assertEquals("FAM_ARTICLE", result.actionCards().get(1).getHabitKey());
        assertEquals("FLUENCY_INCOMPLETE", result.actionCards().get(2).getHabitKey());
    }

    @Test
    void backfillPolicyDemotesLexicalBehindPrimaryAndUsesPureDictionaryWeight() {
        PointDictionary dict = PointDictionary.loadFromClasspath("knowledge/point-dictionary-v1.json");
        assertEquals(CardPolicy.BACKFILL, dict.require("LEXICAL_GAP").cardPolicy());
        assertEquals(CardPolicy.BACKFILL, dict.require("COLLOCATION").cardPolicy());
        HabitCardScorer scorer = new HabitCardScorer(dict);

        List<HabitScoreInput.ErrorHit> hits = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            hits.add(hit("LEXICAL_GAP", "NATURAL", "thing → gadget", "I need that gadget.", "I need that thing."));
        }
        for (int i = 0; i < 2; i++) {
            hits.add(hit("ARTICLE_A_AN", "BASIC", "a apple → an apple", "an apple", "I ate a apple."));
        }

        HabitCardScorer.HabitScoreResult result = scorer.score(new HabitScoreInput(hits));

        assertEquals(2, result.actionCards().size());
        assertEquals("FAM_ARTICLE", result.actionCards().get(0).getHabitKey());
        assertEquals("LEXICAL", result.actionCards().get(1).getHabitKey());
        // 纯字典公式：12 * 1.5(NATURAL) * 0.30(impactWeight) * 1.0 = 5.40
        assertEquals(5.40, result.actionCards().get(1).getScore(), 1e-6);
    }

    @Test
    void sameSentenceSameHabitDedupesScoreAndEligibility() {
        PointDictionary dict = PointDictionary.loadFromClasspath("knowledge/point-dictionary-v1.json");
        HabitCardScorer scorer = new HabitCardScorer(dict);

        // 同一句内 3 次 FLUENCY_REDUNDANCY 不得凭单句刷出习惯卡
        List<HabitScoreInput.ErrorHit> singleSentenceHits = List.of(
                hitWithSentence("s-dup", "FLUENCY_REDUNDANCY", "STYLE", "repeat again → repeat", "repeat", "repeat again"),
                hitWithSentence("s-dup", "FLUENCY_REDUNDANCY", "STYLE", "return back → return", "return", "return back"),
                hitWithSentence("s-dup", "FLUENCY_REDUNDANCY", "STYLE", "free gift → gift", "gift", "free gift")
        );
        HabitCardScorer.HabitScoreResult singleResult = scorer.score(new HabitScoreInput(singleSentenceHits));
        assertTrue(singleResult.actionCards().isEmpty());

        // 2 句共 4 处同家族错：计分按句取最高贡献分（errorCount = 2 句，不双倍刷分）
        List<HabitScoreInput.ErrorHit> twoSentenceHits = List.of(
                hitWithSentence("s1", "ARTICLE_A_AN", "BASIC", "a apple → an apple", "an apple", "a apple and the books"),
                hitWithSentence("s1", "ARTICLE_GENERIC_ZERO", "BASIC", "the books → books", "books", "a apple and the books"),
                hitWithSentence("s2", "ARTICLE_FIRST_MENTION", "BASIC", "buy pen → buy a pen", "a pen", "buy pen")
        );
        HabitCardScorer.HabitScoreResult twoResult = scorer.score(new HabitScoreInput(twoSentenceHits));
        assertEquals(1, twoResult.actionCards().size());
        assertEquals(2, twoResult.topHabit().getErrorCount());
        assertEquals(2, twoResult.topHabit().getExamples().size());
        // s1 取 ARTICLE_A_AN(2.0*0.9=1.80) + s2 取 ARTICLE_FIRST_MENTION(2.0*0.65=1.30) = 3.10
        assertEquals(3.10, twoResult.topHabit().getScore(), 1e-6);
    }

    @Test
    void catchAllRuleLeafIsDiscountedRelativeToSpecificRuleLeaf() {
        PointDictionary dict = PointDictionary.loadFromClasspath("knowledge/point-dictionary-v1.json");
        HabitCardScorer scorer = new HabitCardScorer(dict);

        // 复现 jerrick #42：6 条 STRUCTURE_OTHER（兜底）vs 4 条具体冠词规则（ARTICLE_FIRST_MENTION）
        List<HabitScoreInput.ErrorHit> hits = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            hits.add(hit("STRUCTURE_OTHER", "BASIC", "old phrasing → better phrasing", "better phrasing", "old phrasing."));
        }
        for (int i = 0; i < 4; i++) {
            hits.add(hit("ARTICLE_FIRST_MENTION", "BASIC", "need plan → need a plan", "need a plan", "I need plan."));
        }

        HabitCardScorer.HabitScoreResult result = scorer.score(new HabitScoreInput(hits));

        // 4 条 ARTICLE_FIRST_MENTION = 4 * 1.30 = 5.20 > 6 条 STRUCTURE_OTHER = 6 * 1.30 * 0.60 = 4.68
        assertEquals("FAM_ARTICLE", result.actionCards().get(0).getHabitKey());
        assertEquals("FAM_STRUCTURE", result.actionCards().get(1).getHabitKey());
    }

    @Test
    void collocationBackfillsBeforeLexicalWhenSlotsRemainAndAvoidsPrepositionCollision() {
        PointDictionary dict = PointDictionary.loadFromClasspath("knowledge/point-dictionary-v1.json");
        HabitCardScorer scorer = new HabitCardScorer(dict);

        // 复现 shell #145：6 条 COLLOCATION + 2 条 LEXICAL_GAP（无其他规则卡）
        List<HabitScoreInput.ErrorHit> hits = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            hits.add(hit("COLLOCATION", "NATURAL", "make homework → do homework", "do homework", "I make homework."));
        }
        for (int i = 0; i < 2; i++) {
            hits.add(hit("LEXICAL_GAP", "NATURAL", "be like → seem like", "seem like", "It is be like that."));
        }
        // PREP_FIXED 即使很多也绝不进榜
        for (int i = 0; i < 5; i++) {
            hits.add(hit("PREP_FIXED", "BASIC", "depend of → depend on", "depend on", "It depends of you."));
        }

        HabitCardScorer.HabitScoreResult result = scorer.score(new HabitScoreInput(hits));

        assertEquals(2, result.actionCards().size());
        assertEquals("COLLOCATION", result.actionCards().get(0).getHabitKey());
        assertEquals("COLLOCATION", result.actionCards().get(0).getPointId());
        assertEquals("LEXICAL", result.actionCards().get(1).getHabitKey());
        assertTrue(result.actionCards().stream().noneMatch(c -> "PREP_FIXED".equals(c.getPointId())));

        // PREPOSITION_OTHER 也属 rare 仅分类不占 Top，因此不会生成 FAM_PREPOSITION 卡片，也不会阻止 COLLOCATION 补位
        assertEquals(CardPolicy.RARE, dict.require("PREPOSITION_OTHER").cardPolicy());
        List<HabitScoreInput.ErrorHit> withPrepOther = new ArrayList<>(hits);
        withPrepOther.add(hit("PREPOSITION_OTHER", "BASIC", "in night → at night", "at night", "I work in night."));
        withPrepOther.add(hit("PREPOSITION_OTHER", "BASIC", "on morning → in the morning", "in the morning", "I run on morning."));
        HabitCardScorer.HabitScoreResult collisionChecked = scorer.score(new HabitScoreInput(withPrepOther));
        assertTrue(collisionChecked.actionCards().stream().noneMatch(c -> "FAM_PREPOSITION".equals(c.getHabitKey())));
        assertTrue(collisionChecked.actionCards().stream().anyMatch(c -> "COLLOCATION".equals(c.getHabitKey())));
    }

    @Test
    void unknownAndUnclassifiedNeverEnterActionCardsAndMapToUnclassifiedFamily() {
        PointDictionary dict = PointDictionary.loadFromClasspath("knowledge/point-dictionary-v1.json");
        HabitCardScorer scorer = new HabitCardScorer(dict);

        List<HabitScoreInput.ErrorHit> hits = List.of(
                hit("NOT_A_POINT", "BASIC", "a → b", "b", "Sentence one."),
                hit("UNCLASSIFIED", "STYLE", "c → d", "d", "Sentence two.")
        );

        HabitCardScorer.HabitScoreResult result = scorer.score(new HabitScoreInput(hits));

        assertTrue(result.actionCards().isEmpty());
        assertEquals(1, result.familyDistribution().size());
        assertEquals("FAM_UNCLASSIFIED", result.familyDistribution().get(0).getFamilyId());
        assertEquals(2, result.familyDistribution().get(0).getCount());
    }

    private static int sequence = 0;

    private static HabitScoreInput.ErrorHit hit(
            String pointId, String errorLevel, String errorPoint, String suggestion, String originalSentence) {
        return new HabitScoreInput.ErrorHit(
                pointId, "s" + (sequence++), originalSentence, errorPoint, suggestion, errorLevel);
    }

    private static HabitScoreInput.ErrorHit hitWithSentence(
            String sentenceId, String pointId, String errorLevel, String errorPoint, String suggestion, String originalSentence) {
        return new HabitScoreInput.ErrorHit(
                pointId, sentenceId, originalSentence, errorPoint, suggestion, errorLevel);
    }
}
