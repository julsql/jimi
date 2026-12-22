package com.tsp.jimi_api.services.llm;

import com.tsp.jimi_api.configurations.LlmProperties;
import org.json.JSONArray;
import org.json.JSONObject;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;
import java.util.List;

/**
 * Calls any OpenAI-compatible /chat/completions endpoint.
 *
 * Defaults target Mistral AI's free tier (see {@link LlmProperties}). The
 * exact same code works against Groq, OpenRouter, Together, Ollama (in v1
 * mode), or OpenAI itself — only url / model / apiKey change.
 *
 * Get a free Mistral key at https://console.mistral.ai (phone verification
 * required, no credit card) and put it in .env as MISTRAL_API_KEY.
 */
@Component
public class OpenAiCompatibleLlmClient implements LlmClient {

    private static final int MAX_RETRIES = 2;
    private static final Duration MAX_DELAY = Duration.ofSeconds(5);

    private final LlmProperties properties;
    private final RestTemplate restTemplate;

    @Autowired
    public OpenAiCompatibleLlmClient(final LlmProperties properties) {
        this(properties, new RestTemplate());
    }

    OpenAiCompatibleLlmClient(final LlmProperties properties, final RestTemplate restTemplate) {
        this.properties = properties;
        this.restTemplate = restTemplate;
    }

    @Override
    public String complete(final String systemPrompt, final List<ChatMessage> history) {
        if (properties.getApiKey() == null || properties.getApiKey().isBlank()) {
            throw new IllegalStateException(
                    "LLM API key is missing. Set MISTRAL_API_KEY (or LLM_API_KEY) in your .env file.");
        }

        JSONObject body = new JSONObject();
        body.put("model", properties.getModel());
        body.put("temperature", properties.getTemperature());
        if (properties.isJsonMode()) {
            body.put("response_format", new JSONObject().put("type", "json_object"));
        }

        JSONArray messages = new JSONArray();
        messages.put(new JSONObject().put("role", "system").put("content", systemPrompt));
        for (ChatMessage message : history) {
            messages.put(new JSONObject().put("role", message.role()).put("content", message.content()));
        }
        body.put("messages", messages);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("Authorization", "Bearer " + properties.getApiKey());

        HttpEntity<String> request = new HttpEntity<>(body.toString(), headers);
        try {
            ResponseEntity<String> response = post(request);
            return extractContent(response.getBody());
        } catch (HttpClientErrorException e) {
            throw new LlmException("LLM call failed: " + e.getStatusCode() + " " + e.getResponseBodyAsString(), e);
        }
    }

    /** Retries on 429: free tiers throttle per second, so a short wait is usually enough. */
    private ResponseEntity<String> post(final HttpEntity<String> request) {
        for (int attempt = 0; ; attempt++) {
            try {
                return restTemplate.postForEntity(properties.getUrl(), request, String.class);
            } catch (HttpClientErrorException.TooManyRequests e) {
                if (attempt == MAX_RETRIES) {
                    throw e;
                }
                pause(retryDelay(e.getResponseHeaders(), attempt), e);
            }
        }
    }

    /** Retry-After (in seconds) when given, otherwise 1s then 2s; capped to keep the chat responsive. */
    static Duration retryDelay(final HttpHeaders headers, final int attempt) {
        String retryAfter = headers == null ? null : headers.getFirst(HttpHeaders.RETRY_AFTER);
        Duration delay = retryAfter != null && retryAfter.matches("\\d{1,6}")
                ? Duration.ofSeconds(Long.parseLong(retryAfter))
                : Duration.ofSeconds(1L << attempt);
        return delay.compareTo(MAX_DELAY) > 0 ? MAX_DELAY : delay;
    }

    private void pause(final Duration delay, final HttpClientErrorException cause) {
        try {
            Thread.sleep(delay.toMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw cause;
        }
    }

    private String extractContent(final String responseBody) {
        if (responseBody == null) {
            throw new LlmException("Empty LLM response.");
        }
        JSONObject json = new JSONObject(responseBody);
        JSONArray choices = json.optJSONArray("choices");
        if (choices == null || choices.isEmpty()) {
            throw new LlmException("LLM response had no choices: " + responseBody);
        }
        JSONObject message = choices.getJSONObject(0).getJSONObject("message");
        return message.getString("content");
    }
}
