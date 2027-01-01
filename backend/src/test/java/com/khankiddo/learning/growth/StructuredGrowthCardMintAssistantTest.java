package com.khankiddo.learning.growth;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.khankiddo.learning.config.LlmModelProperties;
import com.khankiddo.learning.llm.LlmChatModelFactory;
import com.khankiddo.learning.llm.LlmModelCatalog;
import com.khankiddo.learning.llm.LlmTaskRoles;
import com.khankiddo.learning.llm.ResolvedLlmModel;
import com.khankiddo.learning.llm.StructuredLlmInvoker;
import com.khankiddo.learning.llm.StructuredOutputNegotiator;
import com.khankiddo.learning.util.SchemaLoader;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.SystemMessage;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StructuredGrowthCardMintAssistantTest {

    @Mock
    private LlmChatModelFactory chatModelFactory;

    @Mock
    private LlmModelCatalog modelCatalog;

    @Mock
    private ChatModel chatModel;

    private StructuredGrowthCardMintAssistant assistant;

    @BeforeEach
    void setUp() {
        StructuredLlmInvoker invoker = new StructuredLlmInvoker(
                chatModelFactory,
                new StructuredOutputNegotiator(new SchemaLoader()),
                new ObjectMapper());
        assistant = new StructuredGrowthCardMintAssistant(invoker, modelCatalog);
    }

    @Test
    void generate_routesViaGrowthCardMintTaskRoleAndParsesDraft() {
        ResolvedLlmModel model = doubao();
        when(modelCatalog.resolveForTask(LlmTaskRoles.GROWTH_CARD_MINT)).thenReturn(model);
        when(chatModelFactory.chat(eq(model), eq(StructuredGrowthCardMintAssistant.CONTRACT)))
                .thenReturn(chatModel);
        when(chatModel.chat(any(ChatRequest.class))).thenReturn(
                ChatResponse.builder()
                        .aiMessage(AiMessage.from("{\"front\":\"可数名词单数漏冠词\",\"back\":\"I need a pen.\"}"))
                        .build());

        GrowthCardDraft draft = assistant.generate("SYS_PROMPT", "USER_MATERIAL");

        assertThat(draft).isNotNull();
        assertThat(draft.getFront()).isEqualTo("可数名词单数漏冠词");
        assertThat(draft.getBack()).isEqualTo("I need a pen.");

        ArgumentCaptor<ChatRequest> captor = ArgumentCaptor.forClass(ChatRequest.class);
        verify(chatModel).chat(captor.capture());
        assertThat(((SystemMessage) captor.getValue().messages().get(0)).text()).isEqualTo("SYS_PROMPT");
        assertThat(((UserMessage) captor.getValue().messages().get(1)).singleText()).isEqualTo("USER_MATERIAL");
    }

    @Test
    void generate_deepseekInjectsGrowthCardSchemaIntoSystemPrompt() {
        ResolvedLlmModel model = deepseek();
        when(modelCatalog.resolveForTask(LlmTaskRoles.GROWTH_CARD_MINT)).thenReturn(model);
        when(chatModelFactory.chat(eq(model), eq(StructuredGrowthCardMintAssistant.CONTRACT)))
                .thenReturn(chatModel);
        when(chatModel.chat(any(ChatRequest.class))).thenReturn(
                ChatResponse.builder()
                        .aiMessage(AiMessage.from("```json\n{\"front\":\"Q\",\"back\":\"A\"}\n```"))
                        .build());

        GrowthCardDraft draft = assistant.generate("SYS_BASE", "USER_MATERIAL");

        assertThat(draft.getFront()).isEqualTo("Q");
        assertThat(draft.getBack()).isEqualTo("A");

        ArgumentCaptor<ChatRequest> captor = ArgumentCaptor.forClass(ChatRequest.class);
        verify(chatModel).chat(captor.capture());
        String systemText = ((SystemMessage) captor.getValue().messages().get(0)).text();
        assertThat(systemText)
                .startsWith("SYS_BASE")
                .contains("json_object")
                .contains("\"front\"")
                .contains("\"back\"");
    }

    private static ResolvedLlmModel doubao() {
        LlmModelProperties.ModelConfig config = new LlmModelProperties.ModelConfig();
        config.setProvider("doubao");
        config.setModelName("doubao-seed-2-1-lite-260915");
        config.setBaseUrl("https://ark.cn-beijing.volces.com/api/v3");
        return ResolvedLlmModel.builder()
                .id("doubao-seed")
                .provider("doubao")
                .config(config)
                .build();
    }

    private static ResolvedLlmModel deepseek() {
        LlmModelProperties.ModelConfig config = new LlmModelProperties.ModelConfig();
        config.setProvider("qwen");
        config.setModelName("deepseek-v4.1-flash-1017");
        config.setBaseUrl("https://dashscope.aliyuncs.com/compatible-mode/v1");
        return ResolvedLlmModel.builder()
                .id("deepseek-v4.1-flash-1017")
                .provider("qwen")
                .config(config)
                .build();
    }
}
