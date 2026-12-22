package com.tsp.jimi_api.services.llm;

import com.tsp.jimi_api.configurations.LlmProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.anything;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class OpenAiCompatibleLlmClientTest {

    private MockRestServiceServer server;
    private OpenAiCompatibleLlmClient client;

    @BeforeEach
    void setUp() {
        RestTemplate restTemplate = new RestTemplate();
        server = MockRestServiceServer.bindTo(restTemplate).build();
        LlmProperties properties = new LlmProperties();
        properties.setApiKey("test-key");
        client = new OpenAiCompatibleLlmClient(properties, restTemplate);
    }

    private static HttpHeaders noWait() {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.RETRY_AFTER, "0");
        return headers;
    }

    @Test
    void retriesAfterTooManyRequests() {
        server.expect(anything()).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).headers(noWait()));
        server.expect(anything()).andRespond(withSuccess(
                "{\"choices\":[{\"message\":{\"content\":\"ok\"}}]}", MediaType.APPLICATION_JSON));

        assertThat(client.complete("system", List.of())).isEqualTo("ok");
        server.verify();
    }

    @Test
    void givesUpAfterTwoRetries() {
        server.expect(ExpectedCount.times(3), anything())
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).headers(noWait()));

        assertThatThrownBy(() -> client.complete("system", List.of()))
                .isInstanceOf(LlmException.class)
                .hasMessageContaining("429");
        server.verify();
    }

    @Test
    void retryDelayIsBounded() {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.RETRY_AFTER, "600");

        assertThat(OpenAiCompatibleLlmClient.retryDelay(headers, 0)).isEqualTo(Duration.ofSeconds(5));
        assertThat(OpenAiCompatibleLlmClient.retryDelay(null, 1)).isEqualTo(Duration.ofSeconds(2));
    }
}
