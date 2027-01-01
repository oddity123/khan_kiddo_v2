package com.khankiddo.learning.prompt;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PromptLoaderTest {

    @Test
    void loadsPromptsFromCacheOnRepeatedCalls() {
        PromptLoader loader = new PromptLoader();

        String first = loader.getSystemPromptConversationAnalysis();
        String second = loader.getSystemPromptConversationAnalysis();

        assertThat(first).isNotBlank();
        assertThat(second).isSameAs(first);

        String mergeFirst = loader.getSystemPromptUserSentenceMerge();
        String mergeSecond = loader.getSystemPromptUserSentenceMerge();
        assertThat(mergeFirst).isNotBlank();
        assertThat(mergeSecond).isSameAs(mergeFirst);
    }

    @Test
    void fillTemplateReplacesPlaceholder() {
        PromptLoader loader = new PromptLoader();
        assertThat(loader.fillTemplate("Hello {name}!", "name", "Khan Kiddo"))
                .isEqualTo("Hello Khan Kiddo!");
    }
}
