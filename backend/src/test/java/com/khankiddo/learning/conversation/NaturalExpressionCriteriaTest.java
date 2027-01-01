package com.khankiddo.learning.conversation;

import com.khankiddo.learning.knowledge.PointDictionary;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NaturalExpressionCriteriaTest {

    private static NaturalExpressionCriteria criteria;

    @BeforeAll
    static void setUp() {
        PointDictionary dictionary = PointDictionary.loadFromClasspath("knowledge/point-dictionary-v1.json");
        criteria = new NaturalExpressionCriteria(dictionary);
    }

    @Test
    void acceptsNaturalWithSubstantiveSuggestionOrUsablePoint() {
        assertTrue(criteria.isEligible(
                "COLLOCATION",
                "I do a role-play every week.",
                "I do role-plays every week.",
                "do a role-play → do role-plays（固定搭配）"));
        assertTrue(criteria.isEligible(
                "LEXICAL_GAP",
                "I saw a big house.",
                "I saw a big house.",
                "big house → mansion（换词）"));
    }

    @Test
    void rejectsIneligiblePointsAndNonSubstantiveChanges() {
        assertFalse(criteria.isEligible(null, "a", "b", "a → b"));
        assertFalse(criteria.isEligible("  ", "a", "b", "a → b"));
        assertFalse(criteria.isEligible("PLURAL_COUNTABLE", "two apple", "two apples", "apple → apples"));
        assertFalse(criteria.isEligible("SENTENCE_LOOSE_AND", "I went and I ate.", "I went, then I ate.", "and I → , then I"));
        assertFalse(criteria.isEligible("LEXICAL_GAP", "i like tea.", "I like tea.", null));
    }
}
