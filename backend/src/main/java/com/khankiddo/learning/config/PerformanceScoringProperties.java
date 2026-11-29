package com.khankiddo.learning.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 口语自然度评分配置，权重与维度定义见 {@code classpath:scoring/performance-scoring.yml}。
 * 权重键为字典 {@code scoreProfile}。
 */
@Data
@Component
@ConfigurationProperties(prefix = "app.performance-scoring")
public class PerformanceScoringProperties {

    private double baseScore = 98;
    private int minScore = 45;
    private int maxScore = 98;
    private double densityDecay = 0.70;
    private double densityMultiplier = 54;
    /**
     * 密度与句子占比修正的分母平滑项：effectiveSentences = totalSentences + k，
     * 避免极短对话（1–2 句）因单句错误被过度拉低。
     */
    private double densitySmoothingK = 2.0;
    /** 计入综合评分分母的最小英文词数（过滤极短附和/碎片，避免稀释错误密度）。 */
    private int minEffectiveSentenceWords = 3;
    private double maxWeightedPenaltyPerSentence = 6.0;
    private double severeSentencePenalty = 12.0;
    private double naturalnessSentencePenalty = 8.0;
    private double defaultProfileWeight = 1.0;

    /** scoreProfile → 扣分权重 */
    private Map<String, Double> profileWeights = new LinkedHashMap<>();

    /** 子维度：naturalness / accuracy / fluency / lexical */
    private Map<String, DimensionConfig> dimensions = new LinkedHashMap<>();

    @Data
    public static class DimensionConfig {
        private double weightInOverall = 0.25;
        private List<String> profiles = List.of();
    }
}
