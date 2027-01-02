package com.khankiddo.learning.service.conversation;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.khankiddo.learning.conversation.ConversationAnalysisErrorMessages;
import com.khankiddo.learning.conversation.ConversationAnalysisPersistSupport;
import com.khankiddo.learning.dto.conversation.AnalysisErrorDto;
import com.khankiddo.learning.dto.conversation.AnalysisItemDto;
import com.khankiddo.learning.dto.conversation.ConversationAnalysisResultDto;
import com.khankiddo.learning.dto.conversation.ConversationAnalysisSaveRequest;
import com.khankiddo.learning.errant.ErrantEditAnnotationsCodec;
import com.khankiddo.learning.exception.BadRequestException;
import com.khankiddo.learning.growth.GrowthCardMintRequestedEvent;
import com.khankiddo.learning.knowledge.PointDictionary;
import com.khankiddo.learning.log.ConversationAnalysisCallLog;
import com.khankiddo.learning.mapper.ConversationAnalysisItemMapper;
import com.khankiddo.learning.mapper.ConversationAnalysisMapper;
import com.khankiddo.learning.memory.enums.MemoryProcessingStatus;
import com.khankiddo.learning.memory.event.MemoryAnalysisCompletedEvent;
import com.khankiddo.learning.memory.event.MemoryAnalysisDeletedEvent;
import com.khankiddo.learning.model.ConversationAnalysis;
import com.khankiddo.learning.model.ConversationAnalysisItem;
import com.khankiddo.learning.rag.grammar.GrammarErrorDeletedEvent;
import com.khankiddo.learning.rag.grammar.GrammarErrorIndexedEvent;
import com.khankiddo.learning.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.ObjectUtils;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 对话分析写操作持久化服务：保存成功/失败记录、写入错句明细、发布领域事件与删除记录。
 */
@Component
@RequiredArgsConstructor
public class ConversationAnalysisPersistenceService {

    private final ConversationAnalysisMapper analysisMapper;
    private final ConversationAnalysisItemMapper itemMapper;
    private final ObjectMapper objectMapper;
    private final ApplicationEventPublisher eventPublisher;
    private final PointDictionary pointDictionary;
    private final ErrantEditAnnotationsCodec errantEditAnnotationsCodec;

    @Transactional
    public void saveFailed(String analysisId, String conversationContent, String errorMessage, long processingTimeMs) {
        Long userId = SecurityUtils.requireUserId();
        String trimmedContent = StringUtils.hasText(conversationContent) ? conversationContent.trim() : "";
        String trimmedError = ConversationAnalysisErrorMessages.sanitizeStoredMessage(errorMessage);
        LocalDateTime now = LocalDateTime.now();
        ConversationAnalysis analysis = ConversationAnalysis.builder()
                .userId(userId)
                .analysisId(ConversationAnalysisPersistSupport.truncate(
                        analysisId, ConversationAnalysisPersistSupport.ANALYSIS_ID_MAX))
                .conversationContent(trimmedContent)
                .status("failed")
                .errorMessage(trimmedError)
                .processingTimeMs(processingTimeMs)
                .createdAt(now)
                .updatedAt(now)
                .build();
        long persistStartedAt = System.currentTimeMillis();
        try {
            analysisMapper.insert(analysis);
            ConversationAnalysisCallLog.record(
                    ConversationAnalysisCallLog.STAGE_PERSIST,
                    null,
                    1,
                    System.currentTimeMillis() - persistStartedAt,
                    ConversationAnalysisCallLog.RESULT_OK);
        } catch (RuntimeException ex) {
            ConversationAnalysisCallLog.record(
                    ConversationAnalysisCallLog.STAGE_PERSIST,
                    null,
                    1,
                    System.currentTimeMillis() - persistStartedAt,
                    ConversationAnalysisCallLog.resultOf(ex));
            throw ex;
        }
    }

    @Transactional
    public ConversationAnalysisResultDto save(ConversationAnalysisSaveRequest request) {
        return persistAnalysis(
                request.getConversationContent().trim(),
                null,
                ConversationAnalysisResultDto.builder()
                        .analysisId(StringUtils.hasText(request.getAnalysisId())
                                ? request.getAnalysisId().trim()
                                : UUID.randomUUID().toString())
                        .analyzedAt(ObjectUtils.defaultIfNull(request.getAnalyzedAt(), LocalDateTime.now()))
                        .processingTimeMs(ObjectUtils.defaultIfNull(request.getProcessingTimeMs(), 0L))
                        .status("success")
                        .educationalSummaryJson(request.getEducationalSummary())
                        .analysisResults(buildAnalysisResultsFromSaveRequest(request))
                        .build());
    }

    @Transactional
    public ConversationAnalysisResultDto persistAnalysis(
            String conversationContent,
            String sourceConversationId,
            ConversationAnalysisResultDto result) {
        long persistStartedAt = System.currentTimeMillis();
        try {
            ConversationAnalysisResultDto persisted =
                    doPersistAnalysis(conversationContent, sourceConversationId, result);
            ConversationAnalysisCallLog.record(
                    ConversationAnalysisCallLog.STAGE_PERSIST,
                    result.getLlmModelId(),
                    1,
                    System.currentTimeMillis() - persistStartedAt,
                    ConversationAnalysisCallLog.RESULT_OK);
            return persisted;
        } catch (RuntimeException ex) {
            ConversationAnalysisCallLog.record(
                    ConversationAnalysisCallLog.STAGE_PERSIST,
                    result.getLlmModelId(),
                    1,
                    System.currentTimeMillis() - persistStartedAt,
                    ConversationAnalysisCallLog.resultOf(ex));
            throw ex;
        }
    }

    @Transactional
    public void delete(String analysisId) {
        Long userId = SecurityUtils.requireUserId();
        List<ConversationAnalysisItem> items = itemMapper.findByAnalysisId(analysisId);
        List<Long> sentenceIds = items.stream()
                .map(ConversationAnalysisItem::getSentenceId)
                .distinct()
                .toList();
        int deleted = analysisMapper.deleteByAnalysisIdAndUserId(analysisId, userId);
        if (deleted == 0) {
            throw new BadRequestException("分析记录不存在");
        }
        itemMapper.deleteByAnalysisId(analysisId);
        if (!CollectionUtils.isEmpty(sentenceIds)) {
            eventPublisher.publishEvent(new GrammarErrorDeletedEvent(userId, analysisId, sentenceIds));
        }
        eventPublisher.publishEvent(new MemoryAnalysisDeletedEvent(userId, analysisId));
    }

    private ConversationAnalysisResultDto doPersistAnalysis(
            String conversationContent,
            String sourceConversationId,
            ConversationAnalysisResultDto result) {
        Long userId = SecurityUtils.requireUserId();
        String analysisId = ConversationAnalysisPersistSupport.truncate(
                StringUtils.hasText(result.getAnalysisId())
                        ? result.getAnalysisId().trim()
                        : UUID.randomUUID().toString(),
                ConversationAnalysisPersistSupport.ANALYSIS_ID_MAX);
        LocalDateTime analyzedAt = ObjectUtils.defaultIfNull(result.getAnalyzedAt(), LocalDateTime.now());
        long processingTimeMs = ObjectUtils.defaultIfNull(result.getProcessingTimeMs(), 0L);

        ConversationAnalysis analysis = ConversationAnalysis.builder()
                .userId(userId)
                .analysisId(analysisId)
                .conversationContent(conversationContent)
                .status("success")
                .processingTimeMs(processingTimeMs)
                .educationalSummary(result.getEducationalSummaryJson())
                .llmModelId(ConversationAnalysisPersistSupport.truncate(
                        result.getLlmModelId(), ConversationAnalysisPersistSupport.LLM_MODEL_ID_MAX))
                .llmModelName(ConversationAnalysisPersistSupport.truncate(
                        result.getLlmModelName(), ConversationAnalysisPersistSupport.LLM_MODEL_NAME_MAX))
                .llmProvider(ConversationAnalysisPersistSupport.truncate(
                        result.getLlmProvider(), ConversationAnalysisPersistSupport.LLM_PROVIDER_MAX))
                .pointDictionaryVersion(pointDictionary.version())
                .editAnnotations(errantEditAnnotationsCodec.serializeFromAnalysisResults(result.getAnalysisResults()))
                .memoryStatus(MemoryProcessingStatus.PENDING.name())
                .createdAt(analyzedAt)
                .updatedAt(LocalDateTime.now())
                .build();
        analysisMapper.insert(analysis);

        List<ConversationAnalysisItem> dbItems = buildDbItems(analysisId, result);
        if (!CollectionUtils.isEmpty(dbItems)) {
            itemMapper.batchInsert(dbItems);
            eventPublisher.publishEvent(new GrammarErrorIndexedEvent(userId, analysisId, dbItems));
        }

        eventPublisher.publishEvent(new GrowthCardMintRequestedEvent(userId, analysisId));
        eventPublisher.publishEvent(new MemoryAnalysisCompletedEvent(userId, analysisId, sourceConversationId));

        return ConversationAnalysisResultDto.builder()
                .analysisId(analysisId)
                .analyzedAt(analyzedAt)
                .processingTimeMs(processingTimeMs)
                .status("success")
                .analysisResults(result.getAnalysisResults())
                .educationalSummaryJson(result.getEducationalSummaryJson())
                .llmModelId(result.getLlmModelId())
                .llmModelName(result.getLlmModelName())
                .llmProvider(result.getLlmProvider())
                .build();
    }

    private List<ConversationAnalysisItem> buildDbItems(String analysisId, ConversationAnalysisResultDto result) {
        List<ConversationAnalysisSaveRequest.SaveAnalysisItem> items = extractSaveItems(result);
        List<ConversationAnalysisItem> dbItems = new ArrayList<>();
        Map<String, Long> sentenceIdMap = new HashMap<>();
        AtomicLong sentenceCounter = new AtomicLong(1L);
        if (CollectionUtils.isEmpty(items)) {
            return dbItems;
        }
        for (ConversationAnalysisSaveRequest.SaveAnalysisItem item : items) {
            if (CollectionUtils.isEmpty(item.getErrors())) {
                continue;
            }
            Long sentenceId = ConversationAnalysisPersistSupport.resolveSentenceId(
                    item.getSentenceId(),
                    item.getOriginalSentence(),
                    sentenceIdMap,
                    sentenceCounter);
            for (ConversationAnalysisSaveRequest.SaveError error : item.getErrors()) {
                String point = StringUtils.hasText(error.getPoint()) ? error.getPoint() : "（未返回具体错误措辞）";
                String resolvedPointId = pointDictionary.resolveOrFallback(
                        StringUtils.hasText(error.getPointId()) ? error.getPointId() : null).pointId();
                pointDictionary.require(resolvedPointId);
                dbItems.add(ConversationAnalysisPersistSupport.truncateItem(ConversationAnalysisItem.builder()
                        .analysisId(analysisId)
                        .sentenceId(sentenceId)
                        .originalSentence(item.getOriginalSentence())
                        .pointId(resolvedPointId)
                        .errorPoint(point)
                        .suggestion(StringUtils.hasText(item.getSuggestion()) ? item.getSuggestion() : "")
                        .build()));
            }
        }
        return dbItems;
    }

    private List<ConversationAnalysisSaveRequest.SaveAnalysisItem> extractSaveItems(
            ConversationAnalysisResultDto result) {
        if (ObjectUtils.isEmpty(result) || CollectionUtils.isEmpty(result.getAnalysisResults())) {
            return List.of();
        }
        Object rawItems = result.getAnalysisResults().get("items");
        if (ObjectUtils.isEmpty(rawItems)) {
            return List.of();
        }
        List<AnalysisItemDto> items = objectMapper.convertValue(
                rawItems,
                objectMapper.getTypeFactory().constructCollectionType(List.class, AnalysisItemDto.class));
        if (CollectionUtils.isEmpty(items)) {
            return List.of();
        }
        List<ConversationAnalysisSaveRequest.SaveAnalysisItem> saveItems = new ArrayList<>();
        for (AnalysisItemDto item : items) {
            if (CollectionUtils.isEmpty(item.getErrors())) {
                continue;
            }
            saveItems.add(ConversationAnalysisSaveRequest.SaveAnalysisItem.builder()
                    .sentenceId(item.getSentenceId())
                    .originalSentence(item.getOriginalSentence())
                    .suggestion(item.getSuggestion())
                    .errors(item.getErrors().stream()
                            .map(err -> ConversationAnalysisSaveRequest.SaveError.builder()
                                    .type(err.getType())
                                    .point(err.getPoint())
                                    .pointId(err.getPointId())
                                    .build())
                            .toList())
                    .build());
        }
        return saveItems;
    }

    private Map<String, Object> buildAnalysisResultsFromSaveRequest(ConversationAnalysisSaveRequest request) {
        Map<String, Object> analysisResults = new LinkedHashMap<>();
        if (!CollectionUtils.isEmpty(request.getItems())) {
            List<AnalysisItemDto> items = request.getItems().stream()
                    .map(item -> AnalysisItemDto.builder()
                            .originalSentence(item.getOriginalSentence())
                            .suggestion(item.getSuggestion())
                            .errors(CollectionUtils.isEmpty(item.getErrors())
                                    ? List.of()
                                    : item.getErrors().stream()
                                    .map(err -> AnalysisErrorDto.builder()
                                            .type(err.getType())
                                            .point(err.getPoint())
                                            .pointId(err.getPointId())
                                            .build())
                                    .toList())
                            .build())
                    .toList();
            analysisResults.put("items", items);
        }
        return analysisResults;
    }
}
