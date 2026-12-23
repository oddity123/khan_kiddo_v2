package com.khankiddo.learning.reading.lookup;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.khankiddo.learning.config.ReadingProperties;
import com.khankiddo.learning.exception.BadRequestException;
import com.khankiddo.learning.llm.LlmModelCatalog;
import com.khankiddo.learning.llm.ResolvedLlmModel;
import com.khankiddo.learning.reading.dto.ReadingLookupRequest;
import com.khankiddo.learning.reading.dto.ReadingLookupResponse;
import com.khankiddo.learning.reading.dto.ReadingSentenceLookupDto;
import com.khankiddo.learning.reading.dto.ReadingWordLookupDto;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.util.List;
import java.util.Locale;

@Service
public class ReadingLookupService {

    private final ReadingLookupClient client;
    private final LlmModelCatalog modelCatalog;
    private final ReadingProperties properties;
    private final Cache<String, ReadingLookupResponse> cache;

    public ReadingLookupService(
            ReadingLookupClient client,
            LlmModelCatalog modelCatalog,
            ReadingProperties properties) {
        this.client = client;
        this.modelCatalog = modelCatalog;
        this.properties = properties;
        this.cache = Caffeine.newBuilder()
                .maximumSize(Math.max(100, properties.getLookupCacheMaxSize()))
                .expireAfterWrite(Duration.ofMinutes(Math.max(5, properties.getLookupCacheTtlMinutes())))
                .build();
    }

    public ReadingLookupResponse lookup(ReadingLookupRequest request) {
        if (request == null) {
            throw new BadRequestException("请求不能为空");
        }
        ReadingLookupMode mode = ReadingLookupMode.fromString(request.getMode());
        String text = normalizeText(request.getText(), properties.getMaxLookupTextChars(), "选中内容");
        String context = normalizeOptionalContext(
                request.getContextSentence(),
                properties.getMaxContextSentenceChars());

        String cacheKey = buildCacheKey(mode, text, context);
        ReadingLookupResponse cached = cache.getIfPresent(cacheKey);
        if (cached != null) {
            return cached;
        }

        ResolvedLlmModel model = modelCatalog.resolveOrDefault(properties.getLookupModelId());
        ReadingLookupResponse response;
        if (mode == ReadingLookupMode.WORD) {
            ReadingWordLookupDto wordResult = sanitizeWordDto(client.lookupWord(text, context, model), text);
            response = ReadingLookupResponse.builder()
                    .mode(mode.wireValue())
                    .text(text)
                    .wordResult(wordResult)
                    .build();
        } else {
            ReadingSentenceLookupDto sentenceResult = sanitizeSentenceDto(client.lookupSentence(text, context, model));
            response = ReadingLookupResponse.builder()
                    .mode(mode.wireValue())
                    .text(text)
                    .sentenceResult(sentenceResult)
                    .build();
        }
        cache.put(cacheKey, response);
        return response;
    }

    private static ReadingWordLookupDto sanitizeWordDto(ReadingWordLookupDto dto, String fallbackWord) {
        if (dto == null) {
            throw new BadRequestException("查词结果为空");
        }
        return ReadingWordLookupDto.builder()
                .word(StringUtils.hasText(dto.getWord()) ? dto.getWord().trim() : fallbackWord)
                .lemma(StringUtils.hasText(dto.getLemma()) ? dto.getLemma().trim() : fallbackWord)
                .phonetic(dto.getPhonetic() != null ? dto.getPhonetic().trim() : "")
                .senses(dto.getSenses() != null ? dto.getSenses() : List.of())
                .contextMeaning(dto.getContextMeaning() != null ? dto.getContextMeaning().trim() : "")
                .collocations(dto.getCollocations() != null ? dto.getCollocations() : List.of())
                .build();
    }

    private static ReadingSentenceLookupDto sanitizeSentenceDto(ReadingSentenceLookupDto dto) {
        if (dto == null) {
            throw new BadRequestException("句子解读结果为空");
        }
        return ReadingSentenceLookupDto.builder()
                .translation(dto.getTranslation() != null ? dto.getTranslation().trim() : "")
                .phrases(dto.getPhrases() != null ? dto.getPhrases() : List.of())
                .insight(dto.getInsight() != null ? dto.getInsight().trim() : "")
                .build();
    }

    private static String normalizeText(String raw, int maxChars, String label) {
        if (!StringUtils.hasText(raw)) {
            throw new BadRequestException(label + "不能为空");
        }
        String collapsed = raw.trim().replaceAll("\\s+", " ");
        if (collapsed.length() > maxChars) {
            throw new BadRequestException(label + "过长，请缩减选中范围（最多 " + maxChars + " 字符）");
        }
        return collapsed;
    }

    private static String normalizeOptionalContext(String raw, int maxChars) {
        if (!StringUtils.hasText(raw)) {
            return "";
        }
        String collapsed = raw.trim().replaceAll("\\s+", " ");
        if (collapsed.length() > maxChars) {
            return collapsed.substring(0, maxChars);
        }
        return collapsed;
    }

    private static String buildCacheKey(ReadingLookupMode mode, String text, String context) {
        String keyText = mode == ReadingLookupMode.WORD ? text.toLowerCase(Locale.ROOT) : text;
        return mode.wireValue() + "|" + keyText + "|" + context.toLowerCase(Locale.ROOT).hashCode();
    }
}
