package com.khankiddo.learning.conversation;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.khankiddo.learning.ai.conversation.model.ConversationMessageDto;
import com.khankiddo.learning.config.ConversationAnalysisProperties;
import com.khankiddo.learning.llm.LlmChatModelFactory;
import com.khankiddo.learning.llm.StructuredLlmInvoker;
import com.khankiddo.learning.llm.StructuredOutputContract;
import com.khankiddo.learning.llm.StructuredOutputNegotiator;
import com.khankiddo.learning.prompt.PromptLoader;
import com.khankiddo.learning.util.SchemaLoader;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserSentenceMergeClientTest {

    @Mock
    private LlmChatModelFactory chatModelFactory;

    @Mock
    private PromptLoader promptLoader;

    @Mock
    private ChatModel chatModel;

    private ConversationAnalysisProperties properties;
    private UserSentenceMergeClient client;

    @BeforeEach
    void setUp() {
        properties = new ConversationAnalysisProperties();
        StructuredLlmInvoker invoker = new StructuredLlmInvoker(
                chatModelFactory, new StructuredOutputNegotiator(new SchemaLoader()), new ObjectMapper());
        client = new UserSentenceMergeClient(
                invoker,
                promptLoader,
                properties,
                new UtteranceRouter());
    }

    @Test
    void noMultiSentenceClusterSkipsLlm() {
        List<String> sentences = List.of("Hello there.", "Another sentence here.");
        List<ConversationMessageDto> messages = List.of(
                user("Hello there."),
                assistant("x".repeat(40)),
                user("Another sentence here."));

        List<String> merged = client.merge(messages, sentences, null);

        assertThat(merged).containsExactlyElementsOf(sentences);
        verify(chatModelFactory, never()).chat(any(), eq(StructuredOutputContract.USER_SENTENCE_MERGE));
    }

    @Test
    void disabledSkipsLlm() {
        properties.setSentenceMergeEnabled(false);
        List<String> sentences = List.of("We are going to", "visit the local market.");

        List<String> merged = client.merge(continuingPair(), sentences, null);

        assertThat(merged).containsExactlyElementsOf(sentences);
        verify(chatModelFactory, never()).chat(any(), eq(StructuredOutputContract.USER_SENTENCE_MERGE));
    }

    @Test
    void mergesShortInterjectionAndDropsIsolatedPeriodBeforeLowercase() {
        stubPrompt();
        when(chatModelFactory.chat(any(), eq(StructuredOutputContract.USER_SENTENCE_MERGE))).thenReturn(chatModel);
        when(chatModel.chat(any(ChatRequest.class))).thenReturn(jsonResponse("""
                {"groups":[[0,1],[3,4]]}
                """));

        List<ConversationMessageDto> messages = List.of(
                user("We are going to"),
                assistant("Go ahead!"),
                user("visit the local market."),
                assistant("x".repeat(40)),
                user("See you later."),
                assistant("x".repeat(40)),
                user("I missed the local food."),
                user("forever."));
        List<String> sentences = List.of(
                "We are going to",
                "visit the local market.",
                "See you later.",
                "I missed the local food.",
                "forever.");

        List<String> merged = client.merge(messages, sentences, null);

        assertThat(merged).containsExactly(
                "We are going to visit the local market.",
                "See you later.",
                "I missed the local food forever.");
        ArgumentCaptor<ChatRequest> captor = ArgumentCaptor.forClass(ChatRequest.class);
        verify(chatModel).chat(captor.capture());
        String prompt = ((UserMessage) captor.getValue().messages().get(1)).singleText();
        assertThat(prompt).contains("[U0] We are going to");
        assertThat(prompt).contains("[AI-short] Go ahead!");
        assertThat(prompt).contains("[U1] visit the local market.");
        assertThat(prompt).contains("[U3] I missed the local food.");
        assertThat(prompt).contains("[U4] forever.");
        assertThat(prompt).doesNotContain("See you later.");
        assertThat(prompt).doesNotContain("[U2]");
    }

    @Test
    void emptyAssistantRendersAsBareAiShort() {
        stubPrompt();
        when(chatModelFactory.chat(any(), eq(StructuredOutputContract.USER_SENTENCE_MERGE))).thenReturn(chatModel);
        when(chatModel.chat(any(ChatRequest.class))).thenReturn(jsonResponse("""
                {"groups":[[0],[1]]}
                """));
        List<String> sentences = List.of("We are going to", "visit the local market.");

        client.merge(List.of(
                user("We are going to"),
                assistant(""),
                user("visit the local market.")), sentences, null);

        ArgumentCaptor<ChatRequest> captor = ArgumentCaptor.forClass(ChatRequest.class);
        verify(chatModel).chat(captor.capture());
        String prompt = ((UserMessage) captor.getValue().messages().get(1)).singleText();
        assertThat(prompt).contains("[AI-short]\n[U1] visit the local market.");
    }

    @Test
    void keepsEllipsisAbbreviationAndLowercaseContinuation() {
        stubPrompt();
        when(chatModelFactory.chat(any(), eq(StructuredOutputContract.USER_SENTENCE_MERGE))).thenReturn(chatModel);
        when(chatModel.chat(any(ChatRequest.class))).thenReturn(jsonResponse("""
                {"groups":[[0,1],[2,3],[4,5]]}
                """));
        List<String> sentences = List.of(
                "Wait...",
                "maybe tomorrow.",
                "Ask Mr.",
                "smith tomorrow.",
                "I missed the local food.",
                "forever.");
        List<ConversationMessageDto> messages = sentences.stream().map(UserSentenceMergeClientTest::user).toList();

        List<String> merged = client.merge(messages, sentences, null);

        assertThat(merged).containsExactly(
                "Wait... maybe tomorrow.",
                "Ask Mr. smith tomorrow.",
                "I missed the local food forever.");
    }

    @Test
    void invalidGroupsFallBackToOriginalSentences() {
        stubPrompt();
        List<String> sentences = List.of("alpha one", "alpha two", "beta one", "beta two");
        List<ConversationMessageDto> messages = List.of(
                user("alpha one"),
                user("alpha two"),
                assistant("x".repeat(40)),
                user("beta one"),
                user("beta two"));
        assertFallsBack(messages, sentences, "{\"groups\":[[1,2],[0],[3]]}");
        assertFallsBack(messages, sentences, "{\"groups\":[[1,0],[2],[3]]}");
        assertFallsBack(messages, sentences, "{\"groups\":[[0]]}");
        assertFallsBack(messages, sentences, "{\"groups\":[[0,1],[1],[2],[3]]}");
    }

    @Test
    void llmFailureFallsBackToOriginalSentences() {
        stubPrompt();
        when(chatModelFactory.chat(any(), eq(StructuredOutputContract.USER_SENTENCE_MERGE))).thenReturn(chatModel);
        when(chatModel.chat(any(ChatRequest.class))).thenThrow(new RuntimeException("timeout"));
        List<String> sentences = List.of("We are going to", "visit the local market.");

        List<String> merged = client.merge(continuingPair(), sentences, null);

        assertThat(merged).containsExactlyElementsOf(sentences);
    }

    @Test
    void packsClustersWhenCandidateSentencesExceedTheLimit() {
        stubPrompt();
        when(chatModelFactory.chat(any(), eq(StructuredOutputContract.USER_SENTENCE_MERGE))).thenReturn(chatModel);
        when(chatModel.chat(any(ChatRequest.class))).thenAnswer(invocation -> {
            String prompt = userText(invocation.getArgument(0));
            if (prompt.contains("[U0]") && !prompt.contains("[U60]")) {
                return jsonResponse(groupsJson(0, 60, new int[]{0, 1}));
            }
            if (prompt.contains("[U60]")) {
                return jsonResponse(groupsJson(60, 90, new int[]{60, 61}));
            }
            throw new AssertionError(prompt);
        });
        List<ConversationMessageDto> messages = new ArrayList<>();
        List<String> sentences = new ArrayList<>();
        for (int cluster = 0; cluster < 3; cluster++) {
            if (cluster > 0) {
                messages.add(assistant("x".repeat(40)));
            }
            for (int i = 0; i < 30; i++) {
                String text = "c" + cluster + "s" + i;
                messages.add(user(text));
                sentences.add(text);
            }
        }

        List<String> merged = client.merge(messages, sentences, null);

        verify(chatModel, times(2)).chat(any(ChatRequest.class));
        assertThat(merged).hasSize(88);
        assertThat(merged.get(0)).isEqualTo("c0s0 c0s1");
        assertThat(merged).contains("c1s0", "c1s29");
        assertThat(merged).contains("c2s0 c2s1");
        assertThat(merged).doesNotContain("c0s0", "c2s0", "c2s1");
    }

    @Test
    void slidingWindowBreaksConflictingOverlapBoundaries() {
        stubPrompt();
        when(chatModelFactory.chat(any(), eq(StructuredOutputContract.USER_SENTENCE_MERGE))).thenReturn(chatModel);
        when(chatModel.chat(any(ChatRequest.class))).thenAnswer(invocation -> {
            String prompt = userText(invocation.getArgument(0));
            if (prompt.contains("[U0]") && !prompt.contains("[U60]")) {
                return jsonResponse(groupsJson(0, 60, new int[]{45, 46}));
            }
            if (prompt.contains("[U99]")) {
                return jsonResponse(groupsJson(40, 100, new int[]{70, 71}));
            }
            throw new AssertionError(prompt);
        });
        List<ConversationMessageDto> messages = new ArrayList<>();
        List<String> sentences = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            String text = "s" + i;
            messages.add(user(text));
            sentences.add(text);
        }

        List<String> merged = client.merge(messages, sentences, null);

        verify(chatModel, times(2)).chat(any(ChatRequest.class));
        assertThat(merged).hasSize(99);
        assertThat(merged.get(45)).isEqualTo("s45");
        assertThat(merged.get(46)).isEqualTo("s46");
        assertThat(merged.get(70)).isEqualTo("s70 s71");
        assertThat(merged).doesNotContain("s45 s46");
    }

    @Test
    void customMaxBelowSixtyLimitsEachCallAndStillAdvancesTheWindow() {
        properties.setSentenceMergeMaxSentencesPerCall(10);
        stubPrompt();
        when(chatModelFactory.chat(any(), eq(StructuredOutputContract.USER_SENTENCE_MERGE))).thenReturn(chatModel);
        List<Integer> callSizes = new ArrayList<>();
        when(chatModel.chat(any(ChatRequest.class))).thenAnswer(invocation -> {
            List<Integer> indexes = indexesIn(userText(invocation.getArgument(0)));
            callSizes.add(indexes.size());
            return jsonResponse(singletonGroups(indexes));
        });
        List<ConversationMessageDto> messages = new ArrayList<>();
        List<String> sentences = new ArrayList<>();
        for (int i = 0; i < 25; i++) {
            String text = "s" + i;
            messages.add(user(text));
            sentences.add(text);
        }

        List<String> merged = client.merge(messages, sentences, null);

        assertThat(callSizes).containsExactly(10, 10, 10, 4);
        assertThat(callSizes).allMatch(size -> size <= 10);
        assertThat(merged).containsExactlyElementsOf(sentences);
    }

    private void assertFallsBack(
            List<ConversationMessageDto> messages,
            List<String> sentences,
            String json) {
        when(chatModelFactory.chat(any(), eq(StructuredOutputContract.USER_SENTENCE_MERGE))).thenReturn(chatModel);
        when(chatModel.chat(any(ChatRequest.class))).thenReturn(jsonResponse(json));

        assertThat(client.merge(messages, sentences, null)).containsExactlyElementsOf(sentences);
    }

    private void stubPrompt() {
        when(promptLoader.getSystemPromptUserSentenceMerge()).thenReturn("system");
        when(promptLoader.getUserSentenceMergeTemplate()).thenReturn("Clusters:\n{clusters}");
        when(promptLoader.fillTemplate(any(), any(), any())).thenAnswer(invocation -> {
            String template = invocation.getArgument(0);
            String placeholder = invocation.getArgument(1);
            String value = invocation.getArgument(2);
            return template.replace("{" + placeholder + "}", value);
        });
    }

    private static ChatResponse jsonResponse(String json) {
        return ChatResponse.builder().aiMessage(AiMessage.from(json)).build();
    }

    private static String userText(ChatRequest request) {
        return ((UserMessage) request.messages().get(1)).singleText();
    }

    private static List<Integer> indexesIn(String prompt) {
        Matcher matcher = Pattern.compile("\\[U(\\d+)]").matcher(prompt);
        List<Integer> indexes = new ArrayList<>();
        while (matcher.find()) {
            indexes.add(Integer.parseInt(matcher.group(1)));
        }
        return indexes;
    }

    private static String singletonGroups(List<Integer> indexes) {
        StringBuilder sb = new StringBuilder("{\"groups\":[");
        for (int i = 0; i < indexes.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append('[').append(indexes.get(i)).append(']');
        }
        sb.append("]}");
        return sb.toString();
    }

    private static String groupsJson(int start, int endExclusive, int[]... merges) {
        boolean[] joined = new boolean[Math.max(0, endExclusive - start - 1)];
        for (int[] merge : merges) {
            for (int i = 1; i < merge.length; i++) {
                int local = merge[i - 1] - start;
                if (local >= 0 && local < joined.length) {
                    joined[local] = true;
                }
            }
        }
        StringBuilder sb = new StringBuilder("{\"groups\":[");
        boolean first = true;
        for (int i = start; i < endExclusive; ) {
            int end = i;
            while (end + 1 < endExclusive && joined[end - start]) {
                end++;
            }
            if (!first) {
                sb.append(',');
            }
            first = false;
            sb.append('[');
            for (int k = i; k <= end; k++) {
                if (k > i) {
                    sb.append(',');
                }
                sb.append(k);
            }
            sb.append(']');
            i = end + 1;
        }
        sb.append("]}");
        return sb.toString();
    }

    private static List<ConversationMessageDto> continuingPair() {
        return List.of(user("We are going to"), user("visit the local market."));
    }

    private static ConversationMessageDto user(String content) {
        return ConversationMessageDto.builder().role("user").content(content).build();
    }

    private static ConversationMessageDto assistant(String content) {
        return ConversationMessageDto.builder().role("assistant").content(content).build();
    }
}
