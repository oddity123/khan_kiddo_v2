package com.khankiddo.learning.reading.controller;

import com.khankiddo.learning.reading.dto.ReadingBookDetailDto;
import com.khankiddo.learning.reading.dto.ReadingBookSummaryDto;
import com.khankiddo.learning.reading.dto.ReadingChapterContentDto;
import com.khankiddo.learning.reading.dto.ReadingCollectRequest;
import com.khankiddo.learning.reading.dto.ReadingCollectedCardDto;
import com.khankiddo.learning.reading.dto.ReadingConfigDto;
import com.khankiddo.learning.reading.dto.ReadingLookupRequest;
import com.khankiddo.learning.reading.dto.ReadingLookupResponse;
import com.khankiddo.learning.reading.dto.UpdateReadingProgressRequest;
import com.khankiddo.learning.reading.lookup.ReadingLookupService;
import com.khankiddo.learning.reading.service.ReadingBookService;
import com.khankiddo.learning.reading.service.ReadingGrowthCardService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/reading")
@RequiredArgsConstructor
public class ReadingController {

    private final ReadingBookService bookService;
    private final ReadingLookupService lookupService;
    private final ReadingGrowthCardService growthCardService;

    @GetMapping("/config")
    public ReadingConfigDto config() {
        return bookService.getConfig();
    }

    @GetMapping("/books")
    public List<ReadingBookSummaryDto> listBooks() {
        return bookService.listBooks();
    }

    @PostMapping("/books/import")
    public ReadingBookSummaryDto importBook(@RequestParam("file") MultipartFile file) {
        return bookService.importBook(file);
    }

    @PostMapping("/books/sample")
    public ReadingBookSummaryDto importSampleBook() {
        return bookService.importSampleBook();
    }

    @GetMapping("/books/{bookId}")
    public ReadingBookDetailDto getBookDetail(@PathVariable String bookId) {
        return bookService.getBookDetail(bookId);
    }

    @GetMapping("/books/{bookId}/chapters/{chapterIndex}")
    public ReadingChapterContentDto getChapter(@PathVariable String bookId,
                                               @PathVariable int chapterIndex) {
        return bookService.getChapterContent(bookId, chapterIndex);
    }

    @PutMapping("/books/{bookId}/progress")
    public ReadingBookSummaryDto updateProgress(@PathVariable String bookId,
                                                @Valid @RequestBody UpdateReadingProgressRequest request) {
        return bookService.updateProgress(bookId, request);
    }

    @DeleteMapping("/books/{bookId}")
    public void deleteBook(@PathVariable String bookId) {
        bookService.deleteBook(bookId);
    }

    @PostMapping("/lookup")
    public ReadingLookupResponse lookup(@Valid @RequestBody ReadingLookupRequest request) {
        return lookupService.lookup(request);
    }

    @PostMapping("/collect")
    public ReadingCollectedCardDto collect(@Valid @RequestBody ReadingCollectRequest request) {
        return growthCardService.collect(request);
    }
}
