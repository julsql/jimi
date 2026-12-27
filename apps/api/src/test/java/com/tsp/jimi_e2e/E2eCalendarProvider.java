package com.tsp.jimi_e2e;

import com.tsp.jimi_api.records.CalendarEvent;
import com.tsp.jimi_api.records.EventDraft;
import com.tsp.jimi_api.services.calendar.CalendarProvider;
import com.tsp.jimi_api.services.calendar.EventTimes;

import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** A calendar every user has connected, kept in memory. */
class E2eCalendarProvider implements CalendarProvider {

    private final Map<String, Map<String, CalendarEvent>> calendars = new ConcurrentHashMap<>();

    private Map<String, CalendarEvent> calendar(final String userId) {
        return calendars.computeIfAbsent(userId, id -> new ConcurrentHashMap<>());
    }

    @Override
    public String id() {
        return "e2e";
    }

    @Override
    public boolean isConnected(final String userId) {
        return true;
    }

    @Override
    public List<CalendarEvent> findEvents(final String userId, final String fromIso, final String toIso,
                                          final ZoneId zone) {
        return List.copyOf(calendar(userId).values());
    }

    @Override
    public CalendarEvent create(final String userId, final EventDraft draft) {
        EventDraft complete = EventTimes.withDefaultEnd(draft);
        CalendarEvent event = new CalendarEvent(UUID.randomUUID().toString(), complete.title(),
                complete.start(), complete.end(), complete.isAllDay(), complete.location(),
                complete.attendees(), complete.description(), complete.recurrence(), null);
        calendar(userId).put(event.id(), event);
        return event;
    }

    @Override
    public CalendarEvent update(final String userId, final String eventId, final EventDraft changes) {
        return calendar(userId).computeIfPresent(eventId, (id, event) -> new CalendarEvent(id,
                changes.title() == null ? event.title() : changes.title(),
                changes.start() == null ? event.start() : changes.start(),
                changes.end() == null ? event.end() : changes.end(),
                changes.allDay() == null ? event.allDay() : changes.isAllDay(),
                changes.location() == null ? event.location() : changes.location(),
                changes.attendees().isEmpty() ? event.attendees() : changes.attendees(),
                changes.description() == null ? event.description() : changes.description(),
                changes.recurrence() == null ? event.recurrence() : changes.recurrence(),
                event.url()));
    }

    @Override
    public void delete(final String userId, final String eventId) {
        calendar(userId).remove(eventId);
    }
}
