package com.fyal.bookhub.rag.internal.search;

import com.fyal.bookhub.rag.DTO.SearchHitDto;
import com.fyal.bookhub.rag.internal.ai.EmbeddingClient;
import com.fyal.bookhub.rag.internal.storage.RagBookRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;


@Component
public class ChunkSearcher {

    private static final Logger log = LoggerFactory.getLogger(ChunkSearcher.class);

    private static final int RRF_K = 60;
    private static final int MAX_WORDS = 10;
    private static final int MIN_WORD_LENGTH = 3;

    private final EmbeddingClient embeddings;
    private final RagBookRepository repository;

    ChunkSearcher(EmbeddingClient embeddings, RagBookRepository repository) {
        this.embeddings = embeddings;
        this.repository = repository;
    }

    public List<SearchHitDto> search(long bookId, String text, Integer maxChapterIndex, int limit) {
        int pool = Math.max(limit * 2, 20);

        float[] queryVector = embeddings.embedQuery(text);
        List<SearchHitDto> byMeaning =
                repository.searchByEmbedding(bookId, queryVector, embeddings.modelName(), maxChapterIndex, pool);

        List<SearchHitDto> byWords = List.of();
        String tsQuery = toTsQuery(text);
        if (!tsQuery.isEmpty()) {
            try {
                byWords = repository.searchByKeywords(bookId, tsQuery, maxChapterIndex, pool);
            } catch (RuntimeException e) {
                log.warn("Поиск по словам не удался, используем только векторный: {}", e.toString());
            }
        }
        return fuse(byMeaning, byWords, limit);
    }

    static String toTsQuery(String text) {
        Set<String> words = new LinkedHashSet<>();
        for (String w : text.toLowerCase().split("[^\\p{L}\\p{Nd}]+")) {
            if (w.length() >= MIN_WORD_LENGTH) {
                words.add(w);
            }
            if (words.size() >= MAX_WORDS) {
                break;
            }
        }
        return String.join(" | ", words);
    }

    static List<SearchHitDto> fuse(List<SearchHitDto> byMeaning, List<SearchHitDto> byWords, int limit) {
        Map<Long, Double> scores = new HashMap<>();
        Map<Long, SearchHitDto> hits = new HashMap<>();
        addRanks(byMeaning, scores, hits);
        addRanks(byWords, scores, hits);

        List<Long> keys = new ArrayList<>(scores.keySet());
        keys.sort((a, b) -> Double.compare(scores.get(b), scores.get(a)));

        List<SearchHitDto> result = new ArrayList<>();
        for (Long key : keys) {
            if (result.size() >= limit) {
                break;
            }
            SearchHitDto h = hits.get(key);
            result.add(new SearchHitDto(h.chapterIndex(), h.chunkIndex(), h.chapterTitle(), h.content(), scores.get(key)));
        }
        return result;
    }

    private static void addRanks(List<SearchHitDto> list, Map<Long, Double> scores, Map<Long, SearchHitDto> hits) {
        for (int rank = 0; rank < list.size(); rank++) {
            SearchHitDto h = list.get(rank);
            long key = h.chapterIndex() * 1_000_000L + h.chunkIndex();
            scores.merge(key, 1.0 / (RRF_K + rank + 1), Double::sum);
            hits.putIfAbsent(key, h);
        }
    }
}