package com.fyal.bookhub.rag.internal.search;

import com.fyal.bookhub.rag.internal.DTO.SearchHitDto;
import com.fyal.bookhub.rag.internal.ai.EmbeddingClient;
import com.fyal.bookhub.rag.internal.storage.RagBookRepository;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class ChunkSearcher {

    private final EmbeddingClient embeddings;
    private final RagBookRepository repository;

    ChunkSearcher(EmbeddingClient embeddings, RagBookRepository repository) {
        this.embeddings = embeddings;
        this.repository = repository;
    }

    public List<SearchHitDto> search(long bookId, String text, Integer maxChapterIndex, int limit) {
        float[] queryVector = embeddings.embedQuery(text);
        return repository.searchByEmbedding(bookId, queryVector, embeddings.modelName(), maxChapterIndex, limit);
    }
}