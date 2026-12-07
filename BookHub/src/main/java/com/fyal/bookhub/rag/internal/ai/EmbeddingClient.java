package com.fyal.bookhub.rag.internal.ai;

import java.util.List;

public interface EmbeddingClient {

    String modelName();

    int dimensions();

    List<float[]> embedDocuments(List<String> texts);

    float[] embedQuery(String text);
}