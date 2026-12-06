package com.khankiddo.learning.knowledge;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PointDictionaryTest {

    @Test
    void loadsAndResolvesFeelEdAdjAsBasicGrammar() {
        PointDictionary dict = PointDictionary.loadFromClasspath("knowledge/point-dictionary-v1.json");
        PointDefinition p = dict.require("FEEL_ED_ADJ");
        assertEquals("FAM_WORD_FORM", p.familyId());
        assertEquals(PointChannel.RULE, p.channel());
        assertEquals(CardKind.GRAMMAR, p.cardKind());
        assertEquals("WORD_FORM", p.scoreProfile());
        assertEquals("BASIC", p.errorLevel());
        assertTrue(p.isModelSelectable());
        assertTrue(p.isMemoryTrackable());
        assertFalse(p.isExpressionCardEligible());
    }

    @Test
    void unknownFallsBackToUnclassified() {
        PointDictionary dict = PointDictionary.loadFromClasspath("knowledge/point-dictionary-v1.json");
        PointDefinition p = dict.resolveOrFallback("NOT_A_REAL_POINT");
        assertEquals("UNCLASSIFIED", p.pointId());
        assertEquals("FAM_UNCLASSIFIED", p.familyId());
        assertEquals(CardPolicy.RARE, p.cardPolicy());
        assertEquals("UNKNOWN", p.scoreProfile());
        assertFalse(p.isModelSelectable());
        assertFalse(p.isMemoryTrackable());
        assertFalse(p.isExpressionCardEligible());
    }

    @Test
    void separatesModelSelectableFromAllPoints() {
        PointDictionary dict = PointDictionary.loadFromClasspath("knowledge/point-dictionary-v1.json");
        assertEquals(39, dict.allPointIds().size());
        assertEquals(38, dict.modelSelectablePointIds().size());
        assertTrue(dict.allPointIds().contains("UNCLASSIFIED"));
        assertFalse(dict.modelSelectablePointIds().contains("UNCLASSIFIED"));
        assertFalse(dict.isModelSelectable("UNCLASSIFIED"));
        assertTrue(dict.isModelSelectable("PAST_SIMPLE_DONE"));
    }

    @Test
    void expressionCardEligibleOnlyOnCollocationAndLexicalGap() {
        PointDictionary dict = PointDictionary.loadFromClasspath("knowledge/point-dictionary-v1.json");
        List<String> eligible = dict.pointsById().values().stream()
                .filter(PointDefinition::isExpressionCardEligible)
                .map(PointDefinition::pointId)
                .toList();
        assertEquals(Set.of("COLLOCATION", "LEXICAL_GAP"), Set.copyOf(eligible));
    }

    @Test
    void memoryTrackableExcludesOtherCollocationLexicalLooseAndUnclassified() {
        PointDictionary dict = PointDictionary.loadFromClasspath("knowledge/point-dictionary-v1.json");
        Set<String> expectedNonTrackable = Set.of(
                "FLUENCY_OTHER",
                "ARTICLE_OTHER",
                "NOUN_NUMBER_OTHER",
                "AGREEMENT_OTHER",
                "TENSE_OTHER",
                "VERB_PATTERN_OTHER",
                "PREPOSITION_OTHER",
                "WORD_FORM_OTHER",
                "STRUCTURE_OTHER",
                "PRONOUN_OTHER",
                "COLLOCATION",
                "LEXICAL_GAP",
                "SENTENCE_LOOSE_AND",
                "UNCLASSIFIED"
        );
        for (String pointId : expectedNonTrackable) {
            assertFalse(dict.require(pointId).isMemoryTrackable(), pointId + " should not be memoryTrackable");
        }
        for (String trackableId : List.of("PAST_SIMPLE_DONE", "FEEL_ED_ADJ", "FLUENCY_INCOMPLETE", "FLUENCY_REDUNDANCY")) {
            assertTrue(dict.require(trackableId).isMemoryTrackable(), trackableId + " should be memoryTrackable");
        }
    }

    @Test
    void catchAllScoreProfilesMatchTheirFamilyAndPrepositionOtherIsRare() {
        PointDictionary dict = PointDictionary.loadFromClasspath("knowledge/point-dictionary-v1.json");
        assertEquals("ARTICLE", dict.require("ARTICLE_OTHER").scoreProfile());
        assertEquals("PLURAL", dict.require("NOUN_NUMBER_OTHER").scoreProfile());
        assertEquals("AGREEMENT", dict.require("AGREEMENT_OTHER").scoreProfile());
        assertEquals("TENSE", dict.require("TENSE_OTHER").scoreProfile());
        assertEquals("PREPOSITION", dict.require("PREPOSITION_OTHER").scoreProfile());
        assertEquals("WORD_FORM", dict.require("WORD_FORM_OTHER").scoreProfile());
        assertEquals("PRONOUN", dict.require("PRONOUN_OTHER").scoreProfile());
        assertEquals("FLUENCY", dict.require("FLUENCY_OTHER").scoreProfile());
        assertEquals(CardPolicy.RARE, dict.require("PREPOSITION_OTHER").cardPolicy());
    }

    @Test
    void everyFamilyOtherPointIdResolves() {
        PointDictionary dict = PointDictionary.loadFromClasspath("knowledge/point-dictionary-v1.json");
        dict.familiesById().values().forEach(family -> {
            PointDefinition other = dict.require(family.otherPointId());
            assertEquals(family.familyId(), other.familyId());
        });
    }
}
