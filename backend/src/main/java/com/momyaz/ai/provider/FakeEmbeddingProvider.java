package com.momyaz.ai.provider;

import com.momyaz.common.config.MomyazProperties;
import java.util.Locale;
import java.util.Set;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Deterministic hashed-token embedding provider for local development and integration tests.
 * Produces normalized 768-dimensional vectors where shared domain terms yield high cosine similarity
 * and unrelated queries yield near-zero similarity.
 */
@Component
@ConditionalOnProperty(name = "momyaz.ai.provider", havingValue = "fake", matchIfMissing = true)
public class FakeEmbeddingProvider implements EmbeddingProvider {

    private static final Set<String> STOP_WORDS = Set.of(
            "the", "and", "for", "with", "that", "this", "from", "are", "was", "were",
            "what", "how", "why", "when", "where", "does", "can", "about", "into", "your",
            "have", "has", "not", "but", "you", "all", "any", "its", "our", "out"
    );

    private final int dimensions;

    public FakeEmbeddingProvider(MomyazProperties properties) {
        this.dimensions = properties.getAi().getEmbeddingDimensions();
    }

    @Override
    public float[] embed(String text) {
        float[] vec = new float[dimensions];
        if (text == null || text.isBlank()) {
            return vec;
        }
        String[] tokens = text.toLowerCase(Locale.ROOT).split("[^a-z0-9]+");
        for (String token : tokens) {
            if (token.length() < 3 || STOP_WORDS.contains(token)) {
                continue;
            }
            int bucket = Math.floorMod(token.hashCode(), dimensions);
            vec[bucket] += 1.0f;
            if (token.length() >= 5) {
                String stem = token.substring(0, 5);
                int stemBucket = Math.floorMod(stem.hashCode() * 31, dimensions);
                vec[stemBucket] += 0.5f;
            }
        }
        double norm = 0.0;
        for (float v : vec) {
            norm += v * v;
        }
        if (norm > 0.0) {
            float invNorm = (float) (1.0 / Math.sqrt(norm));
            for (int i = 0; i < vec.length; i++) {
                vec[i] *= invNorm;
            }
        }
        return vec;
    }
}
