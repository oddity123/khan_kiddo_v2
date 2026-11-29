package com.khankiddo.learning.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Data
@Component
@ConfigurationProperties(prefix = "app.conversation-analysis")
public class ConversationAnalysisProperties {

    private int minContentLength = 10;
    private int maxContentLength = 10000;
    /**
     * 用户句数超过此值时启用分批分析
     */
    private int batchThreshold = 15;

    /**
     * 每批用户句数（ceil(n / batchSize) 批，最后一批可不足 batchSize）
     */
    private int batchSize = 5;

    /**
     * 分批分析最大并发批数
     */
    private int batchConcurrentLimit = 5;

    /**
     * 无角色标签的 Stage 1 文本超过此长度时按行切批并发分离，避免单次超长超时与截断。
     */
    private int separationBatchCharThreshold = 5000;

    /** 无标签分离切批的目标字符数（按行边界凑批，不拆开单行）。 */
    private int separationBatchTargetChars = 3500;

    /** Stage 1.5：把被 ASR 停顿或短 AI 插话切开的相邻用户句按下标合并。 */
    private boolean sentenceMergeEnabled = true;

    /** 单条 assistant 回复的 trim 长度达到该值时切断候选簇。 */
    private int sentenceMergeShortAssistantMaxChars = 40;

    /** 候选用户句超过该数量时，Stage 1.5 分批调用。 */
    private int sentenceMergeMaxSentencesPerCall = 80;

    /**
     * HTTP 无数据读超时（socket 空闲）。
     */
    private Duration httpReadTimeout = Duration.ofSeconds(45);

    /**
     * 非流式单次调用超时。LangChain4j HTTP 重试关闭后，业务层各自再试。
     */
    private Duration chatTimeout = Duration.ofSeconds(60);

    /**
     * 是否在 API 层启用 JSON Schema 严格模式（response_format json_schema + strict）。
     * 关闭时仅依赖 prompt，易出现未转义字符导致 Jackson 解析失败。
     */
    private boolean strictJsonSchema = true;

    /** 是否启用对话分析限流 */
    private boolean analyzeRateLimitEnabled = true;

    /** 限流窗口内允许的最大请求数 */
    private int analyzeRateLimitMaxRequests = 5;

    /** 限流窗口长度（分钟） */
    private int analyzeRateLimitWindowMinutes = 1;

    /** 是否启用语法分析结果的确定性校验层（span 校验 + 自我修正过滤） */
    private boolean sanitizerEnabled = true;

    /** 校验层：原文片段不在原句中时剔除该错误（治 suggestion/errors 脱节与假阳性） */
    private boolean sanitizerDropUnmatchedSpan = true;

    /** 校验层：口语「先说错、紧接着改对」的自我修正剔除（如 It have It has） */
    private boolean sanitizerDropSelfCorrection = true;

    /** 校验层：剔除伪错误（无箭头、wrong=correct、或含「无需修改」类措辞） */
    private boolean sanitizerDropPseudoErrors = true;

    /** 校验层：剔除 FLUENCY_REDUNDANCY/OTHER 中确定性口语卡顿重复（taste taste 等） */
    private boolean sanitizerDropFluencyStutter = true;

    /** 校验层：剔除 FLUENCY_INCOMPLETE/OTHER 中过短孤立碎片（词数低于阈值） */
    private boolean sanitizerDropShortFluencyFragment = true;

    /** 孤立流利度碎片的最小词数（归一化后 &lt; 此值则剔除） */
    private int sanitizerFluencyMinWords = 3;

    /** 游客免登录可分析次数（按 guest Cookie，进程内计数） */
    private int guestFreeAnalyzeLimit = 3;

    /** 游客身份 Cookie 名 */
    private String guestCookieName = "kk_guest_id";

    /** 游客 Cookie 有效天数 */
    private int guestCookieMaxAgeDays = 365;
}
