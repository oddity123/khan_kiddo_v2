package com.khankiddo.learning.reading.lookup;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.khankiddo.learning.exception.BadRequestException;
import com.khankiddo.learning.llm.LlmChatModelFactory;
import com.khankiddo.learning.llm.ResolvedLlmModel;
import com.khankiddo.learning.prompt.PromptLoader;
import com.khankiddo.learning.reading.dto.ReadingSentenceLookupDto;
import com.khankiddo.learning.reading.dto.ReadingWordLookupDto;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Slf4j
@Component
@RequiredArgsConstructor
public class ReadingLookupClient {

    private final LlmChatModelFactory chatModelFactory;
    private final PromptLoader promptLoader;
    private final ObjectMapper objectMapper;
    private final ReadingLookupOutputPolicy outputPolicy;

    public ReadingWordLookupDto lookupWord(String word, String contextSentence, ResolvedLlmModel model) {
        String systemPrompt = outputPolicy.composeSystemPrompt(
                promptLoader.getSystemPromptReadingWord(), model, ReadingLookupMode.WORD);
        String userPrompt = promptLoader.fillTemplate(
                promptLoader.fillTemplate(promptLoader.getReadingWordTemplate(), "word", word),
                "contextSentence",
                StringUtils.hasText(contextSentence) ? contextSentence : word);
        String rawJson = chatJson(model, ReadingLookupMode.WORD, systemPrompt, userPrompt);
        try {
            return objectMapper.readValue(rawJson, ReadingWordLookupDto.class);
        } catch (Exception ex) {
            log.warn("阅读查词 JSON 解析失败 word={} raw={}", word, rawJson, ex);
            throw new BadRequestException("查词结果解析失败，请重试");
        }
    }

    public ReadingSentenceLookupDto lookupSentence(String selection, String contextSentence, ResolvedLlmModel model) {
        String systemPrompt = outputPolicy.composeSystemPrompt(
                promptLoader.getSystemPromptReadingSentence(), model, ReadingLookupMode.SENTENCE);
        String userPrompt = promptLoader.fillTemplate(
                promptLoader.fillTemplate(promptLoader.getReadingSentenceTemplate(), "selection", selection),
                "contextSentence",
                StringUtils.hasText(contextSentence) ? contextSentence : selection);
        String rawJson = chatJson(model, ReadingLookupMode.SENTENCE, systemPrompt, userPrompt);
        try {
            return objectMapper.readValue(rawJson, ReadingSentenceLookupDto.class);
        } catch (Exception ex) {
            log.warn("阅读句子解读 JSON 解析失败 raw={}", rawJson, ex);
            throw new BadRequestException("句子解读结果解析失败，请重试");
        }
    }

    private String chatJson(
            ResolvedLlmModel model,
            ReadingLookupMode mode,
            String systemPrompt,
            String userPrompt) {
        ChatModel chatModel = chatModelFactory.chatForReadingLookup(model, mode);
        ChatRequest request = ChatRequest.builder()
                .messages(
                        SystemMessage.from(systemPrompt),
                        UserMessage.from(userPrompt))
                .build();
        ChatResponse response = chatModel.chat(request);
        if (response == null || response.aiMessage() == null || !StringUtils.hasText(response.aiMessage().text())) {
            throw new BadRequestException("AI 未返回有效内容，请稍后重试");
        }
        return stripMarkdownFence(response.aiMessage().text().trim());
    }

    private static String stripMarkdownFence(String text) {
        if (!text.startsWith("```")) {
            return text;
        }
        int firstNewline = text.indexOf('\n');
        int lastFence = text.lastIndexOf("```");
        if (firstNewline > 0 && lastFence > firstNewline) {
            return text.substring(firstNewline + 1, lastFence).trim();
        }
        return text;
    }
}
