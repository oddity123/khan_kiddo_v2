package com.khankiddo.learning.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 口语薄弱点长期记忆、练习闭环、掌握度及优先级排程参数（配置单源）。
 */
@Data
@Component
@ConfigurationProperties(prefix = "app.weakness-memory")
public class WeaknessMemoryProperties {

    /** 关闭后不触发分析完成后的记忆命中记录与评估。 */
    private boolean enabled = true;

    /** 是否在分析完成后触发单次 LLM 回检评估（Practice Assessment / Transfer）。 */
    private boolean assessmentEnabled = true;

    /**
     * 是否在分析完成后触发单次 LLM 语义微习惯归并（ADD/MERGE/UPDATE/NOOP）。
     */
    private boolean consolidationEnabled = true;

    /**
     * 活跃池（ACTIVE）条数上限，超限自动淘汰最低频最旧项为 ARCHIVED。
     */
    private int maxActiveMemories = 15;

    /**
     * 观察池（NEW）条数上限，超限自动淘汰最旧项为 ARCHIVED。
     */
    private int maxCandidateMemories = 20;

    /**
     * 单场送入归并 LLM 的错句上限。
     */
    private int consolidationMaxItemsPerAnalysis = 25;

    /**
     * 从 Qdrant grammar_errors 预查跨场相似错句上限。
     */
    private int consolidationCrossSessionExamples = 3;

    /**
     * 新微习惯向量集合名（与 grammar_errors 物理隔离）。
     */
    private String qdrantCollectionName = "learner_memories";

    /**
     * 微习惯语义召回条数上限。
     */
    private int vectorRetrievalMaxResults = 5;

    /**
     * 微习惯语义召回最低相似度分数。
     */
    private double vectorRetrievalMinScore = 0.50;

    /** NEW → ACTIVE 所需近期窗口内独立命中次数。 */
    private int confirmMinHits = 2;

    /** 近期命中与迁移率统计窗口（天）。 */
    private int recentWindowDays = 30;

    /** 达到 MASTERED 的最低累计正向事件数（TRANSFER_SUCCESS / PROMPTED_CORRECT）。 */
    private int masteryMinPositives = 3;

    /** 达到 MASTERED 的最低跨不同 analysisId 场次数。 */
    private int masteryMinAnalyses = 2;

    /** 达到 MASTERED 的最低连续正确次数。 */
    private int masteryMinConsecutiveCorrect = 3;

    /** 达到 MASTERED 的最低近期正向率（0~1）。 */
    private double masteryMinAccuracy = 0.85;

    /** 掌握度公式权重 M = (wI * I + wT * T) / (wI + wT)。 */
    private double masteryWeightIndependent = 0.5;
    private double masteryWeightTransfer = 0.5;

    /** 优先级公式权重 Priority = wR * R + wS * S + wM * (100 - M) + wF * F。 */
    private double priorityWeightRecentFreq = 0.35;
    private double priorityWeightSeverity = 0.25;
    private double priorityWeightMasteryGap = 0.25;
    private double priorityWeightForgetting = 0.15;

    /** 流利度（HABIT / FLUENCY_*）锚点在优先分上的乘数（<1 压低流利度霸榜）。 */
    private double fluencyRecurrenceScale = 0.55;

    /** 冷却中显著减分系数（仅当候选池 > 1 时生效）。 */
    private double cooldownPenalty = 0.05;

    /** 带练后冷却所需新分析场次数。 */
    private int cooldownAnalyses = 2;

    /** 带练冷却最短小时数。 */
    private int cooldownHours = 24;

    /** 每次推荐薄弱点上限（受产品上限 3 约束；实时语音减负默认聚焦 1 项）。 */
    private int recommendGoalLimit = 1;

    /** 每次推荐到期表达卡上限。 */
    private int recommendVocabLimit = 2;

    /** 各生命周期默认下次复习间隔（天）。 */
    private int reviewIntervalActiveDays = 1;
    private int reviewIntervalMasteredDays = 14;

    /** 单次分析后回检评估最多覆盖的目标薄弱点数。 */
    private int assessmentMaxTargets = 8;

    /** 回检分块向量召回最大分块数（均匀覆盖首中尾）。 */
    private int assessmentMaxChunkQueries = 6;

    /** 回检分块每段最大字符数。 */
    private int assessmentChunkMaxChars = 320;

    /** 送入回检 LLM 的对话最大字符数。 */
    private int assessmentMaxTranscriptChars = 8000;

    /** 每日练习「薄弱点（Weak points）」推荐中排除的 pointId（如一次性词汇缺口走 Extra vocabulary 成长卡）。 */
    private List<String> excludeRecommendPointIds = new ArrayList<>(List.of("LEXICAL_GAP"));
}
