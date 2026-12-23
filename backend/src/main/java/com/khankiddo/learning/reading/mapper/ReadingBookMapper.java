package com.khankiddo.learning.reading.mapper;

import com.khankiddo.learning.reading.model.ReadingBook;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Mapper
public interface ReadingBookMapper {

    int insert(ReadingBook book);

    List<ReadingBook> findByUserIdOrderByRecent(@Param("userId") Long userId);

    Optional<ReadingBook> findByBookIdAndUserId(@Param("bookId") String bookId,
                                                @Param("userId") Long userId);

    int updateProgress(@Param("bookId") String bookId,
                       @Param("userId") Long userId,
                       @Param("currentChapterIndex") int currentChapterIndex,
                       @Param("scrollProgress") BigDecimal scrollProgress,
                       @Param("lastReadAt") LocalDateTime lastReadAt);

    int deleteByBookIdAndUserId(@Param("bookId") String bookId,
                                @Param("userId") Long userId);
}
