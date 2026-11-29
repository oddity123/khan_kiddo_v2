package com.khankiddo.learning.conversation;

import com.khankiddo.learning.ai.conversation.model.ConversationMessageDto;
import com.khankiddo.learning.conversation.UserSentenceMergeClusterer.Cluster;
import com.khankiddo.learning.conversation.UserSentenceMergeClusterer.Plan;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class UserSentenceMergeClustererTest {

    private static final int SHORT_ASSISTANT_MAX = 40;

    private final UtteranceRouter router = new UtteranceRouter();

    @Test
    void longAssistantHardBreaksAndSingleClustersAreDropped() {
        Plan plan = cluster(List.of(
                user("We are going to"),
                assistant("x".repeat(SHORT_ASSISTANT_MAX)),
                user("visit the local market.")));

        assertThat(plan.sentences()).containsExactly("We are going to", "visit the local market.");
        assertThat(plan.candidates()).isEmpty();
    }

    @Test
    void shortAssistantStaysInsideAMultiSentenceCluster() {
        Plan plan = cluster(List.of(
                user("We are going to"),
                assistant("Go ahead!"),
                user("visit the local market.")));

        assertThat(plan.candidates()).hasSize(1);
        Cluster cluster = plan.candidates().get(0);
        assertThat(cluster.sentences()).extracting(sentence -> sentence.text())
                .containsExactly("We are going to", "visit the local market.");
        assertThat(cluster.sentences()).extracting(sentence -> sentence.index()).containsExactly(0, 1);
        assertThat(cluster.shortAssistantGaps()).containsExactly(List.of("Go ahead!"));
    }

    @Test
    void assistantJustUnderTheLimitDoesNotBreak() {
        String almostLong = "y".repeat(SHORT_ASSISTANT_MAX - 1);
        Plan plan = cluster(List.of(
                user("We are going to"),
                assistant(almostLong),
                user("visit the local market.")));

        assertThat(plan.candidates()).hasSize(1);
        assertThat(plan.candidates().get(0).shortAssistantGaps()).containsExactly(List.of(almostLong));
    }

    @Test
    void chineseAndEnglishNeighborsHardBreak() {
        Plan plan = cluster(List.of(
                user("I want to go."),
                assistant("好"),
                user("我想去。")));

        assertThat(plan.sentences()).containsExactly("I want to go.", "我想去。");
        assertThat(plan.candidates()).isEmpty();
    }

    @Test
    void mixedLanguageInsideOneUserTurnHardBreaks() {
        String turn = "I want to go. 我想去。";
        Plan plan = cluster(List.of(user(turn)));

        assertThat(plan.sentences()).containsExactlyElementsOf(UserUtteranceSplitSupport.split(turn));
        assertThat(plan.candidates()).isEmpty();
    }

    @Test
    void emptyAssistantGapIsKeptForUnlabeledTurns() {
        Plan plan = cluster(List.of(
                user("We are going to"),
                assistant(""),
                user("visit the local market.")));

        assertThat(plan.candidates()).hasSize(1);
        assertThat(plan.candidates().get(0).shortAssistantGaps()).containsExactly(List.of(""));
    }

    @Test
    void nullAssistantContentIsAnEmptyGap() {
        Plan plan = cluster(List.of(
                user("We are going to"),
                ConversationMessageDto.builder().role("assistant").build(),
                user("visit the local market.")));

        assertThat(plan.candidates().get(0).shortAssistantGaps()).containsExactly(List.of(""));
    }

    @Test
    void multiSentenceUserTurnExpandsWithTheSameSplitter() {
        String turn = "I missed the local food. forever.";
        Plan plan = cluster(List.of(
                user(turn),
                assistant("ok"),
                user("today.")));

        List<String> expected = new ArrayList<>(UserUtteranceSplitSupport.split(turn));
        expected.add("today.");
        assertThat(plan.sentences()).containsExactlyElementsOf(expected);
        assertThat(plan.candidates()).hasSize(1);
        Cluster cluster = plan.candidates().get(0);
        assertThat(cluster.sentences()).extracting(sentence -> sentence.index()).containsExactly(0, 1, 2);
        assertThat(cluster.shortAssistantGaps()).containsExactly(List.of(), List.of("ok"));
    }

    @Test
    void shell191_thirtyNineCharAssistantStaysAndFortyBreaks() {
        Plan under = cluster(List.of(
                user("We are going to"),
                assistant("y".repeat(39)),
                user("visit the local market.")));
        assertThat(under.candidates()).hasSize(1);

        Plan atLimit = cluster(List.of(
                user("We are going to"),
                assistant("x".repeat(40)),
                user("visit the local market.")));
        assertThat(atLimit.sentences()).containsExactly("We are going to", "visit the local market.");
        assertThat(atLimit.candidates()).isEmpty();
    }

    @Test
    void shell191_twoConsecutiveShortAssistantsHardBreak() {
        Plan plan = cluster(List.of(
                user("Please repeat again"),
                assistant("ok"),
                assistant("mm"),
                user("the whole sentence.")));

        assertThat(plan.sentences()).containsExactly("Please repeat again", "the whole sentence.");
        assertThat(plan.candidates()).isEmpty();
    }

    @Test
    void shell191_explicitTerminalAndUppercaseNextHardBreaks() {
        Plan plan = cluster(List.of(
                user("Are you ready?"),
                user("Yes I am."),
                user("Wait!"),
                user("Go now."),
                user("Done。"),
                user("Next one."),
                user("Really？"),
                user("Sure."),
                user("Stop！"),
                user("Now go.")));

        assertThat(plan.sentences()).containsExactly(
                "Are you ready?",
                "Yes I am.",
                "Wait!",
                "Go now.",
                "Done。",
                "Next one.",
                "Really？",
                "Sure.",
                "Stop！",
                "Now go.");
        assertThat(plan.candidates()).isEmpty();
    }

    @Test
    void shell191_lowercaseContinuationAndEllipsisStayInCluster() {
        Plan food = cluster(List.of(
                user("I missed the local food."),
                user("forever.")));
        assertThat(food.candidates()).hasSize(1);
        assertThat(food.candidates().get(0).sentences()).extracting(sentence -> sentence.text())
                .containsExactly("I missed the local food.", "forever.");

        Plan unfinished = cluster(List.of(
                user("We are going to"),
                assistant("Go ahead!"),
                user("visit the local market.")));
        assertThat(unfinished.candidates()).hasSize(1);
        assertThat(unfinished.candidates().get(0).shortAssistantGaps()).containsExactly(List.of("Go ahead!"));

        Plan ellipsis = cluster(List.of(
                user("I think..."),
                user("Maybe tomorrow.")));
        assertThat(ellipsis.candidates()).hasSize(1);
        assertThat(ellipsis.candidates().get(0).sentences()).extracting(sentence -> sentence.text())
                .containsExactly("I think...", "Maybe tomorrow.");

        Plan apples = cluster(List.of(
                user("I like apples"),
                assistant("Go ahead!"),
                user("and oranges.")));
        assertThat(apples.candidates()).hasSize(1);
        assertThat(apples.candidates().get(0).sentences()).extracting(sentence -> sentence.text())
                .containsExactly("I like apples", "and oranges.");
    }

    @Test
    void shortAssistantWithQuestionOrQuotesHardBreaksCluster() {
        Plan asciiQuestion = cluster(List.of(
                user("They need more people"),
                assistant("Do you mean workers?"),
                user("yes, at the shop.")));
        assertThat(asciiQuestion.candidates()).isEmpty();

        Plan chineseQuestion = cluster(List.of(
                user("We are going to"),
                assistant("真的吗？"),
                user("visit the local market.")));
        assertThat(chineseQuestion.candidates()).isEmpty();

        Plan asciiQuotes = cluster(List.of(
                user("It is on its last legs"),
                assistant("Yeah, exactly. \"On its last legs.\" Good."),
                user("so we need a new one.")));
        assertThat(asciiQuotes.candidates()).isEmpty();

        Plan smartQuotes = cluster(List.of(
                user("I want to say"),
                assistant("Try “break a leg”."),
                user("before the show.")));
        assertThat(smartQuotes.candidates()).isEmpty();
    }

    @Test
    void abbreviationPeriodDoesNotHardBreakBeforeUppercase() {
        Plan plan = cluster(List.of(
                user("Ask Mr."),
                user("Smith tomorrow."),
                user("See e.g."),
                user("This pattern.")));

        assertThat(plan.candidates()).hasSize(2);
        assertThat(plan.candidates().get(0).sentences()).extracting(sentence -> sentence.text())
                .containsExactly("Ask Mr.", "Smith tomorrow.");
        assertThat(plan.candidates().get(1).sentences()).extracting(sentence -> sentence.text())
                .containsExactly("See e.g.", "This pattern.");
    }

    private Plan cluster(List<ConversationMessageDto> messages) {
        return UserSentenceMergeClusterer.cluster(messages, SHORT_ASSISTANT_MAX, router);
    }

    private static ConversationMessageDto user(String content) {
        return ConversationMessageDto.builder().role("user").content(content).build();
    }

    private static ConversationMessageDto assistant(String content) {
        return ConversationMessageDto.builder().role("assistant").content(content).build();
    }
}
