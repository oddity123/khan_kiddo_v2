package com.khankiddo.learning.conversation;

import com.khankiddo.learning.ai.conversation.model.GrammarAnalysisResult;
import com.khankiddo.learning.ai.conversation.model.GrammarErrorDto;
import com.khankiddo.learning.ai.conversation.model.GrammarSentenceItemDto;
import com.khankiddo.learning.config.ConversationAnalysisProperties;
import com.khankiddo.learning.knowledge.PointChannel;
import com.khankiddo.learning.knowledge.PointDefinition;
import com.khankiddo.learning.knowledge.PointDictionary;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 语法分析结果的确定性校验层（不调用 LLM）。
 *
 * <p>在 LLM 抽取之后、下游展示/统计/总结之前，用纯规则剔除高频噪声：
 * <ol>
 *   <li><b>span 子串校验</b>：错误点「原文片段 → 正确写法」的原文片段须出现在
 *       {@code originalSentence} 中，否则剔除。</li>
 *   <li><b>自我修正过滤</b>：口语「先说错、紧接着自己改对」，含 1–2 词共享前缀后重启。</li>
 *   <li><b>伪错误</b>：无箭头、wrong 与 correct 归一化后相同，或原始文本仅去空白后相同、或含无需修改措辞。</li>
 *   <li><b>同句同 wrong 去重</b>：同一句里归一化 wrong 片段相同的多条，只留优先级最高的一条。</li>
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
            Set<GrammarErrorDto> dictionaryMisses = Collections.newSetFromMap(new IdentityHashMap<>());
            if (!CollectionUtils.isEmpty(item.getErrors())) {
                for (GrammarErrorDto error : item.getErrors()) {
                    if (shouldKeep(error, normalizedOriginal)) {
                        boolean knownPoint = hitsDictionary(error.getPointId());
                        error.setPointId(pointDictionary.resolveOrFallback(error.getPointId()).pointId());
                        if (!knownPoint) {
                            dictionaryMisses.add(error);
                        }
                        kept.add(error);
                    } else {
                        droppedErrors++;
                    }
                }
                if (kept.size() > 1) {
                    int beforeDedupe = kept.size();
                    kept = dedupeSameWrongSpan(kept, dictionaryMisses);
                    droppedErrors += beforeDedupe - kept.size();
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
                if (GrammarAnalysisSanitizerRules.isSelfCorrection(
                        normalizedOriginal, wrongProbe, correctProbe)) {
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

    /**
     * 同一句内归一化 {@code leadingSegment(wrong)} 相同的多条只留优先级最高者。
     * 无法解析 span，或归一化后为空的条目不参与去重。同优先级保留先出现的一条。
     * 优先级：具体 RULE 叶子、RULE 兜底叶子、其它非 LEXICAL_GAP 叶子、其余；
     * 未命中字典而回退的条目最低。
     */
    private List<GrammarErrorDto> dedupeSameWrongSpan(
            List<GrammarErrorDto> kept,
            Set<GrammarErrorDto> dictionaryMisses) {
        List<GrammarErrorDto> result = new ArrayList<>();
        Map<String, Integer> winnerAt = new LinkedHashMap<>();
        for (GrammarErrorDto error : kept) {
            String spanKey = sameWrongSpanKey(error);
            if (!StringUtils.hasText(spanKey)) {
                result.add(error);
                continue;
            }
            Integer at = winnerAt.get(spanKey);
            if (at == null) {
                winnerAt.put(spanKey, result.size());
                result.add(error);
                continue;
            }
            if (sameSpanRank(error, dictionaryMisses) < sameSpanRank(result.get(at), dictionaryMisses)) {
                result.set(at, error);
            }
        }
        return result;
    }

    private static String sameWrongSpanKey(GrammarErrorDto error) {
        if (error == null || !StringUtils.hasText(error.getPoint())) {
            return "";
        }
        ErrorPointSpanSupport.Span parsed = ErrorPointSpanSupport.parse(error.getPoint());
        if (parsed == null) {
            return "";
        }
        return GrammarAnalysisSanitizerRules.normalize(
                GrammarAnalysisSanitizerRules.leadingSegment(parsed.wrong()));
    }

    private int sameSpanRank(GrammarErrorDto error, Set<GrammarErrorDto> dictionaryMisses) {
        if (dictionaryMisses.contains(error)) {
            return 4;
        }
        PointDefinition point = pointDictionary.resolveOrFallback(error.getPointId());
        if (!point.isModelSelectable()) {
            return 4;
        }
        String pointId = point.pointId();
        boolean fallbackLeaf = isFallbackLeaf(pointId);
        if (point.channel() == PointChannel.RULE) {
            return fallbackLeaf ? 1 : 0;
        }
        if (!"LEXICAL_GAP".equals(pointId) && !fallbackLeaf) {
            return 2;
        }
        return 3;
    }

    private boolean hitsDictionary(String rawPointId) {
        return pointDictionary.isModelSelectable(rawPointId);
    }

    private static boolean isFallbackLeaf(String pointId) {
        return "WORD_FORM_POS".equals(pointId) || pointId.endsWith("_OTHER");
    }
}
