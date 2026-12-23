package com.khankiddo.learning.reading;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.khankiddo.learning.config.LlmModelProperties;
import com.khankiddo.learning.config.ReadingProperties;
import com.khankiddo.learning.llm.LlmChatModelFactory;
import com.khankiddo.learning.llm.LlmModelCatalog;
import com.khankiddo.learning.llm.ResolvedLlmModel;
import com.khankiddo.learning.prompt.PromptLoader;
import com.khankiddo.learning.reading.dto.ReadingLookupRequest;
import com.khankiddo.learning.reading.dto.ReadingLookupResponse;
import com.khankiddo.learning.reading.lookup.ReadingLookupClient;
import com.khankiddo.learning.reading.lookup.ReadingLookupMode;
import com.khankiddo.learning.reading.lookup.ReadingLookupOutputPolicy;
import com.khankiddo.learning.reading.lookup.ReadingLookupService;
import com.khankiddo.learning.util.SchemaLoader;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReadingLookupServiceTest {

    @Mock
    private LlmChatModelFactory chatModelFactory;
    @Mock
    private LlmModelCatalog modelCatalog;
    @Mock
    private ChatModel chatModel;

    private ReadingLookupService service;

    @BeforeEach
    void setUp() {
        ReadingLookupClient client = new ReadingLookupClient(
                chatModelFactory,
                new PromptLoader(),
                new ObjectMapper(),
                new ReadingLookupOutputPolicy(new SchemaLoader()));
        service = new ReadingLookupService(client, modelCatalog, new ReadingProperties());

        ResolvedLlmModel model = ResolvedLlmModel.builder()
                .id("doubao-seed")
                .provider("doubao")
                .config(new LlmModelProperties.ModelConfig())
                .build();
        when(modelCatalog.resolveOrDefault(any())).thenReturn(model);
    }

    @Test
    void lookupWord_returnsStructuredResultAndCachesRepeatQuery() {
        when(chatModelFactory.chatForReadingLookup(any(), eq(ReadingLookupMode.WORD))).thenReturn(chatModel);
        when(chatModel.chat(any(ChatRequest.class))).thenReturn(ChatResponse.builder()
                .aiMessage(AiMessage.from("""
                        {
                          "word": "smear",
                          "lemma": "smear",
                          "phonetic": "/smɪr/",
                          "senses": [{"partOfSpeech": "v.", "meaning": "涂抹；模糊延伸"}],
                          "contextMeaning": "此处指路灯倒影在湿漉漉的鹅卵石上晕开一片光影。",
                          "collocations": [{"phrase": "smear across", "meaning": "在……上晕开/抹开"}]
                        }
                        """))
                .build());

        ReadingLookupRequest req = new ReadingLookupRequest();
        req.setMode("word");
        req.setText("smear");
        req.setContextSentence("The streetlights smear across wet cobblestones.");

        ReadingLookupResponse first = service.lookup(req);
        ReadingLookupResponse second = service.lookup(req);

        assertThat(first.getWordResult()).isNotNull();
        assertThat(first.getWordResult().getSenses()).hasSize(1);
        assertThat(first.getWordResult().getContextMeaning()).contains("鹅卵石");
        assertThat(second).isEqualTo(first);
        verify(chatModel, times(1)).chat(any(ChatRequest.class));
    }

    @Test
    void lookupSentence_returnsTranslationPhrasesAndInsight() {
        when(chatModelFactory.chatForReadingLookup(any(), eq(ReadingLookupMode.SENTENCE))).thenReturn(chatModel);
        when(chatModel.chat(any(ChatRequest.class))).thenReturn(ChatResponse.builder()
                .aiMessage(AiMessage.from("""
                        {
                          "translation": "大多数人沿着熟悉的街道机械前行，任由无数细节悄悄溜走。",
                          "phrases": [
                            {"phrase": "on autopilot", "meaning": "处于自动驾驶般机械状态", "note": "口语常用来比喻习惯性动作"}
                          ],
                          "insight": "letting 分词短语作伴随状语，画面感很强。"
                        }
                        """))
                .build());

        ReadingLookupRequest req = new ReadingLookupRequest();
        req.setMode("sentence");
        req.setText("Most people move through familiar streets on autopilot.");
        req.setContextSentence("Most people move through familiar streets on autopilot.");

        ReadingLookupResponse resp = service.lookup(req);

        assertThat(resp.getSentenceResult()).isNotNull();
        assertThat(resp.getSentenceResult().getTranslation()).contains("机械前行");
        assertThat(resp.getSentenceResult().getPhrases()).hasSize(1);
        assertThat(resp.getSentenceResult().getInsight()).contains("伴随状语");
    }
}
