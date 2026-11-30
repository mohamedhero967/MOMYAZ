package com.momyaz.ai.repository;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.momyaz.ai.domain.MaterialChunk;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Dual-mode vector search adapter:
 * - On PostgreSQL: persists and queries native pgvector (vector(768), <=> cosine distance).
 * - On H2 (no-Docker local/test fallback): computes exact cosine similarity over embedding_json.
 */
@Service
public class VectorSearchService {

    private static final Logger log = LoggerFactory.getLogger(VectorSearchService.class);

    private final JdbcTemplate jdbcTemplate;
    private final MaterialChunkRepository chunkRepository;
    private final ObjectMapper objectMapper;
    private final boolean postgres;

    public VectorSearchService(
            DataSource dataSource,
            MaterialChunkRepository chunkRepository,
            ObjectMapper objectMapper) {
        this.jdbcTemplate = new JdbcTemplate(dataSource);
        this.chunkRepository = chunkRepository;
        this.objectMapper = objectMapper;
        this.postgres = detectPostgres(dataSource);
        log.info("VectorSearchService initialized (pgvector native mode = {})", this.postgres);
    }

    public boolean isPostgresMode() {
        return postgres;
    }

    public void updatePgVectorColumn(UUID chunkId, float[] embedding) {
        if (!postgres || embedding == null) {
            return;
        }
        String vectorLiteral = toVectorLiteral(embedding);
        jdbcTemplate.update(
                "UPDATE material_chunks SET embedding = CAST(? AS vector) WHERE id = ?",
                vectorLiteral, chunkId);
    }

    public List<ScoredChunk> searchCourseChunks(UUID courseId, List<UUID> materialIds, float[] queryEmbedding, int topK) {
        if (postgres) {
            return searchWithPgVector(courseId, materialIds, queryEmbedding, topK);
        }
        return searchInMemoryCosine(courseId, materialIds, queryEmbedding, topK);
    }

    private List<ScoredChunk> searchWithPgVector(UUID courseId, List<UUID> materialIds, float[] queryEmbedding, int topK) {
        String vectorLiteral = toVectorLiteral(queryEmbedding);
        StringBuilder sql = new StringBuilder("""
                SELECT c.id, c.material_id, m.original_filename, c.page_or_slide_number, c.location_label, c.content,
                       1 - (c.embedding <=> CAST(? AS vector)) AS score
                FROM material_chunks c
                JOIN course_materials m ON m.id = c.material_id
                WHERE c.course_id = ? AND c.embedding IS NOT NULL
                """);
        List<Object> params = new ArrayList<>();
        params.add(vectorLiteral);
        params.add(courseId);

        if (materialIds != null && !materialIds.isEmpty()) {
            sql.append(" AND c.material_id IN (");
            for (int i = 0; i < materialIds.size(); i++) {
                if (i > 0) sql.append(',');
                sql.append('?');
                params.add(materialIds.get(i));
            }
            sql.append(')');
        }
        sql.append(" ORDER BY c.embedding <=> CAST(? AS vector) LIMIT ?");
        params.add(vectorLiteral);
        params.add(topK);

        return jdbcTemplate.query(sql.toString(), (rs, rowNum) -> new ScoredChunk(
                UUID.fromString(rs.getString("id")),
                UUID.fromString(rs.getString("material_id")),
                rs.getString("original_filename"),
                rs.getInt("page_or_slide_number"),
                rs.getString("location_label"),
                rs.getString("content"),
                rs.getDouble("score")
        ), params.toArray());
    }

    private List<ScoredChunk> searchInMemoryCosine(UUID courseId, List<UUID> materialIds, float[] queryEmbedding, int topK) {
        List<MaterialChunk> chunks = (materialIds == null || materialIds.isEmpty())
                ? chunkRepository.findByCourseId(courseId)
                : chunkRepository.findByCourseIdAndMaterialIdIn(courseId, materialIds);

        List<ScoredChunk> scored = new ArrayList<>();
        for (MaterialChunk chunk : chunks) {
            if (chunk.getEmbeddingJson() == null) {
                continue;
            }
            float[] vec = parseEmbeddingJson(chunk.getEmbeddingJson());
            double sim = cosineSimilarity(queryEmbedding, vec);
            scored.add(new ScoredChunk(
                    chunk.getId(),
                    chunk.getMaterial().getId(),
                    chunk.getMaterial().getOriginalFilename(),
                    chunk.getPageOrSlideNumber(),
                    chunk.getLocationLabel(),
                    chunk.getContent(),
                    sim
            ));
        }
        scored.sort(Comparator.comparingDouble(ScoredChunk::score).reversed());
        return scored.size() > topK ? scored.subList(0, topK) : scored;
    }

    public String toEmbeddingJson(float[] embedding) {
        try {
            return objectMapper.writeValueAsString(embedding);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialize embedding", ex);
        }
    }

    private float[] parseEmbeddingJson(String json) {
        try {
            return objectMapper.readValue(json, float[].class);
        } catch (Exception ex) {
            return new float[0];
        }
    }

    private String toVectorLiteral(float[] embedding) {
        StringBuilder sb = new StringBuilder(embedding.length * 10);
        sb.append('[');
        for (int i = 0; i < embedding.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(embedding[i]);
        }
        sb.append(']');
        return sb.toString();
    }

    private double cosineSimilarity(float[] a, float[] b) {
        if (a.length == 0 || a.length != b.length) {
            return 0.0;
        }
        double dot = 0.0;
        double normA = 0.0;
        double normB = 0.0;
        for (int i = 0; i < a.length; i++) {
            dot += a[i] * b[i];
            normA += a[i] * a[i];
            normB += b[i] * b[i];
        }
        if (normA == 0.0 || normB == 0.0) {
            return 0.0;
        }
        return dot / (Math.sqrt(normA) * Math.sqrt(normB));
    }

    private boolean detectPostgres(DataSource dataSource) {
        try (Connection conn = dataSource.getConnection()) {
            String name = conn.getMetaData().getDatabaseProductName();
            return name != null && name.toLowerCase().contains("postgresql");
        } catch (Exception ex) {
            return false;
        }
    }

    public record ScoredChunk(
            UUID chunkId,
            UUID materialId,
            String filename,
            int pageOrSlideNumber,
            String locationLabel,
            String content,
            double score
    ) {}
}
