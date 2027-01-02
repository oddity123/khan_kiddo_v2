package com.khankiddo.learning.memory.service;

import com.khankiddo.learning.exception.BadRequestException;
import com.khankiddo.learning.mapper.ConversationAnalysisMapper;
import com.khankiddo.learning.memory.domain.MemoryEvent;
import com.khankiddo.learning.memory.domain.WeaknessMemory;
import com.khankiddo.learning.memory.dto.AnalysisMemoryInsightsResponse;
import com.khankiddo.learning.memory.enums.EvidenceType;
import com.khankiddo.learning.memory.mapper.MemoryEventMapper;
import com.khankiddo.learning.memory.mapper.WeaknessMemoryMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.*;

/**
 * 分析详情页旁路只读服务：组装单场分析关联的跨场记忆复发预警与正向迁移进步。
 */
@Service
@RequiredArgsConstructor
public class MemoryInsightService {

    private final ConversationAnalysisMapper analysisMapper;
    private final MemoryEventMapper eventMapper;
    private final WeaknessMemoryMapper memoryMapper;

    public AnalysisMemoryInsightsResponse getAnalysisInsights(Long userId, String analysisId) {
        if (userId == null || !StringUtils.hasText(analysisId)) {
            throw new BadRequestException("analysisId 不能为空");
        }
        String normalizedId = analysisId.trim();
        var analysis = analysisMapper.findByAnalysisIdAndUserId(normalizedId, userId)
                .orElseThrow(() -> new BadRequestException("分析记录不存在或无权访问"));
        String memoryStatus = StringUtils.hasText(analysis.getMemoryStatus())
                ? analysis.getMemoryStatus().trim().toUpperCase(Locale.ROOT)
                : "DONE";

        List<MemoryEvent> events = eventMapper.findByUserIdAndAnalysisId(userId, normalizedId);
        if (CollectionUtils.isEmpty(events)) {
            return AnalysisMemoryInsightsResponse.builder()
                    .analysisId(normalizedId)
                    .memoryStatus(memoryStatus)
                    .relapses(List.of())
                    .transfers(List.of())
                    .build();
        }

        Map<Long, List<MemoryEvent>> hitEventsByMemoryId = new LinkedHashMap<>();
        List<MemoryEvent> transferEvents = new ArrayList<>();
        for (MemoryEvent event : events) {
            if (EvidenceType.HIT.name().equals(event.getEventType())) {
                hitEventsByMemoryId.computeIfAbsent(event.getMemoryId(), k -> new ArrayList<>()).add(event);
            } else if (EvidenceType.TRANSFER_SUCCESS.name().equals(event.getEventType())
                    || EvidenceType.PROMPTED_CORRECT.name().equals(event.getEventType())) {
                transferEvents.add(event);
            }
        }

        List<AnalysisMemoryInsightsResponse.RelapseInsight> relapses = new ArrayList<>();
        for (Map.Entry<Long, List<MemoryEvent>> entry : hitEventsByMemoryId.entrySet()) {
            Long memoryId = entry.getKey();
            Optional<WeaknessMemory> memOpt = memoryMapper.findByIdAndUserId(memoryId, userId);
            if (memOpt.isEmpty()) {
                continue;
            }
            WeaknessMemory memory = memOpt.get();
            List<AnalysisMemoryInsightsResponse.ExampleSnippet> currentExamples = entry.getValue().stream()
                    .map(MemoryInsightService::toSnippet)
                    .toList();
            AnalysisMemoryInsightsResponse.ExampleSnippet previousExample = eventMapper
                    .findLatestByMemoryIdAndTypeExcludingAnalysis(memoryId, EvidenceType.HIT.name(), normalizedId)
                    .map(MemoryInsightService::toSnippet)
                    .orElse(null);
            int hitCount = memory.getHitCount() == null ? currentExamples.size() : memory.getHitCount();
            boolean firstTime = previousExample == null && hitCount <= currentExamples.size();

            relapses.add(AnalysisMemoryInsightsResponse.RelapseInsight.builder()
                    .memoryId(memory.getId())
                    .title(memory.getTitle())
                    .triggerCue(memory.getTriggerCue())
                    .status(memory.getStatus())
                    .pointId(memory.getPointId())
                    .hitCount(hitCount)
                    .firstTime(firstTime)
                    .masteryLevel(memory.getMasteryLevel())
                    .currentExamples(currentExamples)
                    .previousExample(previousExample)
                    .build());
        }

        List<AnalysisMemoryInsightsResponse.TransferInsight> transfers = new ArrayList<>();
        for (MemoryEvent event : transferEvents) {
            Optional<WeaknessMemory> memOpt = memoryMapper.findByIdAndUserId(event.getMemoryId(), userId);
            if (memOpt.isEmpty()) {
                continue;
            }
            WeaknessMemory memory = memOpt.get();
            transfers.add(AnalysisMemoryInsightsResponse.TransferInsight.builder()
                    .memoryId(memory.getId())
                    .title(memory.getTitle())
                    .triggerCue(memory.getTriggerCue())
                    .status(memory.getStatus())
                    .pointId(memory.getPointId())
                    .eventType(event.getEventType())
                    .quote(event.getOriginalText())
                    .correction(event.getCorrectedText())
                    .masteryLevel(memory.getMasteryLevel())
                    .createdAt(event.getCreatedAt())
                    .build());
        }

        return AnalysisMemoryInsightsResponse.builder()
                .analysisId(normalizedId)
                .memoryStatus(memoryStatus)
                .relapses(relapses)
                .transfers(transfers)
                .build();
    }

    private static AnalysisMemoryInsightsResponse.ExampleSnippet toSnippet(MemoryEvent event) {
        return AnalysisMemoryInsightsResponse.ExampleSnippet.builder()
                .analysisId(event.getAnalysisId())
                .sentenceId(event.getSentenceId())
                .originalText(event.getOriginalText())
                .correctedText(event.getCorrectedText())
                .createdAt(event.getCreatedAt())
                .build();
    }
}
