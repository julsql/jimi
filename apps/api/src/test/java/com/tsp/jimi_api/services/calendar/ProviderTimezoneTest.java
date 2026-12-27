package com.tsp.jimi_api.services.calendar;

import com.tsp.jimi_api.records.CalendarEvent;
import com.tsp.jimi_api.records.EventDraft;
import com.tsp.jimi_api.services.calendar.caldav.CalDavICalMapper;
import com.tsp.jimi_api.services.calendar.google.GoogleEventMapper;
import com.tsp.jimi_api.services.calendar.microsoft.MicrosoftEventMapper;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;

import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ProviderTimezoneTest {

    private static final ZoneId TOKYO = ZoneId.of("Asia/Tokyo");
    private static final ZoneId MONTREAL = ZoneId.of("America/Montreal");

    private static EventDraft draft(final String start, final String end, final String zone,
                                    final String recurrence) {
        return new EventDraft("Call", start, end, null, zone, null, List.of(), null, recurrence,
                null, null);
    }

    @Test
    void googleTimesAreReadInTheUsersZone() {
        CalendarEvent event = GoogleEventMapper.toCalendarEvent(new JSONObject("""
                {"id":"1","start":{"dateTime":"2026-06-20T20:00:00+02:00"},
                 "end":{"dateTime":"2026-06-20T21:00:00+02:00"}}
                """), TOKYO);

        assertThat(event.start()).isEqualTo("2026-06-21T03:00:00+09:00");
    }

    @Test
    void outlookUtcTimesAreReadInTheUsersZone() {
        CalendarEvent event = MicrosoftEventMapper.toCalendarEvent(new JSONObject("""
                {"id":"1","start":{"dateTime":"2026-01-20T18:00:00.0000000","timeZone":"UTC"},
                 "end":{"dateTime":"2026-01-20T19:00:00.0000000","timeZone":"UTC"}}
                """), MONTREAL);

        assertThat(event.start()).isEqualTo("2026-01-20T13:00:00-05:00");
    }

    @Test
    void outlookAllDayDatesSurviveAShiftedMidnight() {
        CalendarEvent event = MicrosoftEventMapper.toCalendarEvent(new JSONObject("""
                {"id":"1","isAllDay":true,
                 "start":{"dateTime":"2026-06-19T22:00:00.0000000","timeZone":"UTC"},
                 "end":{"dateTime":"2026-06-20T22:00:00.0000000","timeZone":"UTC"}}
                """), ZoneId.of("Europe/Paris"));

        assertThat(event.start()).isEqualTo("2026-06-20");
        assertThat(event.end()).isEqualTo("2026-06-21");
    }

    @Test
    void caldavWritesTheInstant_followingDaylightSaving() {
        assertThat(CalDavICalMapper.toICalendar(draft("2026-01-20T13:00", null, "America/Montreal", null), "u"))
                .contains("DTSTART:20260120T180000Z");
        assertThat(CalDavICalMapper.toICalendar(draft("2026-07-20T13:00", null, "America/Montreal", null), "u"))
                .contains("DTSTART:20260720T170000Z");
    }

    @Test
    void caldavKeepsARecurringEventOnTheSameWallClock() {
        assertThat(CalDavICalMapper.toICalendar(
                draft("2026-01-20T13:00", null, "Asia/Tokyo", "RRULE:FREQ=WEEKLY"), "u"))
                .contains("DTSTART;TZID=Asia/Tokyo:20260120T130000");
    }

    @Test
    void caldavConvertsUtcAndTzidTimes_ignoringTheTimezoneBlock() {
        String ical = """
                BEGIN:VCALENDAR
                BEGIN:VTIMEZONE
                TZID:Europe/Paris
                BEGIN:STANDARD
                DTSTART:19701025T030000
                RRULE:FREQ=YEARLY
                END:STANDARD
                END:VTIMEZONE
                BEGIN:VEVENT
                UID:u
                DTSTART;TZID=Europe/Paris:20260120T130000
                DTEND:20260120T130000Z
                END:VEVENT
                END:VCALENDAR
                """;

        CalendarEvent event = CalDavICalMapper.toCalendarEvent(ical, TOKYO);

        assertThat(event.start()).isEqualTo("2026-01-20T21:00:00+09:00");
        assertThat(event.end()).isEqualTo("2026-01-20T22:00:00+09:00");
        assertThat(event.recurrence()).isNull();
    }

    @Test
    void caldavRenameKeepsTheOriginalTimezoneLines() {
        String ical = """
                BEGIN:VEVENT
                UID:u
                SUMMARY:Call
                DTSTART;TZID=Europe/Paris:20260120T130000
                DTEND;TZID=Europe/Paris:20260120T140000
                END:VEVENT
                """;
        EventDraft rename = new EventDraft("Sync", null, null, null, "Asia/Tokyo", null, List.of(),
                null, null, null, null);

        assertThat(CalDavICalMapper.applyChanges(ical, rename))
                .contains("SUMMARY:Sync")
                .contains("DTSTART;TZID=Europe/Paris:20260120T130000")
                .contains("DTEND;TZID=Europe/Paris:20260120T140000");
    }

    @Test
    void newEventsGetADefaultEnd() {
        assertThat(EventTimes.withDefaultEnd(draft("2026-06-20T23:30", null, "Asia/Tokyo", null)).end())
                .isEqualTo("2026-06-21T00:30");
        assertThat(EventTimes.withDefaultEnd(draft("2026-06-20", "2026-06-20", null, null)).end())
                .isEqualTo("2026-06-21");
    }
}
