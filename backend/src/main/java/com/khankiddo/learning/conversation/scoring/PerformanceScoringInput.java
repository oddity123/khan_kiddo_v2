package com.khankiddo.learning.conversation.scoring;

import com.khankiddo.learning.ai.conversation.model.GrammarAnalysisResult;
import com.khankiddo.learning.ai.conversation.model.GrammarErrorDto;
import com.khankiddo.learning.ai.conversation.model.GrammarSentenceItemDto;
import com.khankiddo.learning.dto.conversation.AnalysisErrorDto;
import com.khankiddo.learning.dto.conversation.AnalysisItemDto;
import com.khankiddo.learning.knowledge.PointDictionary;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * 评分输入：用户总句数 + 按句分组的合法 {@code pointId}（经字典校验或兜底）。
 */
public record PerformanceScoringInput(int totalSentences, List<SentenceErrors> sentencesWithErrors) {

    public record SentenceErrors(List<String> pointIds) {
    }

    public static PerformanceScoringInput fromGrammar(
            GrammarAnalysisResult grammar, int totalSentences, PointDictionary pointDictionary) {
        List<SentenceErrors> sentences = new ArrayList<>();
        if (grammar != null && !CollectionUtils.isEmpty(grammar.getItems())) {
            for (GrammarSentenceItemDto item : grammar.getItems()) {
                if (CollectionUtils.isEmpty(item.getErrors())) {
                    continue;
                }
                List<String> pointIds = new ArrayList<>();
                for (GrammarErrorDto error : item.getErrors()) {
                    pointIds.add(requirePersistedPointId(error.getPointId(), pointDictionary));
                }
                sentences.add(new SentenceErrors(pointIds));
            }
        }
        return new PerformanceScoringInput(Math.max(1, totalSentences), sentences);
    }

    public static PerformanceScoringInput fromAnalysisItems(
            List<AnalysisItemDto> items, int totalSentences, PointDictionary pointDictionary) {
        List<SentenceErrors> sentences = new ArrayList<>();
        if (!CollectionUtils.isEmpty(items)) {
            for (AnalysisItemDto item : items) {
                if (CollectionUtils.isEmpty(item.getErrors())) {
                    continue;
                }
                List<String> pointIds = new ArrayList<>();
                for (AnalysisErrorDto error : item.getErrors()) {
                    pointIds.add(requirePersistedPointId(error.getPointId(), pointDictionary));
                }
                sentences.add(new SentenceErrors(pointIds));
            }
        }
        return new PerformanceScoringInput(Math.max(1, totalSentences), sentences);
    }

    private static String requirePersistedPointId(String pointId, PointDictionary pointDictionary) {
        if (!StringUtils.hasText(pointId)) {
            return pointDictionary.resolveOrFallback(null).pointId();
        }
        return pointDictionary.resolveOrFallback(pointId).pointId();
    }

    /**
     * 计算综合评分用的有效英文分母：仅计入达到 {@code minEffectiveWords} 的英文句，
     * 且保底不低于清洗后的有错句数与 1（避免极短/全短句对话分母归零或倒挂）。
     */
    public static int effectiveScoringDenominator(
            List<String> englishSentences,
            int cleanedErrorSentenceCount,
            int minEffectiveWords) {
        int effectiveCount = countEffectiveSentences(englishSentences, minEffectiveWords);
        return Math.max(Math.max(1, effectiveCount), Math.max(0, cleanedErrorSentenceCount));
    }

    public static int countEffectiveSentences(List<String> sentences, int minWords) {
        if (CollectionUtils.isEmpty(sentences)) {
            return 0;
        }
        int threshold = Math.max(1, minWords);
        int count = 0;
        for (String sentence : sentences) {
            if (countSubstantiveWords(sentence) >= threshold) {
                count++;
            }
        }
        return count;
    }

    /** 按空白切分并仅统计含字母或数字的词元（如 {@code oh-oh}、{@code don't} 各计 1 词）。 */
    static int countSubstantiveWords(String sentence) {
        if (!StringUtils.hasText(sentence)) {
            return 0;
        }
        int words = 0;
        boolean inToken = false;
        boolean tokenHasAlnum = false;
        for (int i = 0; i < sentence.length(); i++) {
            char c = sentence.charAt(i);
            if (Character.isWhitespace(c)) {
                if (inToken && tokenHasAlnum) {
                    words++;
                }
                inToken = false;
                tokenHasAlnum = false;
            } else {
                inToken = true;
                if (Character.isLetterOrDigit(c)) {
                    tokenHasAlnum = true;
                }
            }
        }
        if (inToken && tokenHasAlnum) {
            words++;
        }
        return words;
    }
}
