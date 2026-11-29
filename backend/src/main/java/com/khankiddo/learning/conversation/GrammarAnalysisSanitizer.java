package com.khankiddo.learning.conversation;

import com.khankiddo.learning.ai.conversation.model.GrammarAnalysisResult;
import com.khankiddo.learning.ai.conversation.model.GrammarErrorDto;
import com.khankiddo.learning.ai.conversation.model.GrammarSentenceItemDto;
import com.khankiddo.learning.config.ConversationAnalysisProperties;
import com.khankiddo.learning.knowledge.PointDictionary;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 语法分析结果的确定性校验层（不调用 LLM）。
 *
 * <p>在 LLM 抽取之后、下游展示/统计/总结之前，用纯规则剔除高频噪声：
 * <ol>
 *   <li><b>span 子串校验</b>：错误点「原文片段 → 正确写法」的原文片段须出现在
 *       {@code originalSentence} 中，否则剔除。</li>
 *   <li><b>自我修正过滤</b>：口语「先说错、紧接着自己改对」予以剔除。</li>
 *   <li><b>伪错误</b>：无箭头、wrong=correct、或含无需修改措辞。</li>
 *   <li><b>口语卡顿重复</b>：{@code FLUENCY_REDUNDANCY}/{@code FLUENCY_OTHER} 的连续词/短语重复。</li>
 *   <li><b>过短孤立碎片</b>：{@code FLUENCY_INCOMPLETE}/{@code FLUENCY_OTHER} 词数过短的碎片。</li>
 * </ol>
 * 行为可通过 {@link ConversationAnalysisProperties} 开关关闭以便回滚。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GrammarAnalysisSanitizer {

    /** 归一化后原文片段至少这么长才做子串校验，避免对过短片段误杀。 */
    private static final int MIN_PROBE_LENGTH = 2;

    private static final Set<String> STUTTER_POINT_IDS = Set.of(
            "FLUENCY_REDUNDANCY", "FLUENCY_OTHER");

    private static final Set<String> SHORT_FRAGMENT_POINT_IDS = Set.of(
            "FLUENCY_INCOMPLETE", "FLUENCY_OTHER");

    private final ConversationAnalysisProperties properties;
    private final PointDictionary pointDictionary;

    public GrammarAnalysisResult sanitize(GrammarAnalysisResult grammar) {
        if (!properties.isSanitizerEnabled()
                || grammar == null
                || CollectionUtils.isEmpty(grammar.getItems())) {
            return grammar;
        }

        List<GrammarSentenceItemDto> cleanedItems = new ArrayList<>();
        int droppedErrors = 0;
        int droppedItems = 0;

        for (GrammarSentenceItemDto item : grammar.getItems()) {
            if (item == null) {
                continue;
            }
            String normalizedOriginal = GrammarAnalysisSanitizerRules.normalize(item.getOriginalSentence());
            List<GrammarErrorDto> kept = new ArrayList<>();
            if (!CollectionUtils.isEmpty(item.getErrors())) {
                for (GrammarErrorDto error : item.getErrors()) {
                    if (shouldKeep(error, normalizedOriginal)) {
                        error.setPointId(pointDictionary.resolveOrFallback(error.getPointId()).pointId());
                        kept.add(error);
                    } else {
                        droppedErrors++;
                    }
                }
            }
            if (kept.isEmpty()) {
                droppedItems++;
                continue;
            }
            item.setErrors(kept);
            cleanedItems.add(item);
        }

        if (droppedErrors > 0 || droppedItems > 0) {
            log.info("语法分析校验层：剔除疑似误报 {} 条、剔除清洗后无错句 {} 句", droppedErrors, droppedItems);
        }
        grammar.setItems(cleanedItems);
        return grammar;
    }

    private boolean shouldKeep(GrammarErrorDto error, String normalizedOriginal) {
        if (error == null || !StringUtils.hasText(error.getPoint())) {
            return false;
        }

        if (properties.isSanitizerDropPseudoErrors()
                && GrammarAnalysisSanitizerRules.isPseudoError(error.getPoint())) {
            return false;
        }

        ErrorPointSpanSupport.Span parsed = ErrorPointSpanSupport.parse(error.getPoint());

        if (StringUtils.hasText(normalizedOriginal) && parsed != null) {
            String wrongProbe = GrammarAnalysisSanitizerRules.normalize(
                    GrammarAnalysisSanitizerRules.leadingSegment(parsed.wrong()));
            if (properties.isSanitizerDropUnmatchedSpan()
                    && wrongProbe.length() >= MIN_PROBE_LENGTH
                    && !normalizedOriginal.contains(wrongProbe)) {
                return false;
            }

            if (properties.isSanitizerDropSelfCorrection()) {
                String correctProbe = GrammarAnalysisSanitizerRules.normalize(
                        GrammarAnalysisSanitizerRules.leadingSegment(parsed.correct()));
                if (StringUtils.hasText(wrongProbe)
                        && StringUtils.hasText(correctProbe)
                        && !wrongProbe.equals(correctProbe)
                        && normalizedOriginal.contains(wrongProbe + " " + correctProbe)) {
                    return false;
                }
            }
        }

        String resolvedPointId = pointDictionary.resolveOrFallback(error.getPointId()).pointId();
        if (properties.isSanitizerDropFluencyStutter()
                && STUTTER_POINT_IDS.contains(resolvedPointId)
                && parsed != null
                && GrammarAnalysisSanitizerRules.isFluencyStutter(parsed.wrong(), parsed.correct())) {
            return false;
        }

        if (properties.isSanitizerDropShortFluencyFragment()
                && SHORT_FRAGMENT_POINT_IDS.contains(resolvedPointId)
                && StringUtils.hasText(normalizedOriginal)
                && GrammarAnalysisSanitizerRules.isShortFluencyFragment(
                        normalizedOriginal, properties.getSanitizerFluencyMinWords())) {
            return false;
        }

        return true;
    }
}
