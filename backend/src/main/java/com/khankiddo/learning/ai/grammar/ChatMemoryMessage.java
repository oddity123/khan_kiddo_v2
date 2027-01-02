package com.khankiddo.learning.ai.grammar;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 语法复盘助手持久化对话消息行。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ChatMemoryMessage {

    private Long id;
    private Long userId;
    private Integer seqNo;
    private String messageJson;
    private LocalDateTime createdAt;
}
