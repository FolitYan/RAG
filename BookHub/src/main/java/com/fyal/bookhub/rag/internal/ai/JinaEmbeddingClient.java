package com.fyal.bookhub.rag.internal.ai;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Component
public class JinaEmbeddingClient implements EmbeddingClient {

    // 1. Изменено: URL под Jina AI
    private static final String BASE_URL = "https://api.jina.ai/v1";
    private static final int MAX_ATTEMPTS = 5;

    private final RestClient http;
    private final String apiKey;
    private final String model;
    private final int dimensions;
    private final int batchSize;

    JinaEmbeddingClient(@Value("${rag.embedding.api-key:}") String apiKey,
                          @Value("${rag.embedding.model:jina-embeddings-v3}") String model,
                          @Value("${rag.embedding.dimensions:1024}") int dimensions,
                          @Value("${rag.embedding.batch-size:50}") int batchSize) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());
        factory.setReadTimeout(Duration.ofSeconds(60));
        this.http = RestClient.builder().baseUrl(BASE_URL).requestFactory(factory).build();
        this.apiKey = apiKey;
        this.model = model;
        this.dimensions = dimensions;
        this.batchSize = Math.max(1, batchSize);
    }

    @Override
    public String modelName() {
        return model;
    }

    @Override
    public int dimensions() {
        return dimensions;
    }

    @Override
    public List<float[]> embedDocuments(List<String> texts) {
        List<float[]> result = new ArrayList<>(texts.size());
        for (int from = 0; from < texts.size(); from += batchSize) {
            List<String> batch = texts.subList(from, Math.min(from + batchSize, texts.size()));
            result.addAll(embed(batch, "retrieval.passage"));
        }
        return result;
    }

    @Override
    public float[] embedQuery(String text) {
        return embed(List.of(text), "retrieval.query").get(0);
    }

    private List<float[]> embed(List<String> texts, String taskType) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new EmbeddingException("Не задан ключ API для эмбеддингов: укажите переменную окружения JINA_API_KEY");
        }

        Map<String, Object> body = new HashMap<>();
        body.put("input", texts);
        body.put("model", model);
        body.put("task", taskType);
        body.put("dimensions", dimensions);

        JinaResponse response = post(body);

        if (response == null || response.data() == null || response.data().size() != texts.size()) {
            throw new EmbeddingException("API эмбеддингов вернул неожиданный ответ");
        }

        List<float[]> vectors = new ArrayList<>(texts.size());
        for (JinaItem item : response.data()) {
            int size = item.embedding() == null ? 0 : item.embedding().size();
            if (size != dimensions) {
                throw new EmbeddingException("Размер вектора от API (" + size + ") не равен ожидаемому (" + dimensions + ")");
            }
            float[] vector = new float[dimensions];
            for (int i = 0; i < dimensions; i++) {
                vector[i] = item.embedding().get(i).floatValue();
            }
            vectors.add(vector);
        }
        return vectors;
    }

    private JinaResponse post(Map<String, Object> body) {
        for (int attempt = 1; ; attempt++) {
            try {
                return http.post()
                        .uri("/embeddings")
                        .header("Authorization", "Bearer " + apiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(body)
                        .retrieve()
                        .body(JinaResponse.class);
            } catch (RestClientResponseException e) {
                int status = e.getStatusCode().value();
                boolean retryable = status == 429 || status >= 500;
                if (!retryable || attempt >= MAX_ATTEMPTS) {
                    throw new EmbeddingException(
                            "API эмбеддингов вернул ошибку " + status + ": " + shorten(e.getResponseBodyAsString()), e);
                }
            } catch (ResourceAccessException e) {
                if (attempt >= MAX_ATTEMPTS) {
                    throw new EmbeddingException("Нет связи с API эмбеддингов (проверьте VPN и интернет)", e);
                }
            }
            pause(attempt);
        }
    }

    private void pause(int attempt) {
        try {
            Thread.sleep(2000L * attempt); // Чуть уменьшил паузу, у Jina лимиты мягче
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new EmbeddingException("Ожидание перед повтором прервано", e);
        }
    }

    private static String shorten(String s) {
        if (s == null) {
            return "";
        }
        return s.length() > 300 ? s.substring(0, 300) : s;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record JinaResponse(List<JinaItem> data) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record JinaItem(List<Double> embedding) {
    }
}