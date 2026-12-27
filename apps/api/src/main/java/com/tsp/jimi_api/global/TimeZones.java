package com.tsp.jimi_api.global;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Timezone helpers. Event times are exchanged as ISO-8601 strings: with an
 * offset when they name an instant, without one when they are a wall clock in
 * the user's zone.
 */
public final class TimeZones {

    private static final DateTimeFormatter WITH_OFFSET =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssxxx");

    private TimeZones() {
    }

    /** The zone for an IANA id, or {@code null} when absent or unknown. */
    public static ZoneId parse(final String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        try {
            return ZoneId.of(id.trim());
        } catch (DateTimeException e) {
            return null;
        }
    }

    /** Like {@link #parse}, falling back to the server zone (clients sending none). */
    public static ZoneId orDefault(final String id) {
        ZoneId zone = parse(id);
        return zone == null ? ZoneId.systemDefault() : zone;
    }

    /**
     * Reads a date-time string in {@code zone}: an offset, when present, fixes
     * the instant; otherwise the value is a wall clock in {@code zone}. Returns
     * {@code null} for dates without a time or unreadable values.
     */
    public static ZonedDateTime read(final String iso, final ZoneId zone) {
        if (iso == null || !iso.contains("T")) {
            return null;
        }
        try {
            return OffsetDateTime.parse(iso).atZoneSameInstant(zone);
        } catch (DateTimeException notAnInstant) {
            try {
                return LocalDateTime.parse(iso).atZone(zone);
            } catch (DateTimeException e) {
                return null;
            }
        }
    }

    /** The date of a date or date-time string, or {@code null} if unreadable. */
    public static LocalDate date(final String iso) {
        if (iso == null || iso.length() < 10) {
            return null;
        }
        try {
            return LocalDate.parse(iso.substring(0, 10));
        } catch (DateTimeException e) {
            return null;
        }
    }

    public static String format(final ZonedDateTime time) {
        return time.format(WITH_OFFSET);
    }
}
