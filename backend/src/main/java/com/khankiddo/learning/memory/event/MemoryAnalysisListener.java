package com.khankiddo.learning.memory.event;

import com.khankiddo.learning.config.WeaknessMemoryProperties;
import com.khankiddo.learning.log.ConversationAnalysisCallLog;
import com.khankiddo.learning.mapper.ConversationAnalysisMapper;
import com.khankiddo.learning.memory.assessment.MemoryAssessmentService;
import com.khankiddo.learning.memory.consolidation.MemoryConsolidationService;
import com.khankiddo.learning.memory.enums.MemoryProcessingStatus;
import com.khankiddo.learning.memory.service.MemoryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 事务提交后异步编排（透传 MDC analysisId 并回写 conversation_analysis.memory_status）：
 * 1) 分析完成 → 写时语义微习惯归并（关闭时回退确定性 HIT 指针沉淀） → 智能回检评估 → Mastery 更新；
 * 2) 分析删除 → 清理派生 Event 并重算记忆状态。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MemoryAnalysisListener {

    private final WeaknessMemoryProperties properties;
    private final ConversationAnalysisMapper analysisMapper;
    private final MemoryService memoryService;
    private final MemoryConsolidationService consolidationService;
    private final MemoryAssessmentService assessmentService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onAnalysisCompleted(MemoryAnalysisCompletedEvent event) {
        if (event == null) {
            return;
        }
        String analysisId = event.analysisId();
        Long userId = event.userId();
        Thread.startVirtualThread(() -> {
            ConversationAnalysisCallLog.putAnalysisId(analysisId);
            boolean failed = false;
            try {
                if (!properties.isEnabled()) {
                    safeUpdateStatus(analysisId, userId, MemoryProcessingStatus.SKIPPED);
                    return;
                }
                try {
                    if (properties.isConsolidationEnabled()) {
                        consolidationService.consolidateAnalysis(userId, analysisId);
                    } else {
                        memoryService.recordAnalysisHits(userId, analysisId);
                    }
                } catch (Exception ex) {
                    failed = true;
                    log.warn("memory consolidation/hits failed analysisId={}: {}",
                            analysisId, ex.getMessage(), ex);
                }
                try {
                    assessmentService.assessAfterAnalysis(userId, analysisId);
                } catch (Exception ex) {
                    failed = true;
                    log.warn("memory assessment failed analysisId={}: {}",
                            analysisId, ex.getMessage(), ex);
                }
                safeUpdateStatus(
                        analysisId,
                        userId,
                        failed ? MemoryProcessingStatus.FAILED : MemoryProcessingStatus.DONE);
            } finally {
                ConversationAnalysisCallLog.clear();
            }
        });
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onAnalysisDeleted(MemoryAnalysisDeletedEvent event) {
        if (event == null) {
            return;
        }
        String analysisId = event.analysisId();
        Thread.startVirtualThread(() -> {
            ConversationAnalysisCallLog.putAnalysisId(analysisId);
            try {
                memoryService.handleAnalysisDeleted(event.userId(), analysisId);
            } catch (Exception ex) {
                log.warn("memory cleanup failed analysisId={}: {}",
                        analysisId, ex.getMessage(), ex);
            } finally {
                ConversationAnalysisCallLog.clear();
            }
        });
    }

    private void safeUpdateStatus(String analysisId, Long userId, MemoryProcessingStatus status) {
        try {
            analysisMapper.updateMemoryStatus(analysisId, userId, status.name());
        } catch (Exception ex) {
            log.warn("memory_status update failed analysisId={} status={}: {}",
                    analysisId, status, ex.getMessage());
        }
    }
}
