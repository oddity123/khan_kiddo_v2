package com.khankiddo.learning.ai.grammar;

import com.khankiddo.learning.memory.dto.MemoryDetailResponse;
import com.khankiddo.learning.memory.dto.MemoryEvidenceResponse;
import com.khankiddo.learning.memory.dto.MemoryItemResponse;
import com.khankiddo.learning.memory.dto.MemoryListResponse;
import com.khankiddo.learning.memory.service.MemoryService;
import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import dev.langchain4j.agent.tool.ToolMemoryId;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * 口语微习惯长期记忆只读 Tools：让语法复盘助手与 /review 记忆面板共享同一真源。
 */
@Component("userMemoryTools")
@RequiredArgsConstructor
public class UserMemoryTools {

    private static final int MAX_LIST_LIMIT = 20;

    private final MemoryService memoryService;

    @Tool(
            name = "list_weakness_memories",
            value = "查询当前用户的口语微习惯长期记忆列表（具体习惯标题、开口自检提示、状态、命中/正确次数、掌握度、典型错例）。"
                    + "适合「我有哪些长期薄弱点 / 微习惯 / 哪些快掌握了 / 接下来该重点改什么」类问题。"
    )
    public String listWeaknessMemories(
            @ToolMemoryId Long userId,
            @P(name = "statuses", required = false,
                    description = "可选。状态筛选：NEW、ACTIVE、MASTERED、ARCHIVED；留空表示查询全部")
            List<String> statuses,
            @P(name = "limit", required = false,
                    description = "可选。返回上限，默认 10，最大 20")
            Integer limit) {
        List<String> cleanStatuses = GrammarLearningDbTools.normalizeIds(statuses);
        MemoryListResponse response = memoryService.listMemories(
                userId, CollectionUtils.isEmpty(cleanStatuses) ? null : cleanStatuses);
        List<MemoryItemResponse> items = response.getItems();
        if (CollectionUtils.isEmpty(items)) {
            return "当前还没有沉淀出符合条件的口语微习惯记忆，建议先完成几次对话分析。";
        }
        int cap = (limit == null || limit <= 0) ? 10 : Math.min(limit, MAX_LIST_LIMIT);
        StringBuilder sb = new StringBuilder();
        sb.append("微习惯统计：").append(response.getCountsByStatus()).append("\n\n");
        int shown = Math.min(cap, items.size());
        for (int i = 0; i < shown; i++) {
            MemoryItemResponse m = items.get(i);
            sb.append(i + 1).append(". [id=").append(m.getId()).append("] ")
                    .append(m.getTitle())
                    .append(" | 状态=").append(m.getStatus())
                    .append(" | 命中=").append(m.getHitCount())
                    .append(" | 正确=").append(m.getCorrectCount())
                    .append(" | 掌握度=").append(m.getMasteryLevel()).append("%");
            if (StringUtils.hasText(m.getTriggerCue())) {
                sb.append("\n   开口自检：").append(m.getTriggerCue());
            }
            if (StringUtils.hasText(m.getCanonicalBad())) {
                sb.append("\n   典型错例：").append(m.getCanonicalBad());
                if (StringUtils.hasText(m.getCanonicalGood())) {
                    sb.append(" -> ").append(m.getCanonicalGood());
                }
            }
            sb.append('\n');
        }
        return sb.toString().trim();
    }

    @Tool(
            name = "get_weakness_memory_detail",
            value = "按 memoryId 查询某条口语微习惯记忆的详细演进时间线（历史复发错句与正向迁移证据）。"
    )
    public String getWeaknessMemoryDetail(
            @ToolMemoryId Long userId,
            @P(name = "memoryId", description = "微习惯记忆 ID（来自 list_weakness_memories）")
            Long memoryId) {
        if (memoryId == null || memoryId <= 0) {
            return "请提供有效的 memoryId。";
        }
        MemoryDetailResponse detail;
        try {
            detail = memoryService.getMemoryDetail(userId, memoryId);
        } catch (Exception ex) {
            return "未找到该微习惯记忆：" + ex.getMessage();
        }
        MemoryItemResponse m = detail.getMemory();
        StringBuilder sb = new StringBuilder();
        sb.append("[id=").append(m.getId()).append("] ").append(m.getTitle())
                .append("（状态=").append(m.getStatus())
                .append("，命中=").append(m.getHitCount())
                .append("，正确=").append(m.getCorrectCount())
                .append("，掌握度=").append(m.getMasteryLevel()).append("%）\n");
        if (StringUtils.hasText(m.getTriggerCue())) {
            sb.append("开口自检：").append(m.getTriggerCue()).append('\n');
        }
        List<MemoryEvidenceResponse> evidences = detail.getEvidences();
        if (CollectionUtils.isEmpty(evidences)) {
            sb.append("暂无关联事件。");
            return sb.toString().trim();
        }
        sb.append("\n演进事件（最近 ").append(evidences.size()).append(" 条）：\n");
        for (MemoryEvidenceResponse ev : evidences) {
            sb.append("- [").append(ev.getEvidenceType()).append("] ");
            if (StringUtils.hasText(ev.getOriginalText())) {
                sb.append(ev.getOriginalText());
            }
            if (StringUtils.hasText(ev.getCorrectedText())) {
                sb.append(" -> ").append(ev.getCorrectedText());
            }
            sb.append('\n');
        }
        return sb.toString().trim();
    }
}
