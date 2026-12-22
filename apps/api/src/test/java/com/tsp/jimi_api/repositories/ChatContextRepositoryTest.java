package com.tsp.jimi_api.repositories;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class ChatContextRepositoryTest {

    /** The scheduled purge calls it outside any transaction. */
    @Test
    void purgeQueryIsTransactional() throws NoSuchMethodException {
        assertThat(ChatContextRepository.class
                .getMethod("deleteByUpdatedAtBefore", Instant.class)
                .isAnnotationPresent(Transactional.class)).isTrue();
    }
}
