package com.tsp.jimi_api.services.calendar.microsoft;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class MicrosoftRecurrenceTest {

    // A Saturday.
    private static final LocalDate START = LocalDate.of(2026, 6, 20);

    private static JSONObject graph(final String rule) {
        return MicrosoftRecurrence.toGraph(rule, START, "Europe/Paris").orElseThrow();
    }

    private static void assertPattern(final String rule, final String expected) {
        assertThat(graph(rule).getJSONObject("pattern").similar(new JSONObject(expected)))
                .as(graph(rule).toString())
                .isTrue();
    }

    @Test
    void mapsDailyWeeklyMonthlyAndYearlyRules() {
        assertPattern("RRULE:FREQ=DAILY", "{type: 'daily', interval: 1}");
        assertPattern("RRULE:FREQ=WEEKLY;INTERVAL=2",
                "{type: 'weekly', interval: 2, daysOfWeek: ['saturday'], firstDayOfWeek: 'monday'}");
        assertPattern("RRULE:FREQ=DAILY;BYDAY=MO,TU",
                "{type: 'weekly', interval: 1, daysOfWeek: ['monday','tuesday'], firstDayOfWeek: 'monday'}");
        assertPattern("RRULE:FREQ=MONTHLY", "{type: 'absoluteMonthly', interval: 1, dayOfMonth: 20}");
        assertPattern("RRULE:FREQ=MONTHLY;BYDAY=-1FR",
                "{type: 'relativeMonthly', interval: 1, daysOfWeek: ['friday'], index: 'last'}");
        assertPattern("RRULE:FREQ=MONTHLY;BYDAY=MO;BYSETPOS=2",
                "{type: 'relativeMonthly', interval: 1, daysOfWeek: ['monday'], index: 'second'}");
        assertPattern("RRULE:FREQ=YEARLY",
                "{type: 'absoluteYearly', interval: 1, month: 6, dayOfMonth: 20}");
    }

    @Test
    void mapsTheEndOfTheSeries() {
        assertThat(graph("RRULE:FREQ=DAILY").getJSONObject("range").toMap())
                .containsEntry("type", "noEnd")
                .containsEntry("startDate", "2026-06-20")
                .containsEntry("recurrenceTimeZone", "Europe/Paris");
        assertThat(graph("RRULE:FREQ=DAILY;COUNT=3").getJSONObject("range").toMap())
                .containsEntry("type", "numbered")
                .containsEntry("numberOfOccurrences", 3);
        assertThat(graph("RRULE:FREQ=DAILY;UNTIL=20260701T000000Z").getJSONObject("range").toMap())
                .containsEntry("type", "endDate")
                .containsEntry("endDate", "2026-07-01");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "RRULE:FREQ=HOURLY", "RRULE:FREQ=MONTHLY;BYDAY=5MO", "RRULE:FREQ=MONTHLY;BYMONTHDAY=-1",
            "RRULE:FREQ=MONTHLY;BYDAY=MO,TU", "RRULE:FREQ=DAILY;BYHOUR=9",
            "RRULE:FREQ=WEEKLY;COUNT=0", "every monday"})
    void refusesWhatGraphCannotExpress(final String rule) {
        assertThat(MicrosoftRecurrence.isSupported(rule)).isFalse();
    }
}
