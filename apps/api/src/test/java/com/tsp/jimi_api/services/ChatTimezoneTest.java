package com.tsp.jimi_api.services;

import com.tsp.jimi_api.records.CalendarEvent;
import com.tsp.jimi_api.records.ChatApiRequest;
import com.tsp.jimi_api.records.ChatApiResponse;
import com.tsp.jimi_api.records.ConfirmRequest;
import com.tsp.jimi_api.services.calendar.CalendarService;
import com.tsp.jimi_api.services.calendar.local.LocalDbCalendarProvider;
import com.tsp.jimi_api.support.FakeCalendarProvider;
import com.tsp.jimi_api.support.FakeLlmClient;
import com.tsp.jimi_api.support.InMemoryAgendaRepository;
import com.tsp.jimi_api.support.InMemoryAppUserRepository;
import com.tsp.jimi_api.support.InMemoryChatContextRepository;
import com.tsp.jimi_api.support.InMemoryConversationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Edits must happen in the user's timezone, and be confirmed in plain words. */
class ChatTimezoneTest {

    private FakeLlmClient llm;
    private FakeCalendarProvider external;
    private ChatService chatService;

    @BeforeEach
    void setUp() {
        llm = new FakeLlmClient();
        external = new FakeCalendarProvider();
        LocalDbCalendarProvider local = new LocalDbCalendarProvider(new InMemoryAgendaRepository());
        chatService = new ChatService(llm,
                new ConversationService(new InMemoryConversationRepository(),
                        new InMemoryChatContextRepository()),
                new CalendarService(List.of(external, local), local),
                new UserActivityService(new InMemoryAppUserRepository()));
    }

    private static CalendarEvent event(final String start, final String end) {
        return new CalendarEvent("1", "Dentist", start, end, false, null, List.of(), null, null, null);
    }

    private ChatApiResponse edit(final String zone, final String language, final String newValue) {
        llm.enqueue("""
                { "category": "EDIT", "language": "%s",
                  "old_value": {"title": "dentist"}, "new_value": %s }
                """.formatted(language, newValue));
        return chatService.handle(new ChatApiRequest("u1", "move it", null, true, zone));
    }

    private void confirm(final ChatApiResponse proposal) {
        chatService.confirm(new ConfirmRequest("u1", proposal.conversationId(), true));
    }

    @ParameterizedTest
    @ValueSource(strings = {"America/Montreal", "Asia/Tokyo"})
    void confirmedEdit_keepsTheZoneOfTheUserWhoProposedIt(final String zone) {
        external.events = List.of(event("2026-06-20T09:00:00", "2026-06-20T09:30:00"));

        confirm(edit(zone, "en", "{\"start\": \"2026-06-21T15:00\"}"));

        assertThat(external.changes.get(0).timezone()).isEqualTo(zone);
        assertThat(external.changes.get(0).end()).isEqualTo("2026-06-21T15:30");
    }

    @Test
    void movingAcrossASpringForward_keepsTheRealDuration() {
        // Montreal skips 02:00-03:00 on 8 March 2026.
        external.events = List.of(event("2026-03-01T01:30:00", "2026-03-01T02:30:00"));

        confirm(edit("America/Montreal", "en", "{\"start\": \"2026-03-08T01:30\"}"));

        assertThat(external.changes.get(0).end()).isEqualTo("2026-03-08T03:30");
    }

    @Test
    void newDayWithoutATime_keepsTheTimeInTheUsersZone() {
        external.events = List.of(event("2026-06-20T13:00:00Z", "2026-06-20T14:00:00Z"));

        confirm(edit("Asia/Tokyo", "en", "{\"start\": \"2026-06-23\"}"));

        assertThat(external.changes.get(0).start()).isEqualTo("2026-06-23T22:00");
        assertThat(external.changes.get(0).end()).isEqualTo("2026-06-23T23:00");
    }

    @Test
    void confirmationIsReadableFrench_withoutJsonNorTheImplicitZone() {
        external.events = List.of(event("2026-06-20T09:00:00+09:00", "2026-06-20T10:00:00+09:00"));

        String message = edit("Asia/Tokyo", "fr",
                "{\"start\": \"2026-06-21T15:00\", \"location\": \"Café X\", \"reminder_minutes\": 30}")
                .message();

        assertThat(message)
                .contains("Modifier \"Dentist\" (samedi 20 juin 2026 à 09:00) ?")
                .contains("- Début : dimanche 21 juin 2026 à 15:00")
                .contains("- Fin : dimanche 21 juin 2026 à 16:00")
                .contains("- Lieu : Café X")
                .contains("- Rappel : 30 minutes avant")
                .doesNotContain("{", "Tokyo", "Fuseau");
    }

    @Test
    void confirmationShowsAZoneTheUserAskedFor() {
        external.events = List.of(event("2026-06-20T09:00:00", "2026-06-20T10:00:00"));

        String message = edit("Europe/Paris", "en",
                "{\"start\": \"2026-06-21T15:00\", \"timezone\": \"America/New_York\"}").message();

        assertThat(message).contains("- Timezone: America/New_York");
    }

    @Test
    void clientWithoutAZone_leavesItToTheServerDefault() {
        external.events = List.of(event("2026-06-20T09:00:00", "2026-06-20T10:00:00"));

        confirm(edit(null, "en", "{\"title\": \"Doctor\"}"));

        assertThat(external.changes.get(0).timezone()).isNull();
    }
}
