package com.khankiddo.learning.mapper;

import com.khankiddo.learning.model.ConversationAnalysis;
import com.khankiddo.learning.model.ConversationAnalysisWithUsername;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Mapper
public interface ConversationAnalysisMapper {

    int insert(ConversationAnalysis analysis);

    Optional<ConversationAnalysis> findByAnalysisId(@Param("analysisId") String analysisId);

    Optional<ConversationAnalysis> findByAnalysisIdAndUserId(@Param("analysisId") String analysisId,
                                                             @Param("userId") Long userId);

    List<ConversationAnalysis> findByUserId(@Param("userId") Long userId,
                                            @Param("limit") Integer limit,
                                            @Param("offset") Integer offset);

    long countByUserId(@Param("userId") Long userId);

    /**
     * 统计用户分析次数；{@code days} 为空或 ≤0 表示不限时间。
     */
    long countByUserIdAndStatusAndDays(@Param("userId") Long userId,
                                       @Param("status") String status,
                                       @Param("days") Integer days);

    /**
     * 统计 {@code createdAfter} 之后（不含边界）的成功分析场次，用于带练冷却。
     */
    long countByUserIdAndStatusCreatedAfter(@Param("userId") Long userId,
                                            @Param("status") String status,
                                            @Param("createdAfter") LocalDateTime createdAfter);

    List<ConversationAnalysis> findByConditions(@Param("userId") Long userId,
                                                @Param("status") String status,
                                                @Param("startTime") LocalDateTime startTime,
                                                @Param("endTime") LocalDateTime endTime,
                                                @Param("keyword") String keyword);

    int deleteByAnalysisIdAndUserId(@Param("analysisId") String analysisId, @Param("userId") Long userId);

    int updateMemoryStatus(@Param("analysisId") String analysisId,
                           @Param("userId") Long userId,
                           @Param("memoryStatus") String memoryStatus);

    List<ConversationAnalysisWithUsername> findAllWithUsername(@Param("keyword") String keyword,
                                                               @Param("username") String username,
                                                               @Param("limit") int limit,
                                                               @Param("offset") int offset);

    long countAllWithKeyword(@Param("keyword") String keyword, @Param("username") String username);
}
