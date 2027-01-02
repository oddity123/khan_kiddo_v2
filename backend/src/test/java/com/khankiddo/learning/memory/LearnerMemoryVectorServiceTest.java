package com.khankiddo.learning.memory;

import com.khankiddo.learning.config.WeaknessMemoryProperties;
import com.khankiddo.learning.memory.domain.WeaknessMemory;
import com.khankiddo.learning.memory.enums.MemoryStatus;
import com.khankiddo.learning.memory.vector.LearnerMemoryVectorService;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.output.Response;
import dev.langchain4j.store.embedding.EmbeddingStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LearnerMemoryVectorServiceTest {

    @Mock
    private EmbeddingModel embeddingModel;
    @Mock
    private EmbeddingStore<TextSegment> embeddingStore;

    private LearnerMemoryVectorService service;

    @BeforeEach
    void setUp() {
        service = new LearnerMemoryVectorService(embeddingModel, embeddingStore, new WeaknessMemoryProperties());
    }

    @Test
    void upsertsActiveMemoryWithDeterministicId() {
        WeaknessMemory memory = WeaknessMemory.builder()
                .id(42L)
                .userId(7L)
                .title("spend + 时间后漏 -ing")
                .triggerCue("spend + 时间 + doing")
                .canonicalBad("I spent an hour to read.")
                .pointId("PAST_SIMPLE_DONE")
                .status(MemoryStatus.ACTIVE.name())
                .build();
        Embedding fakeEmbedding = Embedding.from(new float[]{0.1f, 0.2f});
        when(embeddingModel.embed(any(TextSegment.class))).thenReturn(Response.from(fakeEmbedding));

        service.syncAfterChange(memory);

        String expectedId = LearnerMemoryVectorService.deterministicPointId(42L);
        assertEquals(expectedId, LearnerMemoryVectorService.deterministicPointId(42L));
        verify(embeddingStore).addAll(eq(List.of(expectedId)), eq(List.of(fakeEmbedding)), any());
    }

    @Test
    void upsertsActiveAndMasteredMemoryAndRemovesArchivedWithoutEmbedding() {
        String archivedId = LearnerMemoryVectorService.deterministicPointId(99L);
        Embedding fakeEmbedding = Embedding.from(new float[]{0.1f, 0.2f});
        when(embeddingModel.embed(any(TextSegment.class))).thenReturn(Response.from(fakeEmbedding));

        service.syncAfterChange(WeaknessMemory.builder()
                .id(99L).userId(7L).status(MemoryStatus.ARCHIVED.name()).build());
        service.remove(99L);
        verify(embeddingModel, never()).embed(any(TextSegment.class));
        verify(embeddingStore, times(2)).remove(archivedId);

        service.syncAfterChange(WeaknessMemory.builder()
                .id(100L).userId(7L).title("已掌握微习惯").status(MemoryStatus.MASTERED.name()).build());
        verify(embeddingModel, times(1)).embed(any(TextSegment.class));
        verify(embeddingStore).addAll(
                eq(List.of(LearnerMemoryVectorService.deterministicPointId(100L))),
                eq(List.of(fakeEmbedding)),
                any());
    }
}
