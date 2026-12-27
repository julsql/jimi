package com.tsp.jimi_api.services.auth;

/** The caller could not prove it owns the userId it acts on (HTTP 401). */
public class UnauthorizedException extends RuntimeException {

    public UnauthorizedException() {
        super("Missing or incorrect client key for this user.");
    }
}
