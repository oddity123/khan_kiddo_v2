package com.khankiddo.learning.llm;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.core.JsonParseException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.khankiddo.learning.config.LlmModelProperties;
import com.khankiddo.learning.dto.conversation.ActionCardDiagnosisResultDto;
import com.khankiddo.learning.log.ConversationAnalysisCallLog;
import com.khankiddo.learning.util.SchemaLoader;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.output.FinishReason;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StructuredLlmInvokerTest {

    @Mock
    private LlmChatModelFactory chatModelFactory;

    @Mock
    private ChatModel chatModel;

    private StructuredLlmInvoker invoker;

    @BeforeEach
    void setUp() {
        invoker = new StructuredLlmInvoker(
                chatModelFactory,
                new StructuredOutputNegotiator(new SchemaLoader()),
                new ObjectMapper());
    }

    @Test
    void invoke_parsesJsonAndRecordsCallLog() {
        when(chatModelFactory.chat(any(), any())).thenReturn(chatModel);
        when(chatModel.chat(any(ChatRequest.class))).thenReturn(
                ChatResponse.builder().aiMessage(AiMessage.from("{\"cards\":[]}")).build());

        Logger logger = (Logger) LoggerFactory.getLogger(ConversationAnalysisCallLog.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        ConversationAnalysisCallLog.putAnalysisId("inv-1");
        try {
            ActionCardDiagnosisResultDto result = invoker.invoke(StructuredLlmCall
                    .<ActionCardDiagnosisResultDto>builder()
                    .stage(ConversationAnalysisCallLog.STAGE_SUMMARY)
                    .contract(StructuredOutputContract.EDUCATIONAL_SUMMARY)
                    .model(doubao())
                    .baseSystemPrompt("SYS")
                    .userPrompt("USR")
                    .responseType(ActionCardDiagnosisResultDto.class)
                    .attempt(1)
                    .batchNum(2)
                    .totalBatches(3)
                    .mode(ConversationAnalysisCallLog.MODE_CHAT)
                    .build());

            assertThat(result.getCards()).isEmpty();
        } finally {
            logger.detachAppender(appender);
            ConversationAnalysisCallLog.clear();
        }

        List<String> lines = appender.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
        assertThat(lines).anyMatch(line ->
                line.contains("llm_call")
                        && line.contains("analysisId=inv-1")
                        && line.contains("stage=summary")
                        && line.contains("model=doubao-seed")
                        && line.contains("batch=2/3")
                        && line.contains("mode=chat")
                        && line.contains("attempt=1")
                        && line.contains("result=ok"));
    }

    @Test
    void invoke_stripsMultiLineAndSingleLineMarkdownFences() {
        when(chatModelFactory.chat(any(), any())).thenReturn(chatModel);
        when(chatModel.chat(any(ChatRequest.class)))
                .thenReturn(ChatResponse.builder().aiMessage(AiMessage.from("```json\n{\"cards\":[]}\n```")).build())
                .thenReturn(ChatResponse.builder().aiMessage(AiMessage.from("```json {\"cards\":[]}```")).build())
                .thenReturn(ChatResponse.builder().aiMessage(AiMessage.from("```{\"cards\": []}```")).build());

        ActionCardDiagnosisResultDto multi = invoker.invoke(summaryCall(doubao()));
        ActionCardDiagnosisResultDto singleWithLang = invoker.invoke(summaryCall(doubao()));
        ActionCardDiagnosisResultDto singleBare = invoker.invoke(summaryCall(doubao()));

        assertThat(multi.getCards()).isEmpty();
        assertThat(singleWithLang.getCards()).isEmpty();
        assertThat(singleBare.getCards()).isEmpty();
    }

    @Test
    void invoke_finishReasonLength_throwsTruncatedAndLogs() {
        when(chatModelFactory.chat(any(), any())).thenReturn(chatModel);
        when(chatModel.chat(any(ChatRequest.class))).thenReturn(
                ChatResponse.builder()
                        .aiMessage(AiMessage.from("{\"cards\":["))
                        .finishReason(FinishReason.LENGTH)
                        .build());

        Logger logger = (Logger) LoggerFactory.getLogger(ConversationAnalysisCallLog.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            assertThatThrownBy(() -> invoker.invoke(summaryCall(doubao())))
                    .isInstanceOf(StructuredLlmOutputException.class)
                    .satisfies(ex -> {
                        StructuredLlmOutputException outEx = (StructuredLlmOutputException) ex;
                        assertThat(outEx.getKind()).isEqualTo(StructuredLlmOutputException.Kind.TRUNCATED);
                        assertThat(outEx.getFinishReason()).isEqualTo(FinishReason.LENGTH);
                        assertThat(outEx.getRawLength()).isEqualTo(10);
                    });
        } finally {
            logger.detachAppender(appender);
        }

        assertThat(appender.list.stream().map(ILoggingEvent::getFormattedMessage).toList())
                .anyMatch(line -> line.contains("result=StructuredLlmOutputException"));
    }

    @Test
    void invoke_emptyResponse_throwsEmpty() {
        when(chatModelFactory.chat(any(), any())).thenReturn(chatModel);
        when(chatModel.chat(any(ChatRequest.class))).thenReturn(
                ChatResponse.builder().aiMessage(AiMessage.from("   ")).build());

        assertThatThrownBy(() -> invoker.invoke(summaryCall(doubao())))
                .isInstanceOf(StructuredLlmOutputException.class)
                .extracting(ex -> ((StructuredLlmOutputException) ex).getKind())
                .isEqualTo(StructuredLlmOutputException.Kind.EMPTY_RESPONSE);
    }

    @Test
    void invoke_invalidJson_throwsInvalidJsonWithRootCause() {
        when(chatModelFactory.chat(any(), any())).thenReturn(chatModel);
        when(chatModel.chat(any(ChatRequest.class))).thenReturn(
                ChatResponse.builder().aiMessage(AiMessage.from("not-json")).build());

        assertThatThrownBy(() -> invoker.invoke(summaryCall(doubao())))
                .isInstanceOf(StructuredLlmOutputException.class)
                .satisfies(ex -> {
                    StructuredLlmOutputException outEx = (StructuredLlmOutputException) ex;
                    assertThat(outEx.getKind()).isEqualTo(StructuredLlmOutputException.Kind.INVALID_JSON);
                    assertThat(outEx.getCause()).isInstanceOf(JsonParseException.class);
                });
    }

    @Test
    void invoke_deepseekInjectsSchemaIntoSystemMessage() {
        when(chatModelFactory.chat(any(), any())).thenReturn(chatModel);
        when(chatModel.chat(any(ChatRequest.class))).thenReturn(
                ChatResponse.builder().aiMessage(AiMessage.from("{\"cards\":[]}")).build());

        invoker.invoke(summaryCall(deepseek()));

        ArgumentCaptor<ChatRequest> captor = ArgumentCaptor.forClass(ChatRequest.class);
        verify(chatModel).chat(captor.capture());
        String systemText = ((SystemMessage) captor.getValue().messages().get(0)).text();
        assertThat(systemText)
                .startsWith("SYS")
                .contains("json_object")
                .contains("cards")
                .contains("不要输出顶层数组");
    }

    @Test
    void invoke_transportFailure_rethrowsAndRecordsCallLog() {
        when(chatModelFactory.chat(any(), any())).thenReturn(chatModel);
        when(chatModel.chat(any(ChatRequest.class))).thenThrow(new IllegalStateException("upstream down"));

        Logger logger = (Logger) LoggerFactory.getLogger(ConversationAnalysisCallLog.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            assertThatThrownBy(() -> invoker.invoke(summaryCall(doubao())))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("upstream down");
        } finally {
            logger.detachAppender(appender);
        }

        assertThat(appender.list.stream().map(ILoggingEvent::getFormattedMessage).toList())
                .anyMatch(line -> line.contains("result=IllegalStateException"));
    }

    private static StructuredLlmCall<ActionCardDiagnosisResultDto> summaryCall(ResolvedLlmModel model) {
        return StructuredLlmCall.<ActionCardDiagnosisResultDto>builder()
                .stage(ConversationAnalysisCallLog.STAGE_SUMMARY)
                .contract(StructuredOutputContract.EDUCATIONAL_SUMMARY)
                .model(model)
                .baseSystemPrompt("SYS")
                .userPrompt("USR")
                .responseType(ActionCardDiagnosisResultDto.class)
                .build();
    }

    private static ResolvedLlmModel doubao() {
        LlmModelProperties.ModelConfig config = new LlmModelProperties.ModelConfig();
        config.setProvider("doubao");
        config.setModelName("doubao-seed-1-8-251228");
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
        config.setModelName("deepseek-v4-flash");
        config.setBaseUrl("https://dashscope.aliyuncs.com/compatible-mode/v1");
        return ResolvedLlmModel.builder()
                .id("deepseek-v4-flash")
                .provider("qwen")
                .config(config)
                .build();
    }
}
