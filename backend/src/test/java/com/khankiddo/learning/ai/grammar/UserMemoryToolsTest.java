package com.khankiddo.learning.ai.grammar;

import com.khankiddo.learning.memory.dto.MemoryDetailResponse;
import com.khankiddo.learning.memory.dto.MemoryEvidenceResponse;
import com.khankiddo.learning.memory.dto.MemoryItemResponse;
import com.khankiddo.learning.memory.dto.MemoryListResponse;
import com.khankiddo.learning.memory.service.MemoryService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserMemoryToolsTest {

    @Mock
    private MemoryService memoryService;

    @Test
    void formatsMemoryListAndDetail() {
        UserMemoryTools tools = new UserMemoryTools(memoryService);
        MemoryItemResponse item = MemoryItemResponse.builder()
                .id(7L)
                .title("spend + 时间后误接 to do")
                .triggerCue("说到 spend + 时间直接接 doing")
                .status("ACTIVE")
                .hitCount(4)
                .correctCount(1)
                .masteryLevel(new BigDecimal("40.00"))
                .canonicalBad("spend two hours to fix")
                .canonicalGood("spend two hours fixing")
                .build();
        when(memoryService.listMemories(1L, null)).thenReturn(MemoryListResponse.builder()
                .items(List.of(item))
                .countsByStatus(Map.of("ACTIVE", 1))
                .build());
        when(memoryService.getMemoryDetail(1L, 7L)).thenReturn(MemoryDetailResponse.builder()
                .memory(item)
                .evidences(List.of(MemoryEvidenceResponse.builder()
                        .evidenceType("TRANSFER_SUCCESS")
                        .originalText("I spent two hours reading.")
                        .build()))
                .build());

        String listOutput = tools.listWeaknessMemories(1L, null, 10);
        assertTrue(listOutput.contains("spend + 时间后误接 to do"));
        assertTrue(listOutput.contains("开口自检"));

        String detailOutput = tools.getWeaknessMemoryDetail(1L, 7L);
        assertTrue(detailOutput.contains("TRANSFER_SUCCESS"));
        assertTrue(detailOutput.contains("I spent two hours reading."));
    }
}
