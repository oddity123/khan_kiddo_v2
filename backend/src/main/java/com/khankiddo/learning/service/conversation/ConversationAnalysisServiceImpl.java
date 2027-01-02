package com.khankiddo.learning.service.conversation;

import com.khankiddo.learning.conversation.ConversationAnalysisPipeline;
import com.khankiddo.learning.dto.admin.AdminAnalysisListResponse;
import com.khankiddo.learning.dto.conversation.ConversationAnalysisDetailDto;
import com.khankiddo.learning.dto.conversation.ConversationAnalysisListResponse;
import com.khankiddo.learning.dto.conversation.ConversationAnalysisProgress;
import com.khankiddo.learning.dto.conversation.ConversationAnalysisRequest;
import com.khankiddo.learning.dto.conversation.ConversationAnalysisResultDto;
import com.khankiddo.learning.dto.conversation.ConversationAnalysisSaveRequest;
import com.khankiddo.learning.log.ConversationAnalysisCallLog;
import com.khankiddo.learning.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

@Service
@RequiredArgsConstructor
public class ConversationAnalysisServiceImpl implements ConversationAnalysisService {

    private final ConversationAnalysisPipeline pipeline;
    private final ConversationAnalysisPersistenceService persistenceService;
    private final ConversationAnalysisQueryService queryService;

    @Override
    public ConversationAnalysisResultDto analyze(ConversationAnalysisRequest request,
                                                 Consumer<ConversationAnalysisProgress> onProgress) {
        String analysisId = UUID.randomUUID().toString();
        return runWithMdc(analysisId, () -> pipeline.run(request, analysisId, onProgress));
    }

    @Override
    public ConversationAnalysisResultDto analyzeEphemeral(ConversationAnalysisRequest request,
                                                          String analysisId,
                                                          Consumer<ConversationAnalysisProgress> onProgress) {
        return runWithMdc(analysisId, () -> pipeline.run(request, analysisId, onProgress));
    }

    @Override
    public ConversationAnalysisResultDto analyzeAndPersist(ConversationAnalysisRequest request,
                                                           String analysisId,
                                                           Consumer<ConversationAnalysisProgress> onProgress) {
        return runWithMdc(analysisId, () -> {
            ConversationAnalysisResultDto result = pipeline.run(request, analysisId, onProgress);
            return persistenceService.persistAnalysis(
                    request.getConversationContent().trim(),
                    request.getSourceConversationId(),
                    result);
        });
    }

    @Override
    public void saveFailed(String analysisId, String conversationContent, String errorMessage, long processingTimeMs) {
        persistenceService.saveFailed(analysisId, conversationContent, errorMessage, processingTimeMs);
    }

    @Override
    public ConversationAnalysisResultDto save(ConversationAnalysisSaveRequest request) {
        return persistenceService.save(request);
    }

    @Override
    public ConversationAnalysisDetailDto getDetail(String analysisId) {
        return queryService.getDetail(analysisId);
    }

    @Override
    public ConversationAnalysisDetailDto getDetailAsAdmin(String analysisId) {
        return queryService.getDetailAsAdmin(analysisId);
    }

    @Override
    public ConversationAnalysisListResponse list(int page, int size, String keyword) {
        return queryService.listForUser(SecurityUtils.requireUserId(), page, size, keyword);
    }

    @Override
    public ConversationAnalysisListResponse listForUser(Long userId, int page, int size, String keyword) {
        return queryService.listForUser(userId, page, size, keyword);
    }

    @Override
    public AdminAnalysisListResponse listAllAsAdmin(int page, int size, String keyword, String username) {
        return queryService.listAllAsAdmin(page, size, keyword, username);
    }

    @Override
    public void delete(String analysisId) {
        persistenceService.delete(analysisId);
    }

    private <T> T runWithMdc(String analysisId, Supplier<T> action) {
        boolean ownedMdc = ConversationAnalysisCallLog.putIfAbsent(analysisId);
        try {
            return action.get();
        } finally {
            if (ownedMdc) {
                ConversationAnalysisCallLog.clear();
            }
        }
    }
}
