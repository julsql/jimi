package com.tsp.jimi_api.services.calendar.microsoft;

import com.sun.net.httpserver.HttpServer;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Goes over real HTTP: a mocked request factory would hide an unsupported verb. */
class MicrosoftApiClientTest {

    @Test
    void patchEventReachesTheServerAsPatch() throws IOException {
        List<String> requests = new ArrayList<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            requests.add(exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath()
                    + " " + new String(exchange.getRequestBody().readAllBytes()));
            byte[] body = "{\"id\":\"ev1\"}".getBytes();
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            MicrosoftTokenStore tokens = mock(MicrosoftTokenStore.class);
            when(tokens.validAccessToken(anyString())).thenReturn("token");
            MicrosoftApiClient client = new MicrosoftApiClient(tokens,
                    "http://127.0.0.1:" + server.getAddress().getPort());

            JSONObject result = client.patchEvent("user", "ev1", new JSONObject().put("summary", "x"));

            assertEquals("ev1", result.getString("id"));
            assertEquals(List.of("PATCH /events/ev1 {\"summary\":\"x\"}"), requests);
        } finally {
            server.stop(0);
        }
    }
}
