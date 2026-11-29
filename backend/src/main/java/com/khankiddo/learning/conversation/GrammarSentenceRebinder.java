package com.khankiddo.learning.conversation;

import com.khankiddo.learning.ai.conversation.model.GrammarAnalysisResult;
import com.khankiddo.learning.ai.conversation.model.GrammarErrorDto;
import com.khankiddo.learning.ai.conversation.model.GrammarSentenceItemDto;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Stage 2 输出按 {@code sentenceIndex}（批次内 1-based）强回绑到真实输入句：
 * <ol>
 *   <li>合法 {@code sentenceIndex}：强覆盖 {@code originalSentence} 为真实输入，防模型洗稿/删改犹豫词绕过 Sanitizer；</li>
 *   <li>同一 {@code sentenceIndex} 被模型拆出多条 item：合并其 {@code errors} 与 {@code suggestion} 为一条；</li>
 *   <li>缺失 {@code sentenceIndex}：仅当归一化原文唯一命中真实输入时回绑，否则记录日志并剔除；</li>
 *   <li>越界 {@code sentenceIndex}：记录日志并剔除，绝不静默信任被篡改的句子。</li>
 * </ol>
 */
@Slf4j
public final class GrammarSentenceRebinder {

    private GrammarSentenceRebinder() {
    }

    public static GrammarAnalysisResult rebind(GrammarAnalysisResult raw, List<String> inputSentences) {
        if (raw == null || CollectionUtils.isEmpty(raw.getItems())) {
            return raw == null ? GrammarAnalysisResult.builder().build() : raw;
        }
        if (CollectionUtils.isEmpty(inputSentences)) {
            log.warn("Stage2 回绑：输入句列表为空，丢弃 {} 条模型输出", raw.getItems().size());
            return GrammarAnalysisResult.builder().items(new ArrayList<>()).build();
        }

        Map<String, Integer> uniqueNormalizedIndex = buildUniqueNormalizedIndex(inputSentences);
        Map<Integer, GrammarSentenceItemDto> mergedByIndex = new TreeMap<>();
        int droppedOutOfRange = 0;
        int droppedUnmatchedMissingIndex = 0;
        int mergedSplits = 0;
        int overwrittenOriginals = 0;

        for (GrammarSentenceItemDto item : raw.getItems()) {
            if (item == null) {
                continue;
            }
            Integer resolvedIndex = resolveIndex(item, inputSentences.size(), uniqueNormalizedIndex);
            if (resolvedIndex == null) {
                if (item.getSentenceIndex() != null) {
                    droppedOutOfRange++;
                } else {
                    droppedUnmatchedMissingIndex++;
                }
                continue;
            }

            String realSentence = inputSentences.get(resolvedIndex - 1);
            if (!realSentence.equals(item.getOriginalSentence())) {
                overwrittenOriginals++;
            }

            GrammarSentenceItemDto existing = mergedByIndex.get(resolvedIndex);
            if (existing == null) {
                mergedByIndex.put(resolvedIndex, GrammarSentenceItemDto.builder()
                        .sentenceIndex(resolvedIndex)
                        .originalSentence(realSentence)
                        .suggestion(trimToEmptyOrNull(item.getSuggestion()))
                        .errors(copyErrors(item.getErrors()))
                        .build());
            } else {
                mergedSplits++;
                existing.getErrors().addAll(copyErrors(item.getErrors()));
                existing.setSuggestion(mergeSuggestions(existing.getSuggestion(), item.getSuggestion()));
            }
        }

        if (overwrittenOriginals > 0 || mergedSplits > 0 || droppedOutOfRange > 0 || droppedUnmatchedMissingIndex > 0) {
            log.info("Stage2 真实输入回绑：强覆盖原句 {} 条、合并同句拆条 {} 条、丢弃越界 {} 条、丢弃无索引失配 {} 条",
                    overwrittenOriginals, mergedSplits, droppedOutOfRange, droppedUnmatchedMissingIndex);
        }

        return GrammarAnalysisResult.builder()
                .items(new ArrayList<>(mergedByIndex.values()))
                .build();
    }

    private static Integer resolveIndex(
            GrammarSentenceItemDto item,
            int inputSize,
            Map<String, Integer> uniqueNormalizedIndex) {
        Integer rawIndex = item.getSentenceIndex();
        if (rawIndex != null) {
            if (rawIndex >= 1 && rawIndex <= inputSize) {
                return rawIndex;
            }
            log.warn("Stage2 回绑：丢弃越界 sentenceIndex={}（有效范围 1..{}），modelOriginal={}",
                    rawIndex, inputSize, item.getOriginalSentence());
            return null;
        }
        String normalizedOriginal = GrammarAnalysisSanitizerRules.normalize(item.getOriginalSentence());
        if (StringUtils.hasText(normalizedOriginal)) {
            Integer matched = uniqueNormalizedIndex.get(normalizedOriginal);
            if (matched != null && matched > 0) {
                return matched;
            }
        }
        log.warn("Stage2 回绑：丢弃缺失 sentenceIndex 且无法唯一匹配真实输入的 item，modelOriginal={}",
                item.getOriginalSentence());
        return null;
    }

    /** 归一化原文 → 唯一 1-based 索引；若多条输入归一化相同则置 -1（歧义，拒绝无索引猜测）。 */
    private static Map<String, Integer> buildUniqueNormalizedIndex(List<String> inputSentences) {
        Map<String, Integer> index = new HashMap<>();
        for (int i = 0; i < inputSentences.size(); i++) {
            String key = GrammarAnalysisSanitizerRules.normalize(inputSentences.get(i));
            if (!StringUtils.hasText(key)) {
                continue;
            }
            if (index.containsKey(key)) {
                index.put(key, -1);
            } else {
                index.put(key, i + 1);
            }
        }
        return index;
    }

    private static List<GrammarErrorDto> copyErrors(List<GrammarErrorDto> errors) {
        List<GrammarErrorDto> copy = new ArrayList<>();
        if (!CollectionUtils.isEmpty(errors)) {
            for (GrammarErrorDto error : errors) {
                if (error != null) {
                    copy.add(error);
                }
            }
        }
        return copy;
    }

    private static String mergeSuggestions(String existing, String incoming) {
        String next = trimToEmptyOrNull(incoming);
        if (!StringUtils.hasText(next)) {
            return existing;
        }
        if (!StringUtils.hasText(existing)) {
            return next;
        }
        if (existing.equals(next) || existing.contains(next)) {
            return existing;
        }
        if (next.contains(existing)) {
            return next;
        }
        return existing + " " + next;
    }

    private static String trimToEmptyOrNull(String value) {
        return value == null ? null : value.trim();
    }
}
