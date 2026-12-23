package com.khankiddo.learning.reading.mapper;

import com.khankiddo.learning.reading.model.ReadingChapter;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Optional;

@Mapper
public interface ReadingChapterMapper {

    int insert(ReadingChapter chapter);

    List<ReadingChapter> findTocByBookId(@Param("bookId") String bookId);

    Optional<ReadingChapter> findByBookIdAndIndex(@Param("bookId") String bookId,
                                                  @Param("chapterIndex") int chapterIndex);

    int deleteByBookId(@Param("bookId") String bookId);
}
