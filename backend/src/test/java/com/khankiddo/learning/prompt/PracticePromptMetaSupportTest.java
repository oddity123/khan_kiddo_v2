package com.khankiddo.learning.prompt;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class PracticePromptMetaSupportTest {

    @Test
    void formatsMinimalMarkerWhenIdsAbsent() {
        String marker = PracticePromptMetaSupport.formatMarker(PracticePromptMeta.minimal());

        assertThat(marker).isEqualTo("[KK_META v1 {\"type\":\"practice_prompt\"}]");
        assertThat(PracticePromptMetaSupport.containsMetaMarker("preamble\n" + marker)).isTrue();
    }

    @Test
    void roundTripsIdsAndIgnoresBrokenMarker() {
        String marker = PracticePromptMetaSupport.formatMarker(new PracticePromptMeta(
                "ignored",
                List.of(1L, 2L),
                List.of("card-1"),
                List.of("FAM_TENSE")));

        Optional<PracticePromptMeta> parsed = PracticePromptMetaSupport.parseMeta("hello " + marker + " tail");

        assertThat(parsed).isPresent();
        assertThat(parsed.get().type()).isEqualTo("practice_prompt");
        assertThat(parsed.get().memoryIds()).containsExactly(1L, 2L);
        assertThat(parsed.get().cardIds()).containsExactly("card-1");
        assertThat(parsed.get().pointIds()).containsExactly("FAM_TENSE");

        assertThat(PracticePromptMetaSupport.parseMeta("[KK_META v1 {not-json}]")).isEmpty();
        assertThat(PracticePromptMetaSupport.parseMeta("[KK_META v1 {\"type\":\"other\"}]")).isEmpty();
        assertThat(PracticePromptMetaSupport.parseMeta("no marker here")).isEmpty();
    }
}
