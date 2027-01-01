package com.khankiddo.learning.memory.event;

import com.khankiddo.learning.config.WeaknessMemoryProperties;
import com.khankiddo.learning.memory.assessment.MemoryAssessmentService;
import com.khankiddo.learning.memory.consolidation.MemoryConsolidationService;
import com.khankiddo.learning.memory.service.MemoryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 事务提交后异步编排：
 * 1) 分析完成 → 写时语义微习惯归并（关闭时回退确定性 HIT 指针沉淀） → 单次 LLM 回检评估 → Mastery 更新；
 * 2) 分析删除 → 清理派生 Event/Session 并重算记忆状态。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MemoryAnalysisListener {

    private final WeaknessMemoryProperties properties;
    private final MemoryService memoryService;
    private final MemoryConsolidationService consolidationService;
    private final MemoryAssessmentService assessmentService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onAnalysisCompleted(MemoryAnalysisCompletedEvent event) {
        if (event == null) {
            return;
        }
        Thread.startVirtualThread(() -> {
            try {
                if (properties.isConsolidationEnabled()) {
                    consolidationService.consolidateAnalysis(event.userId(), event.analysisId());
                } else {
                    memoryService.recordAnalysisHits(event.userId(), event.analysisId());
                }
            } catch (Exception ex) {
                log.warn("memory consolidation/hits failed analysisId={}: {}",
                        event.analysisId(), ex.getMessage(), ex);
            }
            try {
                assessmentService.assessAfterAnalysis(
                        event.userId(), event.analysisId(), event.sourceConversationId());
            } catch (Exception ex) {
                log.warn("memory assessment failed analysisId={}: {}",
                        event.analysisId(), ex.getMessage(), ex);
            }
        });
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onAnalysisDeleted(MemoryAnalysisDeletedEvent event) {
        if (event == null) {
            return;
        }
        Thread.startVirtualThread(() -> {
            try {
                memoryService.handleAnalysisDeleted(event.userId(), event.analysisId());
            } catch (Exception ex) {
                log.warn("memory cleanup failed analysisId={}: {}",
                        event.analysisId(), ex.getMessage(), ex);
            }
        });
    }
}
