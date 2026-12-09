package com.fyal.bookhub.rag.internal.ai;

public interface LlmClient {

    String modelName();

    String complete(String systemPrompt, String userPrompt);
}