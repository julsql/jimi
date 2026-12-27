package com.tsp.jimi_e2e;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

@TestConfiguration(proxyBeanMethods = false)
class E2eCalendarConfig {

    @Bean
    E2eCalendarProvider e2eCalendarProvider() {
        return new E2eCalendarProvider();
    }

    @Bean
    E2eCalendarController e2eCalendarController(final E2eCalendarProvider calendar) {
        return new E2eCalendarController(calendar);
    }
}
