package com.khankiddo.learning.memory.controller;

import com.khankiddo.learning.memory.dto.*;
import com.khankiddo.learning.memory.service.MemoryInsightService;
import com.khankiddo.learning.memory.service.MemoryService;
import com.khankiddo.learning.security.SecurityUtils;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/memories")
@RequiredArgsConstructor
public class MemoryController {

    private final MemoryService memoryService;
    private final MemoryInsightService memoryInsightService;

    @GetMapping
    public MemoryListResponse list(@RequestParam(required = false) List<String> status) {
        return memoryService.listMemories(SecurityUtils.requireUserId(), status);
    }

    @GetMapping("/analysis-insights/{analysisId}")
    public AnalysisMemoryInsightsResponse analysisInsights(@PathVariable String analysisId) {
        return memoryInsightService.getAnalysisInsights(SecurityUtils.requireUserId(), analysisId);
    }

    @GetMapping("/{id}")
    public MemoryDetailResponse detail(@PathVariable Long id) {
        return memoryService.getMemoryDetail(SecurityUtils.requireUserId(), id);
    }

    @PatchMapping("/{id}/status")
    public MemoryItemResponse updateStatus(
            @PathVariable Long id,
            @Valid @RequestBody UpdateMemoryStatusRequest request) {
        return memoryService.updateStatus(SecurityUtils.requireUserId(), id, request.getStatus());
    }

    @DeleteMapping("/{id}")
    public void delete(@PathVariable Long id) {
        memoryService.deleteMemory(SecurityUtils.requireUserId(), id);
    }
}
