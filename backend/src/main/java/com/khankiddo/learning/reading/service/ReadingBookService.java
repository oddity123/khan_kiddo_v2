package com.khankiddo.learning.reading.service;

import com.khankiddo.learning.config.ReadingProperties;
import com.khankiddo.learning.exception.BadRequestException;
import com.khankiddo.learning.reading.dto.ReadingBookDetailDto;
import com.khankiddo.learning.reading.dto.ReadingBookSummaryDto;
import com.khankiddo.learning.reading.dto.ReadingChapterContentDto;
import com.khankiddo.learning.reading.dto.ReadingChapterTocDto;
import com.khankiddo.learning.reading.dto.ReadingCollectedCardDto;
import com.khankiddo.learning.reading.dto.ReadingConfigDto;
import com.khankiddo.learning.reading.dto.UpdateReadingProgressRequest;
import com.khankiddo.learning.reading.mapper.ReadingBookMapper;
import com.khankiddo.learning.reading.mapper.ReadingChapterMapper;
import com.khankiddo.learning.reading.model.ReadingBook;
import com.khankiddo.learning.reading.model.ReadingChapter;
import com.khankiddo.learning.reading.parser.ParsedReadingChapter;
import com.khankiddo.learning.reading.parser.ParsedReadingDocument;
import com.khankiddo.learning.reading.parser.ReadingDocumentParser;
import com.khankiddo.learning.reading.parser.ReadingDocumentParserRegistry;
import com.khankiddo.learning.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ReadingBookService {

    private static final List<String> COVER_THEMES = List.of("navy", "gold", "sage", "slate");

    private final ReadingBookMapper bookMapper;
    private final ReadingChapterMapper chapterMapper;
    private final ReadingDocumentParserRegistry parserRegistry;
    private final ReadingProperties readingProperties;
    private final ReadingGrowthCardService readingGrowthCardService;

    public ReadingConfigDto getConfig() {
        return ReadingConfigDto.builder()
                .allowedExtensions(parserRegistry.allowedExtensions())
                .maxFileSizeBytes(readingProperties.getMaxFileSizeBytes())
                .build();
    }

    public List<ReadingBookSummaryDto> listBooks() {
        Long userId = SecurityUtils.requireUserId();
        return bookMapper.findByUserIdOrderByRecent(userId).stream()
                .map(ReadingBookService::toSummaryDto)
                .toList();
    }

    @Transactional
    public ReadingBookSummaryDto importBook(MultipartFile file) {
        Long userId = SecurityUtils.requireUserId();
        if (file == null || file.isEmpty()) {
            throw new BadRequestException("请选择要导入的电子书文件");
        }
        if (file.getSize() > readingProperties.getMaxFileSizeBytes()) {
            throw new BadRequestException("文件大小超过限制");
        }
        String originalFilename = file.getOriginalFilename();
        ReadingDocumentParser parser = parserRegistry.resolveForFilename(originalFilename);
        ParsedReadingDocument document;
        try (InputStream in = file.getInputStream()) {
            document = parser.parse(in, originalFilename);
        } catch (BadRequestException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new BadRequestException("读取上传文件失败");
        }
        return persistParsedDocument(userId, document);
    }

    @Transactional
    public ReadingBookSummaryDto importSampleBook() {
        Long userId = SecurityUtils.requireUserId();
        return persistParsedDocument(userId, ReadingSampleBookFactory.createSampleBook());
    }

    public ReadingBookDetailDto getBookDetail(String bookId) {
        Long userId = SecurityUtils.requireUserId();
        ReadingBook book = requireOwnedBook(bookId, userId);
        List<ReadingChapterTocDto> toc = chapterMapper.findTocByBookId(book.getBookId()).stream()
                .map(ch -> ReadingChapterTocDto.builder()
                        .chapterIndex(ch.getChapterIndex())
                        .title(ch.getTitle())
                        .wordCount(ch.getWordCount() != null ? ch.getWordCount() : 0)
                        .build())
                .toList();
        List<ReadingCollectedCardDto> collected = readingGrowthCardService.listByBook(userId, book.getBookId());
        return ReadingBookDetailDto.builder()
                .book(toSummaryDto(book))
                .chapters(toc)
                .collectedCards(collected)
                .build();
    }

    public ReadingChapterContentDto getChapterContent(String bookId, int chapterIndex) {
        Long userId = SecurityUtils.requireUserId();
        ReadingBook book = requireOwnedBook(bookId, userId);
        ReadingChapter chapter = chapterMapper.findByBookIdAndIndex(book.getBookId(), chapterIndex)
                .orElseThrow(() -> new BadRequestException("章节不存在"));
        return ReadingChapterContentDto.builder()
                .bookId(book.getBookId())
                .chapterIndex(chapter.getChapterIndex())
                .title(chapter.getTitle())
                .contentHtml(chapter.getContentHtml())
                .wordCount(chapter.getWordCount() != null ? chapter.getWordCount() : 0)
                .totalChapters(book.getTotalChapters() != null ? book.getTotalChapters() : 0)
                .build();
    }

    public ReadingBookSummaryDto updateProgress(String bookId, UpdateReadingProgressRequest request) {
        Long userId = SecurityUtils.requireUserId();
        ReadingBook book = requireOwnedBook(bookId, userId);
        int maxIdx = Math.max(0, (book.getTotalChapters() != null ? book.getTotalChapters() : 1) - 1);
        int safeChapterIndex = Math.min(Math.max(0, request.getChapterIndex()), maxIdx);
        BigDecimal safeScroll = request.getScrollProgress()
                .max(BigDecimal.ZERO)
                .min(BigDecimal.ONE)
                .setScale(4, RoundingMode.HALF_UP);
        LocalDateTime now = LocalDateTime.now();
        bookMapper.updateProgress(book.getBookId(), userId, safeChapterIndex, safeScroll, now);
        book.setCurrentChapterIndex(safeChapterIndex);
        book.setScrollProgress(safeScroll);
        book.setLastReadAt(now);
        return toSummaryDto(book);
    }

    @Transactional
    public void deleteBook(String bookId) {
        Long userId = SecurityUtils.requireUserId();
        ReadingBook book = requireOwnedBook(bookId, userId);
        chapterMapper.deleteByBookId(book.getBookId());
        bookMapper.deleteByBookIdAndUserId(book.getBookId(), userId);
    }

    public ReadingBook requireOwnedBook(String bookId, Long userId) {
        return bookMapper.findByBookIdAndUserId(bookId, userId)
                .orElseThrow(() -> new BadRequestException("书籍不存在或无权访问"));
    }

    private ReadingBookSummaryDto persistParsedDocument(Long userId, ParsedReadingDocument doc) {
        if (CollectionUtils.isEmpty(doc.chapters())) {
            throw new BadRequestException("未提取到有效章节内容");
        }
        String bookId = UUID.randomUUID().toString();
        String coverTheme = pickCoverTheme(doc.title());
        LocalDateTime now = LocalDateTime.now();
        ReadingBook book = ReadingBook.builder()
                .bookId(bookId)
                .userId(userId)
                .title(truncate(doc.title(), 240, "Untitled Book"))
                .author(truncateNullable(doc.author(), 240))
                .format(doc.format())
                .coverTheme(coverTheme)
                .totalChapters(doc.chapters().size())
                .totalWords(doc.totalWords())
                .currentChapterIndex(0)
                .scrollProgress(BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP))
                .lastReadAt(now)
                .createdAt(now)
                .build();
        bookMapper.insert(book);

        for (int i = 0; i < doc.chapters().size(); i++) {
            ParsedReadingChapter parsedCh = doc.chapters().get(i);
            chapterMapper.insert(ReadingChapter.builder()
                    .bookId(bookId)
                    .chapterIndex(i)
                    .title(truncate(parsedCh.title(), 240, "Chapter " + (i + 1)))
                    .contentHtml(parsedCh.contentHtml())
                    .wordCount(parsedCh.wordCount())
                    .build());
        }
        return toSummaryDto(book);
    }

    private static ReadingBookSummaryDto toSummaryDto(ReadingBook book) {
        return ReadingBookSummaryDto.builder()
                .bookId(book.getBookId())
                .title(book.getTitle())
                .author(book.getAuthor())
                .format(book.getFormat())
                .coverTheme(book.getCoverTheme())
                .totalChapters(book.getTotalChapters() != null ? book.getTotalChapters() : 0)
                .totalWords(book.getTotalWords() != null ? book.getTotalWords() : 0)
                .currentChapterIndex(book.getCurrentChapterIndex() != null ? book.getCurrentChapterIndex() : 0)
                .scrollProgress(book.getScrollProgress() != null ? book.getScrollProgress() : BigDecimal.ZERO)
                .lastReadAt(book.getLastReadAt())
                .createdAt(book.getCreatedAt())
                .build();
    }

    private static String pickCoverTheme(String title) {
        int hash = title != null ? Math.abs(title.hashCode()) : 0;
        return COVER_THEMES.get(hash % COVER_THEMES.size());
    }

    private static String truncate(String text, int maxLen, String fallback) {
        if (text == null || text.isBlank()) {
            return fallback;
        }
        String trimmed = text.trim();
        return trimmed.length() > maxLen ? trimmed.substring(0, maxLen) : trimmed;
    }

    private static String truncateNullable(String text, int maxLen) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String trimmed = text.trim();
        return trimmed.length() > maxLen ? trimmed.substring(0, maxLen) : trimmed;
    }
}
