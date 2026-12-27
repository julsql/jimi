package com.tsp.jimi_api.services.calendar.microsoft;

import org.json.JSONObject;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;


/**
 * Thin authenticated HTTP layer over the Microsoft Graph calendar API. Pulls a
 * valid (auto-refreshed) access token from {@link MicrosoftTokenStore} for every
 * call. Uses RestTemplate to match the project's style.
 */
@Component
public class MicrosoftApiClient {

    private static final String DEFAULT_BASE = "https://graph.microsoft.com/v1.0/me";

    private final MicrosoftTokenStore tokens;
    private final String base;
    // The JDK client behind a default RestTemplate cannot send PATCH.
    private final RestTemplate restTemplate =
            new RestTemplate(new HttpComponentsClientHttpRequestFactory());

    @Autowired
    public MicrosoftApiClient(final MicrosoftTokenStore tokens) {
        this(tokens, DEFAULT_BASE);
    }

    MicrosoftApiClient(final MicrosoftTokenStore tokens, final String base) {
        this.tokens = tokens;
        this.base = base;
    }

    /** Events overlapping [from, to] via calendarView, returned in UTC. */
    public JSONObject listEvents(final String userId, final String fromIso, final String toIso) {
        String url = UriComponentsBuilder.fromUriString(base + "/calendarView")
                .queryParam("startDateTime", fromIso)
                .queryParam("endDateTime", toIso)
                .queryParam("$orderby", "start/dateTime")
                .queryParam("$top", 250)
                .toUriString();
        return new JSONObject(exchange(userId, HttpMethod.GET, url, null));
    }

    public JSONObject getEvent(final String userId, final String eventId) {
        return new JSONObject(exchange(userId, HttpMethod.GET, base + "/events/" + eventId, null));
    }

    public JSONObject insertEvent(final String userId, final JSONObject event) {
        return new JSONObject(exchange(userId, HttpMethod.POST, base + "/events", event.toString()));
    }

    public JSONObject patchEvent(final String userId, final String eventId, final JSONObject patch) {
        return new JSONObject(exchange(userId, HttpMethod.PATCH,
                base + "/events/" + eventId, patch.toString()));
    }

    public void deleteEvent(final String userId, final String eventId) {
        exchange(userId, HttpMethod.DELETE, base + "/events/" + eventId, null);
    }

    private String exchange(final String userId, final HttpMethod method,
                            final String url, final String body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(tokens.validAccessToken(userId));
        // Always read UTC: the mapper converts to each user's own timezone.
        headers.add("Prefer", "outlook.timezone=\"UTC\"");
        if (body != null) {
            headers.setContentType(MediaType.APPLICATION_JSON);
        }
        ResponseEntity<String> response = restTemplate.exchange(
                url, method, new HttpEntity<>(body, headers), String.class);
        return response.getBody();
    }
}
