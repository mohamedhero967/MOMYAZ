package com.momyaz.ai.repository;

import com.momyaz.ai.domain.MaterialChunk;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MaterialChunkRepository extends JpaRepository<MaterialChunk, UUID> {
    void deleteByMaterialId(UUID materialId);
    List<MaterialChunk> findByCourseId(UUID courseId);
    List<MaterialChunk> findByCourseIdAndMaterialIdIn(UUID courseId, List<UUID> materialIds);
    List<MaterialChunk> findByMaterialIdOrderByChunkIndexAsc(UUID materialId);
}
