package com.khankiddo.learning.reading.service;

import com.khankiddo.learning.exception.BadRequestException;
import com.khankiddo.learning.growth.GrowthCardEvidenceSupport;
import com.khankiddo.learning.growth.GrowthCardReasonEvidence;
import com.khankiddo.learning.growth.GrowthCardSourceRefs;
import com.khankiddo.learning.growth.GrowthCardStore;
import com.khankiddo.learning.model.GrowthCard;
import com.khankiddo.learning.reading.dto.ReadingCollectRequest;
import com.khankiddo.learning.reading.dto.ReadingCollectedCardDto;
import com.khankiddo.learning.reading.dto.ReadingLookupRequest;
import com.khankiddo.learning.reading.dto.ReadingLookupResponse;
import com.khankiddo.learning.reading.dto.ReadingSentenceLookupDto;
import com.khankiddo.learning.reading.dto.ReadingWordLookupDto;
import com.khankiddo.learning.reading.lookup.ReadingLookupMode;
import com.khankiddo.learning.reading.lookup.ReadingLookupService;
import com.khankiddo.learning.reading.mapper.ReadingBookMapper;
import com.khankiddo.learning.reading.model.ReadingBook;
import com.khankiddo.learning.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ReadingGrowthCardService {

    private final ReadingBookMapper bookMapper;
    private final GrowthCardStore growthCardStore;
    private final ReadingLookupService lookupService;

    public ReadingCollectedCardDto collect(ReadingCollectRequest request) {
        Long userId = SecurityUtils.requireUserId();
        ReadingBook book = bookMapper.findByBookIdAndUserId(request.getBookId().trim(), userId)
                .orElseThrow(() -> new BadRequestException("书籍不存在或无权访问"));

        ReadingLookupMode mode = ReadingLookupMode.fromString(request.getMode());
        String front = request.getFront().trim().replaceAll("\\s+", " ");
        String contextSentence = StringUtils.hasText(request.getContextSentence())
                ? request.getContextSentence().trim().replaceAll("\\s+", " ")
                : front;

        String back = StringUtils.hasText(request.getBack()) ? request.getBack().trim() : null;
        String reason = StringUtils.hasText(request.getReason()) ? request.getReason().trim() : null;
        if (back == null) {
            LookupFallback fallback = resolveFallbackFromLookup(mode, front, contextSentence, book.getBookId());
            back = fallback.back();
            if (reason == null) {
                reason = fallback.reason();
            }
        }

        String type = mode == ReadingLookupMode.WORD ? "vocab" : "expression";
        String sourceAnalysisId = GrowthCardSourceRefs.readingAnalysisId(book.getBookId());
        String sourceRef = mode == ReadingLookupMode.WORD
                ? GrowthCardSourceRefs.readingWord(front, contextSentence)
                : GrowthCardSourceRefs.readingSentence(front);

        GrowthCard card = growthCardStore.persistNewOrGet(
                userId,
                type,
                front,
                back,
                sourceAnalysisId,
                sourceRef,
                GrowthCardReasonEvidence.toEvidenceJson(reason));

        String evidenceNote = buildEvidenceNote(book.getTitle(), request.getChapterTitle(), back);
        growthCardStore.saveEvidence(GrowthCardEvidenceSupport.fromReadingContext(
                userId,
                card.getCardId(),
                sourceAnalysisId,
                contextSentence,
                evidenceNote));

        return toCollectedDto(card);
    }

    public List<ReadingCollectedCardDto> listByBook(Long userId, String bookId) {
        String sourceAnalysisId = GrowthCardSourceRefs.readingAnalysisId(bookId);
        List<GrowthCard> cards = growthCardStore.listByAnalysis(userId, sourceAnalysisId);
        if (CollectionUtils.isEmpty(cards)) {
            return List.of();
        }
        return cards.stream()
                .map(ReadingGrowthCardService::toCollectedDto)
                .toList();
    }

    private LookupFallback resolveFallbackFromLookup(
            ReadingLookupMode mode,
            String front,
            String contextSentence,
            String bookId) {
        ReadingLookupRequest lookupReq = new ReadingLookupRequest();
        lookupReq.setMode(mode.wireValue());
        lookupReq.setText(front);
        lookupReq.setContextSentence(contextSentence);
        lookupReq.setBookId(bookId);

        ReadingLookupResponse resp = lookupService.lookup(lookupReq);
        if (mode == ReadingLookupMode.WORD && resp.getWordResult() != null) {
            return formatWordCard(resp.getWordResult());
        }
        if (mode == ReadingLookupMode.SENTENCE && resp.getSentenceResult() != null) {
            return formatSentenceCard(resp.getSentenceResult());
        }
        throw new BadRequestException("未能生成释义，请先查词后收藏");
    }

    static LookupFallback formatWordCard(ReadingWordLookupDto word) {
        String sensesText = CollectionUtils.isEmpty(word.getSenses())
                ? ""
                : word.getSenses().stream()
                .limit(2)
                .map(s -> (StringUtils.hasText(s.getPartOfSpeech()) ? s.getPartOfSpeech() + " " : "") + s.getMeaning())
                .collect(Collectors.joining("；"));
        String back = StringUtils.hasText(sensesText)
                ? sensesText
                : word.getContextMeaning();
        StringBuilder reason = new StringBuilder();
        if (StringUtils.hasText(word.getContextMeaning())) {
            reason.append("语境：").append(word.getContextMeaning());
        }
        if (!CollectionUtils.isEmpty(word.getCollocations())) {
            String collocations = word.getCollocations().stream()
                    .limit(3)
                    .map(c -> c.getPhrase() + "（" + c.getMeaning() + "）")
                    .collect(Collectors.joining("；"));
            if (!reason.isEmpty()) {
                reason.append("\n");
            }
            reason.append("搭配：").append(collocations);
        }
        return new LookupFallback(back, reason.toString());
    }

    static LookupFallback formatSentenceCard(ReadingSentenceLookupDto sentence) {
        String back = sentence.getTranslation();
        StringBuilder reason = new StringBuilder();
        if (!CollectionUtils.isEmpty(sentence.getPhrases())) {
            String phrases = sentence.getPhrases().stream()
                    .limit(3)
                    .map(p -> p.getPhrase() + "：" + p.getMeaning())
                    .collect(Collectors.joining("；"));
            reason.append("短语：").append(phrases);
        }
        if (StringUtils.hasText(sentence.getInsight())) {
            if (!reason.isEmpty()) {
                reason.append("\n");
            }
            reason.append("解读：").append(sentence.getInsight());
        }
        return new LookupFallback(back, reason.toString());
    }

    private static String buildEvidenceNote(String bookTitle, String chapterTitle, String back) {
        StringBuilder sb = new StringBuilder();
        if (StringUtils.hasText(bookTitle)) {
            sb.append("《").append(bookTitle.trim()).append("》");
        }
        if (StringUtils.hasText(chapterTitle)) {
            if (!sb.isEmpty()) {
                sb.append(" · ");
            }
            sb.append(chapterTitle.trim());
        }
        if (StringUtils.hasText(back)) {
            if (!sb.isEmpty()) {
                sb.append(" — ");
            }
            sb.append(back);
        }
        return sb.toString();
    }

    private static ReadingCollectedCardDto toCollectedDto(GrowthCard card) {
        return ReadingCollectedCardDto.builder()
                .cardId(card.getCardId())
                .type(card.getType())
                .front(card.getFront())
                .back(card.getBack())
                .reason(GrowthCardReasonEvidence.parseReason(card.getEvidenceJson()))
                .sourceRef(card.getSourceRef())
                .build();
    }

    record LookupFallback(String back, String reason) {
    }
}
