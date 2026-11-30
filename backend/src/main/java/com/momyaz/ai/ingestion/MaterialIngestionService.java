package com.momyaz.ai.ingestion;

import com.momyaz.ai.domain.MaterialChunk;
import com.momyaz.ai.provider.EmbeddingProvider;
import com.momyaz.ai.repository.MaterialChunkRepository;
import com.momyaz.ai.repository.VectorSearchService;
import com.momyaz.common.storage.StorageService;
import com.momyaz.course.domain.CourseMaterial;
import com.momyaz.course.domain.IndexingStatus;
import com.momyaz.course.repository.CourseMaterialRepository;
import com.momyaz.course.service.MaterialChangedEvent;
import com.momyaz.course.service.MaterialService;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Service
public class MaterialIngestionService {

    private static final Logger log = LoggerFactory.getLogger(MaterialIngestionService.class);

    private final CourseMaterialRepository materialRepository;
    private final MaterialChunkRepository chunkRepository;
    private final StorageService storageService;
    private final DocumentParser documentParser;
    private final EmbeddingProvider embeddingProvider;
    private final VectorSearchService vectorSearchService;

    public MaterialIngestionService(
            CourseMaterialRepository materialRepository,
            MaterialChunkRepository chunkRepository,
            StorageService storageService,
            DocumentParser documentParser,
            EmbeddingProvider embeddingProvider,
            VectorSearchService vectorSearchService) {
        this.materialRepository = materialRepository;
        this.chunkRepository = chunkRepository;
        this.storageService = storageService;
        this.documentParser = documentParser;
        this.embeddingProvider = embeddingProvider;
        this.vectorSearchService = vectorSearchService;
    }

    @Async("momyazTaskExecutor")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onMaterialChanged(MaterialChangedEvent event) {
        indexMaterialNow(event.materialId());
    }

    /**
     * Idempotent, retry-safe material indexing: deletes stale chunks before inserting fresh ones.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public CourseMaterial indexMaterialNow(UUID materialId) {
        CourseMaterial material = materialRepository.findById(materialId).orElse(null);
        if (material == null) {
            return null;
        }

        // Always clear stale chunks first (safe on retry or material replacement).
        chunkRepository.deleteByMaterialId(materialId);
        chunkRepository.flush();

        if (!MaterialService.isIndexable(material.getOriginalFilename())) {
            material.setIndexingStatus(IndexingStatus.UNSUPPORTED);
            material.setIndexingError(null);
            material.setChunkCount(0);
            material.setIndexedAt(null);
            return materialRepository.save(material);
        }

        material.setIndexingStatus(IndexingStatus.PROCESSING);
        material.setIndexingError(null);
        materialRepository.saveAndFlush(material);

        try {
            byte[] bytes = storageService.getObject(material.getStorageKey());
            List<DocumentParser.ParsedChunk> parsedChunks = documentParser.parseAndChunk(
                    material.getOriginalFilename(), bytes);

            for (DocumentParser.ParsedChunk pc : parsedChunks) {
                float[] embedding = embeddingProvider.embed(pc.content());
                MaterialChunk chunk = new MaterialChunk();
                chunk.setMaterial(material);
                chunk.setCourse(material.getCourse());
                chunk.setChunkIndex(pc.chunkIndex());
                chunk.setPageOrSlideNumber(pc.pageOrSlideNumber());
                chunk.setLocationLabel(pc.locationLabel());
                chunk.setContent(pc.content());
                chunk.setEmbeddingJson(vectorSearchService.toEmbeddingJson(embedding));
                chunk = chunkRepository.saveAndFlush(chunk);
                vectorSearchService.updatePgVectorColumn(chunk.getId(), embedding);
            }

            material.setIndexingStatus(IndexingStatus.INDEXED);
            material.setIndexingError(null);
            material.setChunkCount(parsedChunks.size());
            material.setIndexedAt(Instant.now());
            return materialRepository.save(material);
        } catch (Exception ex) {
            log.error("Failed to index material {}: {}", materialId, ex.getMessage());
            material.setIndexingStatus(IndexingStatus.FAILED);
            material.setIndexingError(ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName());
            material.setChunkCount(0);
            return materialRepository.save(material);
        }
    }
}
