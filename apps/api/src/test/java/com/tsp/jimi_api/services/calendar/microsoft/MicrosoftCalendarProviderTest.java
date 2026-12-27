package com.tsp.jimi_api.services.calendar.microsoft;

import com.tsp.jimi_api.configurations.MicrosoftOAuthProperties;
import com.tsp.jimi_api.records.CalendarEvent;
import com.tsp.jimi_api.records.EventDraft;
import com.tsp.jimi_api.services.CalendarAccountService;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MicrosoftCalendarProviderTest {

    private final MicrosoftApiClient api = mock(MicrosoftApiClient.class);
    private final MicrosoftCalendarProvider provider = new MicrosoftCalendarProvider(
            mock(CalendarAccountService.class), api, mock(MicrosoftOAuthProperties.class));

    private static final CalendarEvent EVENT = new CalendarEvent("ev1", "Gym",
            "2026-06-20T09:00:00", null, false, null, List.of(), null, null, null);

    private static EventDraft repeat(final String rule) {
        return new EventDraft(null, null, null, null, "Europe/Paris", null, List.of(), null,
                rule, null, null);
    }

    @Test
    void addingARecurrenceAnchorsItOnTheEventsOwnDay() {
        // 23:00 UTC is already the next day in Paris.
        when(api.getEvent("u1", "ev1")).thenReturn(new JSONObject(
                "{id: 'ev1', start: {dateTime: '2026-06-19T23:00:00', timeZone: 'UTC'}}"));
        when(api.patchEvent(eq("u1"), eq("ev1"), org.mockito.ArgumentMatchers.any()))
                .thenReturn(new JSONObject("{id: 'ev1'}"));

        provider.update("u1", "ev1", repeat("RRULE:FREQ=WEEKLY"));

        ArgumentCaptor<JSONObject> patch = ArgumentCaptor.forClass(JSONObject.class);
        verify(api).patchEvent(eq("u1"), eq("ev1"), patch.capture());
        JSONObject recurrence = patch.getValue().getJSONObject("recurrence");
        assertThat(recurrence.getJSONObject("range").getString("startDate")).isEqualTo("2026-06-20");
        assertThat(patch.getValue().has("start")).isFalse();
    }

    @Test
    void anOccurrenceOfASeriesCannotTakeARule() {
        when(api.getEvent("u1", "ev1")).thenReturn(new JSONObject("{type: 'occurrence'}"));

        assertThat(provider.supportsRecurrence("u1", EVENT, repeat("RRULE:FREQ=WEEKLY"))).isFalse();
    }

    @Test
    void aSingleEventTakesARule() {
        when(api.getEvent("u1", "ev1")).thenReturn(new JSONObject("{type: 'singleInstance'}"));

        assertThat(provider.supportsRecurrence("u1", EVENT, repeat("RRULE:FREQ=WEEKLY"))).isTrue();
        assertThat(provider.supportsRecurrence("u1", null, repeat("RRULE:FREQ=HOURLY"))).isFalse();
    }
}
