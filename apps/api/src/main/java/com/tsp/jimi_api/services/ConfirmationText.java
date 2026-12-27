package com.tsp.jimi_api.services;

import com.tsp.jimi_api.global.Messages;
import com.tsp.jimi_api.global.TimeZones;
import com.tsp.jimi_api.records.CalendarEvent;
import com.tsp.jimi_api.records.EventDraft;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Human-readable, localised rendering of what the user is about to confirm. */
final class ConfirmationText {

    private ConfirmationText() {
    }

    /** "\"Lunch\" (Saturday 20 June 2026 at 13:00, Café X)". */
    static String event(final String lang, final CalendarEvent event) {
        List<String> details = new ArrayList<>();
        if (event.start() != null) {
            details.add(when(lang, event.start(), event.allDay()));
        }
        if (event.location() != null && !event.location().isBlank()) {
            details.add(event.location());
        }
        String title = "\"" + (event.title() == null
                ? Messages.get(lang, Messages.Key.UNTITLED) : event.title()) + "\"";
        return details.isEmpty() ? title : title + " (" + String.join(", ", details) + ")";
    }

    /** One line per changed field, empty when there is nothing to show. */
    static String changes(final String lang, final EventDraft draft, final ZoneId userZone) {
        boolean allDay = draft.isAllDay();
        StringBuilder lines = new StringBuilder();
        line(lines, lang, Messages.Key.FIELD_TITLE, draft.title());
        line(lines, lang, Messages.Key.FIELD_START,
                draft.start() == null ? null : when(lang, draft.start(), allDay));
        line(lines, lang, Messages.Key.FIELD_END,
                draft.end() == null ? null : when(lang, end(draft), allDay));
        if (draft.allDay() != null) {
            line(lines, lang, Messages.Key.FIELD_ALL_DAY,
                    Messages.get(lang, allDay ? Messages.Key.YES : Messages.Key.NO));
        }
        // The user's own zone is implicit; only another one is worth showing.
        ZoneId zone = TimeZones.parse(draft.timezone());
        if (zone != null && !zone.equals(userZone)) {
            line(lines, lang, Messages.Key.FIELD_TIMEZONE, zone.getId());
        }
        line(lines, lang, Messages.Key.FIELD_LOCATION, draft.location());
        line(lines, lang, Messages.Key.FIELD_DESCRIPTION, draft.description());
        line(lines, lang, Messages.Key.FIELD_ATTENDEES,
                draft.attendees().isEmpty() ? null : String.join(", ", draft.attendees()));
        line(lines, lang, Messages.Key.FIELD_RECURRENCE, recurrence(lang, draft.recurrence()));
        line(lines, lang, Messages.Key.FIELD_REMINDER, draft.reminderMinutes() == null ? null
                : Messages.get(lang, Messages.Key.MINUTES_BEFORE, draft.reminderMinutes()));
        if (draft.type() != null) {
            line(lines, lang, Messages.Key.FIELD_TYPE, switch (draft.type()) {
                case PRO -> Messages.get(lang, Messages.Key.TYPE_PRO);
                case PERSONAL -> Messages.get(lang, Messages.Key.TYPE_PERSONAL);
                default -> null;
            });
        }
        return lines.isEmpty() ? "" : "\n" + Messages.get(lang, Messages.Key.UPDATE_DETAILS) + lines;
    }

    private static void line(final StringBuilder sb, final String lang, final Messages.Key label,
                             final String value) {
        if (value != null && !value.isBlank()) {
            sb.append("\n- ").append(Messages.get(lang, label, value));
        }
    }

    /** All-day ends are exclusive in calendars; show the last day instead. */
    private static String end(final EventDraft draft) {
        LocalDate start = TimeZones.date(draft.start());
        LocalDate end = TimeZones.date(draft.end());
        boolean exclusive = draft.isAllDay() && start != null && end != null && end.isAfter(start);
        return exclusive ? end.minusDays(1).toString() : draft.end();
    }

    private static boolean french(final String lang) {
        return lang != null && lang.trim().equalsIgnoreCase("fr");
    }

    private static String when(final String lang, final String iso, final boolean allDay) {
        Locale locale = french(lang) ? Locale.FRENCH : Locale.UK;
        DateTimeFormatter day = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", locale);
        // The wall clock carried by the string is already the one to show.
        ZonedDateTime time = allDay ? null : TimeZones.read(iso, offsetOf(iso));
        if (time != null) {
            return time.format(day) + (french(lang) ? " à " : " at ")
                    + time.format(DateTimeFormatter.ofPattern("HH:mm"));
        }
        LocalDate date = TimeZones.date(iso);
        return date == null ? iso : date.format(day);
    }

    private static ZoneId offsetOf(final String iso) {
        try {
            return java.time.OffsetDateTime.parse(iso).getOffset();
        } catch (java.time.DateTimeException e) {
            return java.time.ZoneOffset.UTC;
        }
    }

    private static String recurrence(final String lang, final String rule) {
        if (rule == null) {
            return null;
        }
        String upper = rule.toUpperCase(Locale.ROOT);
        for (String frequency : List.of("DAILY", "WEEKLY", "MONTHLY", "YEARLY")) {
            if (upper.contains("FREQ=" + frequency)) {
                return Messages.get(lang, Messages.Key.valueOf(frequency));
            }
        }
        return rule;
    }
}
