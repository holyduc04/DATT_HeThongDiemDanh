package com.attendance.module.chatbot.service.client;

import java.util.List;

public interface EmbeddingClient {

    /**
     * Embed a single text chunk for knowledge storage / indexing.
     */
    float[] embedDocument(String text);

    /**
     * Embed a user query for similarity search / retrieval.
     */
    float[] embedQuery(String query);

    /**
     * Embed a batch of text chunks in a single HTTP request.
     */
    List<float[]> embedBatch(List<String> texts);

    int getDimension();

    String getProviderName();

    boolean isAvailable();
}
