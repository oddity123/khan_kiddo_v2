package com.khankiddo.learning.memory;

import com.khankiddo.learning.memory.assessment.ConversationTranscriptSupport;
import com.khankiddo.learning.prompt.PracticePromptMeta;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConversationTranscriptSupportTest {

    @Test
    void stripsInjectedCoachPromptTurnAndKeepsLearnerSpeech() {
        String raw = """
                User: # Spoken English Warm-up Coach
                # Review Material
                ## Phase 1 — Recap
                Yesterday I went to the store.

                Assistant: 请先开启语音练习，开麦后我们开始。

                User: Last weekend I went to a bookstore with my cousin.

                Assistant: Nice! What did you buy?
                """;

        String cleaned = ConversationTranscriptSupport.extractCleanTranscript(raw, 8000);
        assertFalse(cleaned.contains("Spoken English Warm-up Coach"));
        assertTrue(cleaned.contains("User: Last weekend I went to a bookstore with my cousin."));

        List<String> utterances = ConversationTranscriptSupport.extractCleanUserUtterances(raw);
        assertEquals(1, utterances.size());
        assertEquals("Last weekend I went to a bookstore with my cousin.", utterances.get(0));

        // 注入指令中的示范句不得通过落盘校验
        assertFalse(ConversationTranscriptSupport.isQuoteGroundedInUserSpeech(
                "Yesterday I went to the store.", utterances));
        assertTrue(ConversationTranscriptSupport.isQuoteGroundedInUserSpeech(
                "Last weekend I went to a bookstore", utterances));

        // 校验优化后新版 Warm-up 模板也能被正确识别并剔除
        String warmupRaw = """
                User: # Spoken English Warm-up Coach
                # Review Material
                ## Phase 1 — Warm-up
                Target (SECRET — do NOT say before they try): be true to yourself

                Assistant: 请先开启语音练习，开麦后我们开始。

                User: I always try to be true to myself.
                """;
        List<String> warmupUtterances = ConversationTranscriptSupport.extractCleanUserUtterances(warmupRaw);
        assertEquals(1, warmupUtterances.size());
        assertEquals("I always try to be true to myself.", warmupUtterances.get(0));
    }

    @Test
    void parsesMarkdownSpeakerLabelsAndCase() {
        String raw = """
                  **User:** I went to the store.
                **Assistant:**  What did you buy?
                user: A book.
                """;

        List<ConversationTranscriptSupport.Turn> turns = ConversationTranscriptSupport.parseTurns(raw);

        assertEquals(3, turns.size());
        assertEquals("User", turns.get(0).speaker());
        assertEquals("I went to the store.", turns.get(0).text());
        assertEquals("Assistant", turns.get(1).speaker());
        assertEquals("What did you buy?", turns.get(1).text());
        assertEquals("User", turns.get(2).speaker());
        assertTrue(ConversationTranscriptSupport.hasExplicitSpeakerLabels(raw));
    }

    @Test
    void unlabeledTextIsNotExplicitAndPracticePartnerIsStripped() {
        assertFalse(ConversationTranscriptSupport.hasExplicitSpeakerLabels(
                "Yesterday I went to the park and talked for a while."));
        assertFalse(ConversationTranscriptSupport.hasExplicitSpeakerLabels("""
                User: only the learner spoke
                User: still no assistant
                """));

        String raw = """
                User: # Spoken English Practice Partner
                Ask me about my day.

                Assistant: Ready when you are.

                User: I cooked dinner.
                """;
        List<String> utterances = ConversationTranscriptSupport.extractCleanUserUtterances(raw);
        assertEquals(List.of("I cooked dinner."), utterances);
    }

    @Test
    void extractsPromptMetaFromMarker() {
        String raw = """
                User: # Spoken English Practice Partner
                [KK_META v1 {"type":"practice_prompt","memoryIds":[3],"pointIds":["PAST_SIMPLE_DONE"]}]

                Assistant: Let's start.

                User: Yesterday I go to school.
                """;

        Optional<PracticePromptMeta> meta = ConversationTranscriptSupport.extractPromptMeta(raw);
        assertTrue(meta.isPresent());
        assertEquals(List.of(3L), meta.get().memoryIds());
        assertEquals(List.of("PAST_SIMPLE_DONE"), meta.get().pointIds());
        assertTrue(ConversationTranscriptSupport.isInjectedCoachPromptTurn(
                ConversationTranscriptSupport.parseTurns(raw).get(0)));
    }

    @Test
    void assistantQuotingMetaMarkerIsKept() {
        String raw = """
                User: What does that tag mean?
                Assistant: The line [KK_META v1 {"type":"practice_prompt"}] is a machine tag.
                """;

        List<ConversationTranscriptSupport.Turn> turns = ConversationTranscriptSupport.parseTurns(raw);
        assertFalse(ConversationTranscriptSupport.isInjectedCoachPromptTurn(turns.get(1)));
        assertEquals(1, ConversationTranscriptSupport.extractCleanUserUtterances(raw).size());
        String cleaned = ConversationTranscriptSupport.extractCleanTranscript(raw, 8000);
        assertTrue(cleaned.contains("[KK_META v1"));
    }
}
