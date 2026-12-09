package com.fyal.bookhub.rag.internal.ai;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;

@Component
public class OpenAiCompatibleLlmClient implements LlmClient {

    private static final Logger log = LoggerFactory.getLogger(OpenAiCompatibleLlmClient.class);

    private static final int MAX_ATTEMPTS = 3;
    private static final int ERROR_EXCERPT_CHARS = 800;

    private final RestClient http;
    private final String apiKey;
    private final String model;
    private final int maxTokens;
    private final double temperature;
    private final long pauseUnitMs;

    @Autowired
    public OpenAiCompatibleLlmClient(
            @Value("${rag.llm.base-url:https://api.groq.com/openai/v1}") String baseUrl,
            @Value("${rag.llm.api-key:}") String apiKey,
            @Value("${rag.llm.model:openai/gpt-oss-120b}") String model,
            @Value("${rag.llm.max-tokens:1500}") int maxTokens,
            @Value("${rag.llm.temperature:0.2}") double temperature) {
        this(baseUrl, apiKey, model, maxTokens, temperature, 1000L);
    }

    OpenAiCompatibleLlmClient(String baseUrl, String apiKey, String model,
                              int maxTokens, double temperature, long pauseUnitMs) {
        this.apiKey = apiKey;
        this.model = model;
        this.maxTokens = maxTokens;
        this.temperature = temperature;
        this.pauseUnitMs = pauseUnitMs;

        HttpClient jdk = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(jdk);
        factory.setReadTimeout(Duration.ofSeconds(90));
        this.http = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
    }

    @Override
    public String modelName() {
        return model;
    }

    @Override
    public String complete(String systemPrompt, String userPrompt) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new LlmException("Не задан ключ языковой модели: переменная окружения LLM_API_KEY");
        }
        Map<String, Object> body = Map.of(
                "model", model,
                "temperature", temperature,
                "max_completion_tokens", maxTokens,
                "messages", List.of(
                        Map.of("role", "system", "content", systemPrompt),
                        Map.of("role", "user", "content", userPrompt)));

        for (int attempt = 1; ; attempt++) {
            try {
                ChatResponse response = http.post()
                        .uri("/chat/completions")
                        .header("Authorization", "Bearer " + apiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(body)
                        .retrieve()
                        .body(ChatResponse.class);
                return extractText(response);
            } catch (RestClientResponseException e) {
                int status = e.getStatusCode().value();
                boolean retryable = status == 429 || status >= 500;
                if (!retryable || attempt == MAX_ATTEMPTS) {
                    throw new LlmException("Языковая модель вернула " + status + ": "
                            + shorten(e.getResponseBodyAsString()), e);
                }
                long pause = (status == 429 ? 10 : 2) * attempt * pauseUnitMs;
                log.warn("LLM {} (попытка {}/{}), ждём {} мс", status, attempt, MAX_ATTEMPTS, pause);
                sleep(pause);
            } catch (ResourceAccessException e) {
                if (attempt == MAX_ATTEMPTS) {
                    throw new LlmException("Нет связи с языковой моделью: " + e.getMessage(), e);
                }
                sleep(2L * attempt * pauseUnitMs);
            }
        }
    }

    private String extractText(ChatResponse response) {
        if (response == null || response.choices() == null || response.choices().isEmpty()
                || response.choices().get(0).message() == null) {
            throw new LlmException("Языковая модель вернула пустой ответ");
        }
        String text = response.choices().get(0).message().content();
        if (text == null || text.isBlank()) {
            throw new LlmException("Модель вернула пустой текст (возможно, max-tokens ушли на рассуждения)");
        }
        return text.strip();
    }

    private void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new LlmException("Ожидание прервано", e);
        }
    }

    private String shorten(String s) {
        if (s == null) {
            return "";
        }
        return s.length() <= ERROR_EXCERPT_CHARS ? s : s.substring(0, ERROR_EXCERPT_CHARS) + "…";
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ChatResponse(List<Choice> choices) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Choice(Message message) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Message(String content) {
    }
}