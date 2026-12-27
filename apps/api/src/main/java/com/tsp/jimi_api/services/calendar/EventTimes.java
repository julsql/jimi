package com.tsp.jimi_api.services.calendar;

import com.tsp.jimi_api.global.TimeZones;
import com.tsp.jimi_api.records.CalendarEvent;
import com.tsp.jimi_api.records.EventDraft;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;

/** Fills in the start/end a user implied but did not state. */
public final class EventTimes {

    private static final DateTimeFormatter LOCAL = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");

    private EventTimes() {
    }

    /** A new event without an end lasts one hour, or one day when all-day. */
    public static EventDraft withDefaultEnd(final EventDraft draft) {
        if (draft.start() == null) {
            return draft;
        }
        if (draft.isAllDay() || !draft.start().contains("T")) {
            LocalDate start = TimeZones.date(draft.start());
            LocalDate end = TimeZones.date(draft.end());
            if (start == null || (end != null && end.isAfter(start))) {
                return draft;
            }
            return draft.withTimes(start.toString(), start.plusDays(1).toString());
        }
        if (draft.end() != null) {
            return draft;
        }
        ZoneId zone = TimeZones.orDefault(draft.timezone());
        ZonedDateTime start = TimeZones.read(draft.start(), zone);
        return start == null ? draft
                : draft.withTimes(draft.start(), start.plusHours(1).format(LOCAL));
    }

    private static EventDraft toAllDay(final CalendarEvent current, final EventDraft changes) {
        LocalDate first = TimeZones.date(current.start());
        if (first == null) {
            return changes;
        }
        LocalDate last = TimeZones.date(current.end());
        LocalDate end = last == null || !last.isAfter(first) ? first.plusDays(1) : last.plusDays(1);
        return changes.withTimes(first.toString(), end.toString());
    }

    /**
     * Completes an edit that moves an event: a new day without a time keeps the
     * current time, and a new start without an end keeps the current duration.
     */
    public static EventDraft reschedule(final CalendarEvent current, final EventDraft changes,
                                        final ZoneId userZone) {
        if (current == null) {
            return changes;
        }
        if (changes.start() == null) {
            return changes.isAllDay() && !current.allDay() ? toAllDay(current, changes) : changes;
        }
        ZoneId zone = changes.timezone() == null ? userZone : TimeZones.orDefault(changes.timezone());
        if (current.allDay()) {
            LocalDate from = TimeZones.date(current.start());
            LocalDate to = TimeZones.date(current.end());
            LocalDate start = TimeZones.date(changes.start());
            if (changes.end() != null || changes.start().contains("T")) {
                return changes.start().contains("T") ? withDefaultEnd(changes) : changes;
            }
            return from == null || to == null || start == null ? changes
                    : changes.withTimes(changes.start(),
                            start.plusDays(ChronoUnit.DAYS.between(from, to)).toString());
        }
        ZonedDateTime from = TimeZones.read(current.start(), userZone);
        if (from == null) {
            return changes;
        }
        String newStart = changes.start();
        if (!newStart.contains("T") && !Boolean.TRUE.equals(changes.allDay())) {
            LocalDate day = TimeZones.date(newStart);
            if (day == null) {
                return changes;
            }
            newStart = LocalDateTime.of(day, from.withZoneSameInstant(zone).toLocalTime()).format(LOCAL);
        }
        ZonedDateTime to = TimeZones.read(current.end(), userZone);
        ZonedDateTime start = TimeZones.read(newStart, zone);
        String end = changes.end();
        if (end == null && to != null && start != null) {
            end = start.plus(Duration.between(from, to)).format(LOCAL);
        }
        return changes.withTimes(newStart, end);
    }
}
