package com.tsp.jimi_api.services;

import com.tsp.jimi_api.records.ChatApiRequest;
import com.tsp.jimi_api.records.ChatApiResponse;
import com.tsp.jimi_api.services.calendar.CalendarService;
import com.tsp.jimi_api.services.calendar.local.LocalDbCalendarProvider;
import com.tsp.jimi_api.support.FakeLlmClient;
import com.tsp.jimi_api.support.InMemoryAgendaRepository;
import com.tsp.jimi_api.support.InMemoryAppUserRepository;
import com.tsp.jimi_api.support.InMemoryChatContextRepository;
import com.tsp.jimi_api.support.InMemoryConversationRepository;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The app's start-up probe: same user id for every install. */
class ChatProbeTest {

    @Test
    void theStartUpProbe_storesNeitherActivityNorMemory() {
        FakeLlmClient llm = new FakeLlmClient();
        InMemoryAppUserRepository users = new InMemoryAppUserRepository();
        InMemoryChatContextRepository contexts = new InMemoryChatContextRepository();
        LocalDbCalendarProvider local = new LocalDbCalendarProvider(new InMemoryAgendaRepository());
        ChatService chatService = new ChatService(llm,
                new ConversationService(new InMemoryConversationRepository(), contexts),
                new CalendarService(List.of(local), local),
                new UserActivityService(users));
        llm.enqueue("""
                { "category": "OTHER", "response": "Hi" }
                """);

        ChatApiResponse response = chatService.handle(
                new ChatApiRequest("__healthcheck__", "ping", null, false, "Europe/Paris"));

        assertThat(response.message()).isEqualTo("Hi");
        assertThat(users.count()).isZero();
        assertThat(contexts.count()).isZero();
    }
}
