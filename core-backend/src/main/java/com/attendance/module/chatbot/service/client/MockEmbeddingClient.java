package com.attendance.module.chatbot.service.client;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Slf4j
@Component
public class MockEmbeddingClient implements EmbeddingClient {

    private static final int DEFAULT_DIMENSION = 768;

    @Override
    public float[] embedDocument(String text) {
        return generateVector(text);
    }

    @Override
    public float[] embedQuery(String query) {
        return generateVector(query);
    }

    @Override
    public List<float[]> embedBatch(List<String> texts) {
        if (texts == null || texts.isEmpty()) {
            return Collections.emptyList();
        }
        List<float[]> result = new ArrayList<>(texts.size());
        for (String text : texts) {
            result.add(embedDocument(text));
        }
        return result;
    }

    @Override
    public int getDimension() {
        return DEFAULT_DIMENSION;
    }

    @Override
    public String getProviderName() {
        return "MOCK";
    }

    @Override
    public boolean isAvailable() {
        return true;
    }

    /**
     * Generates a deterministic non-negative N-gram bag-of-words vector normalized to unit length.
     * Uses bitmask & 0x7FFFFFFF to prevent negative buckets from Math.abs(Integer.MIN_VALUE).
     */
    private float[] generateVector(String text) {
        float[] vector = new float[DEFAULT_DIMENSION];
        if (text == null || text.isBlank()) {
            return vector;
        }

        String normalized = text.toLowerCase().replaceAll("[^\\p{L}\\p{Nd}\\s]", " ");
        String[] tokens = normalized.trim().split("\\s+");

        String prev = null;
        for (String token : tokens) {
            if (token.isBlank()) {
                continue;
            }
            int bucket = (token.hashCode() & 0x7FFFFFFF) % DEFAULT_DIMENSION;
            vector[bucket] += 1.0f;

            if (prev != null) {
                int biBucket = ((prev + "_" + token).hashCode() & 0x7FFFFFFF) % DEFAULT_DIMENSION;
                vector[biBucket] += 1.5f;
            }
            prev = token;
        }

        // Normalize to unit vector L2
        double sumSquares = 0.0;
        for (float v : vector) {
            sumSquares += v * v;
        }
        float norm = (float) Math.sqrt(sumSquares);
        if (norm > 0) {
            for (int i = 0; i < DEFAULT_DIMENSION; i++) {
                vector[i] /= norm;
            }
        }
        return vector;
    }
}
