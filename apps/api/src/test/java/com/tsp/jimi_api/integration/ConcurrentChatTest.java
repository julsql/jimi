package com.tsp.jimi_api.integration;

import com.tsp.jimi_api.records.ChatApiRequest;
import com.tsp.jimi_api.repositories.AppUserRepository;
import com.tsp.jimi_api.repositories.ChatContextRepository;
import com.tsp.jimi_api.services.ChatService;
import com.tsp.jimi_api.services.auth.UserAuthService;
import com.tsp.jimi_api.services.llm.LlmClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * Simultaneous requests for one user against a real MariaDB, whose snapshot
 * isolation in-memory repositories cannot reproduce. Set {@code JIMI_TEST_DB_URL}
 * to a throwaway database (user and password "jimi") to run it.
 */
@EnabledIfEnvironmentVariable(named = "JIMI_TEST_DB_URL", matches = ".+")
@SpringBootTest(properties = {
        "spring.datasource.url=${JIMI_TEST_DB_URL}",
        "spring.datasource.username=jimi",
        "spring.datasource.password=jimi",
        "retention.enabled=false",
        "logging.level.org.springframework.jdbc.core=INFO"})
class ConcurrentChatTest {

    private static final int PARALLEL = 8;
    private static final int ROUNDS = 10;

    @MockitoBean
    private LlmClient llm;

    @Autowired
    private ChatService chatService;

    @Autowired
    private UserAuthService auth;

    @Autowired
    private AppUserRepository users;

    @Autowired
    private ChatContextRepository contexts;

    @Test
    void simultaneousMessagesOfOneUserAllSucceed() throws Exception {
        when(llm.complete(any(), any())).thenReturn("{\"category\": \"OTHER\", \"response\": \"Hi\"}");

        for (int round = 0; round < ROUNDS; round++) {
            String userId = UUID.randomUUID().toString();
            ChatApiRequest request = new ChatApiRequest(userId, "ping", null, false, "Europe/Paris");

            // First on a user without any row yet, then on existing rows.
            assertThat(failures(() -> chatService.handle(request))).isEmpty();
            assertThat(failures(() -> chatService.handle(request))).isEmpty();

            assertThat(users.findById(userId)).get()
                    .satisfies(u -> assertThat(u.getLastSeenAt()).isAfter(u.getFirstSeenAt()));
            assertThat(contexts.findById(userId)).get()
                    .satisfies(c -> assertThat(c.getHistoryJson()).contains("ping"));
        }
    }

    @Test
    void simultaneousFirstRequestsOfOneInstallAllClaimTheUser() throws Exception {
        String key = "k".repeat(64);

        for (int round = 0; round < ROUNDS; round++) {
            String userId = UUID.randomUUID().toString();

            assertThat(failures(() -> auth.require(userId, key))).isEmpty();
            assertThat(users.findById(userId)).get()
                    .satisfies(u -> assertThat(u.getSecretHash()).hasSize(64));
        }
    }

    private static List<String> failures(final Runnable action) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(PARALLEL);
        try {
            CyclicBarrier barrier = new CyclicBarrier(PARALLEL);
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < PARALLEL; i++) {
                futures.add(pool.submit(() -> {
                    barrier.await();
                    action.run();
                    return null;
                }));
            }
            List<String> failures = new ArrayList<>();
            for (Future<?> future : futures) {
                try {
                    future.get();
                } catch (java.util.concurrent.ExecutionException e) {
                    failures.add(String.valueOf(e.getCause()));
                }
            }
            return failures;
        } finally {
            pool.shutdownNow();
        }
    }
}
