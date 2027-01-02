package com.khankiddo.learning.ai.grammar;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface ChatMemoryMessageMapper {

    List<ChatMemoryMessage> findByUserIdOrderBySeq(@Param("userId") Long userId);

    int deleteByUserId(@Param("userId") Long userId);

    int batchInsert(@Param("messages") List<ChatMemoryMessage> messages);
}
