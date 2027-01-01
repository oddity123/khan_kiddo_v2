package com.khankiddo.learning.llm;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.khankiddo.learning.log.ConversationAnalysisCallLog;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.output.FinishReason;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 统一结构化 LLM 调用执行内核：
 * 协议协商/获取模型 → system prompt 拼装 → 执行请求 → 截断检测 → markdown 围栏剥离 → JSON 反序列化 → 统一日志。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class StructuredLlmInvoker {

    private final LlmChatModelFactory chatModelFactory;
    private final StructuredOutputNegotiator outputNegotiator;
    private final ObjectMapper objectMapper;

    public <T> T invoke(StructuredLlmCall<T> call) {
        long startedAt = System.currentTimeMillis();
        String modelId = call.getModel() != null ? call.getModel().getId() : null;
        try {
            ChatModel chatModel = chatModelFactory.chat(call.getModel(), call.getContract());
            String systemPrompt = outputNegotiator.composeSystemPrompt(
                    call.getBaseSystemPrompt(), call.getModel(), call.getContract());
            ChatRequest request = ChatRequest.builder()
                    .messages(
                            SystemMessage.from(systemPrompt),
                            UserMessage.from(call.getUserPrompt()))
                    .build();
            ChatResponse response = chatModel.chat(request);
            T parsed = parseResponse(response, call.getResponseType());
            ConversationAnalysisCallLog.record(
                    call.getStage(),
                    modelId,
                    call.getAttempt(),
                    System.currentTimeMillis() - startedAt,
                    ConversationAnalysisCallLog.RESULT_OK,
                    call.getBatchNum(),
                    call.getTotalBatches(),
                    call.getMode());
            return parsed;
        } catch (RuntimeException ex) {
            ConversationAnalysisCallLog.record(
                    call.getStage(),
                    modelId,
                    call.getAttempt(),
                    System.currentTimeMillis() - startedAt,
                    ConversationAnalysisCallLog.resultOf(ex),
                    call.getBatchNum(),
                    call.getTotalBatches(),
                    call.getMode());
            throw ex;
        }
    }

    private <T> T parseResponse(ChatResponse response, Class<T> responseType) {
        FinishReason finishReason = response != null ? response.finishReason() : null;
        String raw = (response != null && response.aiMessage() != null)
                ? response.aiMessage().text()
                : null;
        if (finishReason == FinishReason.LENGTH) {
            int rawLength = raw == null ? 0 : raw.length();
            log.warn("结构化 LLM 输出被截断: finishReason={}, length={}", finishReason, rawLength);
            throw StructuredLlmOutputException.truncated(finishReason, rawLength);
        }
        if (!StringUtils.hasText(raw)) {
            throw StructuredLlmOutputException.empty(finishReason);
        }
        String cleaned = stripMarkdownFence(raw);
        try {
            return objectMapper.readValue(cleaned, responseType);
        } catch (Exception ex) {
            log.warn("结构化 LLM JSON 解析失败: finishReason={}, length={}, error={}",
                    finishReason, raw.length(), ex.getMessage());
            throw StructuredLlmOutputException.invalidJson(finishReason, raw.length(), ex);
        }
    }

    static String stripMarkdownFence(String text) {
        if (!StringUtils.hasText(text)) {
            return text;
        }
        String trimmed = text.trim();
        if (trimmed.startsWith("```")) {
            int firstLineEnd = trimmed.indexOf('\n');
            if (firstLineEnd > 0) {
                trimmed = trimmed.substring(firstLineEnd + 1);
            } else {
                // 处理单行围栏：```json {...}``` 或 ```{...}```
                int start = 3;
                while (start < trimmed.length()
                        && (Character.isLetterOrDigit(trimmed.charAt(start))
                        || trimmed.charAt(start) == '_'
                        || trimmed.charAt(start) == '-')) {
                    start++;
                }
                trimmed = trimmed.substring(start);
            }
            trimmed = trimmed.trim();
            if (trimmed.endsWith("```")) {
                trimmed = trimmed.substring(0, trimmed.length() - 3);
            }
        }
        return trimmed.trim();
    }
}
