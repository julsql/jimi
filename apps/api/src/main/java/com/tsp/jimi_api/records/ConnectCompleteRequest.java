package com.tsp.jimi_api.records;

/** Request payload for {@code POST /connect/complete}. */
public record ConnectCompleteRequest(String userId, String pending) {
}
