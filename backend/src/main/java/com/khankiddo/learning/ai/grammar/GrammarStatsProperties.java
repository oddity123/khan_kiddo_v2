package com.khankiddo.learning.ai.grammar;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 语法学习助手（{@link GrammarStatsAssistant}）可调参数。
 */
@Data
@Component
@ConfigurationProperties(prefix = "app.grammar-stats")
public class GrammarStatsProperties {

    private Db db = new Db();
    private ChatMemory chatMemory = new ChatMemory();

    @Data
    public static class Db {

        /** 错误类型统计返回的 TopN 条数 */
        private int statsTopN = 8;

        /** 错句样例默认返回条数（模型未传 limit 时） */
        private int defaultExampleLimit = 5;

        /** 错句样例单次返回上限，防止一次灌入过多上下文 */
        private int maxExampleLimit = 10;

        /** days 参数上限（天），超出则截断 */
        private int maxDays = 365;
    }

    @Data
    public static class ChatMemory {

        /** 单用户对话窗口最多保留的消息条数 */
        private int maxMessages = 20;

        /** 是否开启滚动摘要压缩 */
        private boolean summaryEnabled = true;

        /** 非 system 消息数超过此阈值时触发滚动摘要压缩 */
        private int summaryTriggerMessages = 16;

        /** 摘要压缩时至少保留的尾部最近消息条数 */
        private int keepRecentMessages = 6;
    }
}
