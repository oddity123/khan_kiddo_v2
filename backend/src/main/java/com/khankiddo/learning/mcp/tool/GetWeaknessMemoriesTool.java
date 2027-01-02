package com.khankiddo.learning.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.khankiddo.learning.memory.domain.WeaknessMemory;
import com.khankiddo.learning.memory.dto.MemoryItemResponse;
import com.khankiddo.learning.memory.dto.MemoryListResponse;
import com.khankiddo.learning.memory.enums.MemoryStatus;
import com.khankiddo.learning.memory.service.MemoryPriorityService;
import com.khankiddo.learning.memory.service.MemoryService;
import com.khankiddo.learning.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * MCP 只读工具：拉取当前用户的口语微习惯长期记忆与今日推荐聚焦项。
 */
@Component
@RequiredArgsConstructor
public class GetWeaknessMemoriesTool implements McpTool {

    private static final int DEFAULT_LIMIT = 10;
    private static final int MAX_LIMIT = 30;
    private static final List<String> DEFAULT_STATUSES = List.of(
            MemoryStatus.ACTIVE.name(),
            MemoryStatus.NEW.name());

    private final MemoryService memoryService;
    private final MemoryPriorityService priorityService;
    private final Clock clock;

    @Override
    public String name() {
        return "get_weakness_memories";
    }

    @Override
    public String description() {
        return "Fetch the authenticated learner's persistent spoken English weakness micro-habit memories "
                + "(title, self-check triggerCue, representative bad/good example, hitCount, masteryLevel, status), "
                + "plus the top recommended focus item to practice next.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("statuses", Map.of(
                "type", "array",
                "items", Map.of(
                        "type", "string",
                        "enum", List.of("NEW", "ACTIVE", "MASTERED", "ARCHIVED")
                ),
                "description", "Optional status filter. Defaults to [\"ACTIVE\", \"NEW\"]."
        ));
        properties.put("limit", Map.of(
                "type", "integer",
                "minimum", 1,
                "maximum", MAX_LIMIT,
                "description", "Maximum number of memories to return (default 10, max 30)."
        ));
        properties.put("includePracticeSuggestion", Map.of(
                "type", "boolean",
                "description", "Whether to include the top priority recommendedFocus item (default true)."
        ));
        return Map.of(
                "type", "object",
                "properties", properties,
                "additionalProperties", false
        );
    }

    @Override
    public Map<String, Object> annotations() {
        return Map.of(
                "readOnlyHint", true,
                "idempotentHint", true,
                "destructiveHint", false,
                "openWorldHint", false
        );
    }

    @Override
    public Object execute(JsonNode arguments) {
        Long userId = SecurityUtils.requireUserId();
        List<String> statuses = parseStatuses(arguments);
        int limit = parseLimit(arguments);
        boolean includeSuggestion = arguments == null
                || !arguments.hasNonNull("includePracticeSuggestion")
                || arguments.get("includePracticeSuggestion").asBoolean(true);

        MemoryListResponse response = memoryService.listMemories(userId, statuses);
        List<MemoryItemResponse> items = CollectionUtils.isEmpty(response.getItems())
                ? List.of()
                : response.getItems().stream()
                        .sorted(Comparator.comparing(
                                (MemoryItemResponse m) -> m.getPriorityScore() == null ? 0.0 : m.getPriorityScore())
                                .reversed()
                                .thenComparing(m -> m.getHitCount() == null ? 0 : m.getHitCount(),
                                        Comparator.reverseOrder()))
                        .limit(limit)
                        .toList();

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("countsByStatus", response.getCountsByStatus());
        out.put("memories", items.stream().map(this::formatItem).toList());

        if (includeSuggestion) {
            LocalDateTime now = LocalDateTime.now(clock);
            List<WeaknessMemory> targets = priorityService.selectDailyTargets(userId, Set.of(), 1, now);
            if (!CollectionUtils.isEmpty(targets)) {
                MemoryItemResponse focus = memoryService.toItemResponse(targets.get(0), now, targets.size());
                out.put("recommendedFocus", formatItem(focus));
            }
        }
        return out;
    }

    private List<String> parseStatuses(JsonNode arguments) {
        if (arguments == null || !arguments.has("statuses") || !arguments.get("statuses").isArray()) {
            return DEFAULT_STATUSES;
        }
        List<String> list = new ArrayList<>();
        for (JsonNode node : arguments.get("statuses")) {
            if (node != null && node.isTextual() && !node.asText().isBlank()) {
                list.add(node.asText().trim());
            }
        }
        return list.isEmpty() ? DEFAULT_STATUSES : list;
    }

    private static int parseLimit(JsonNode arguments) {
        if (arguments == null || !arguments.hasNonNull("limit")) {
            return DEFAULT_LIMIT;
        }
        return Math.max(1, Math.min(arguments.get("limit").asInt(DEFAULT_LIMIT), MAX_LIMIT));
    }

    private Map<String, Object> formatItem(MemoryItemResponse m) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("memoryId", m.getId());
        map.put("title", m.getTitle());
        map.put("triggerCue", m.getTriggerCue());
        map.put("canonicalBad", m.getCanonicalBad());
        map.put("canonicalGood", m.getCanonicalGood());
        map.put("status", m.getStatus());
        map.put("pointId", m.getPointId());
        map.put("hitCount", m.getHitCount());
        map.put("correctCount", m.getCorrectCount());
        map.put("masteryLevel", m.getMasteryLevel());
        map.put("priorityScore", m.getPriorityScore());
        map.put("lastSeenAt", m.getLastSeenAt());
        return map;
    }
}
