package com.khankiddo.learning.memory.mapper;

import com.khankiddo.learning.memory.domain.MemoryEvent;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Mapper
public interface MemoryEventMapper {

    int insert(MemoryEvent event);

    boolean existsByMemoryIdAndDedupKey(@Param("memoryId") Long memoryId, @Param("dedupKey") String dedupKey);

    boolean existsByUserIdAndAnalysisIdAndType(@Param("userId") Long userId,
                                               @Param("analysisId") String analysisId,
                                               @Param("eventType") String eventType);

    boolean existsByUserIdAndAnalysisIdAndTypes(@Param("userId") Long userId,
                                                @Param("analysisId") String analysisId,
                                                @Param("types") List<String> types);

    List<MemoryEvent> findByMemoryId(@Param("memoryId") Long memoryId, @Param("limit") Integer limit);

    List<MemoryEvent> findByMemoryIdAndTypes(@Param("memoryId") Long memoryId, @Param("types") List<String> types);

    List<MemoryEvent> findByUserIdAndAnalysisId(@Param("userId") Long userId,
                                                @Param("analysisId") String analysisId);

    Optional<MemoryEvent> findLatestByMemoryIdAndType(@Param("memoryId") Long memoryId,
                                                      @Param("eventType") String eventType);

    Optional<MemoryEvent> findLatestByMemoryIdAndTypeExcludingAnalysis(
            @Param("memoryId") Long memoryId,
            @Param("eventType") String eventType,
            @Param("excludeAnalysisId") String excludeAnalysisId);

    int countByMemoryIdAndType(@Param("memoryId") Long memoryId, @Param("eventType") String eventType);

    int countByMemoryIdAndTypeSince(@Param("memoryId") Long memoryId,
                                    @Param("eventType") String eventType,
                                    @Param("since") LocalDateTime since);

    int countDistinctAnalysesByMemoryIdAndType(@Param("memoryId") Long memoryId,
                                               @Param("eventType") String eventType);

    int countDistinctAnalysesByMemoryIdAndTypeSince(@Param("memoryId") Long memoryId,
                                                    @Param("eventType") String eventType,
                                                    @Param("since") LocalDateTime since);

    Optional<LocalDateTime> findLatestCreatedAtByMemoryIdAndType(@Param("memoryId") Long memoryId,
                                                                 @Param("eventType") String eventType);

    long countByMemoryId(@Param("memoryId") Long memoryId);

    List<Long> findDistinctMemoryIdsByUserIdAndAnalysisId(@Param("userId") Long userId,
                                                          @Param("analysisId") String analysisId);

    int deleteByUserIdAndAnalysisId(@Param("userId") Long userId, @Param("analysisId") String analysisId);

    int deleteByMemoryId(@Param("memoryId") Long memoryId);
}
