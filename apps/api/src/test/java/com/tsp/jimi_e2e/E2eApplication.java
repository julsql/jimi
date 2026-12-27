package com.tsp.jimi_e2e;

import com.tsp.jimi_api.JimiApiApplication;
import org.springframework.boot.SpringApplication;

/**
 * The real API plus an in-memory calendar, for the end-to-end tests (see
 * {@code e2e/}). Lives in the test sources and outside the scanned package, so
 * it can never be part of a released image.
 */
public final class E2eApplication {

    private E2eApplication() {
    }

    public static void main(final String[] args) {
        SpringApplication.from(JimiApiApplication::main).with(E2eCalendarConfig.class).run(args);
    }
}
