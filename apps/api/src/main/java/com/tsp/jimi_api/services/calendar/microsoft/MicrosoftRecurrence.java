package com.tsp.jimi_api.services.calendar.microsoft;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Translates an iCal RRULE into Graph's {@code patternedRecurrence}. A rule Graph
 * cannot express exactly yields an empty result rather than an approximation.
 *
 * @see <a href="https://learn.microsoft.com/graph/api/resources/recurrencepattern">recurrencePattern</a>
 */
final class MicrosoftRecurrence {

    private static final Pattern DAY = Pattern.compile("([+-]?\\d)?(MO|TU|WE|TH|FR|SA|SU)");
    private static final Map<String, String> INDEXES =
            Map.of("1", "first", "2", "second", "3", "third", "4", "fourth", "-1", "last");
    private static final Map<String, DayOfWeek> DAYS = Map.of(
            "MO", DayOfWeek.MONDAY, "TU", DayOfWeek.TUESDAY, "WE", DayOfWeek.WEDNESDAY,
            "TH", DayOfWeek.THURSDAY, "FR", DayOfWeek.FRIDAY, "SA", DayOfWeek.SATURDAY,
            "SU", DayOfWeek.SUNDAY);

    private MicrosoftRecurrence() {
    }

    static boolean isSupported(final String rrule) {
        // The start date only fills in values, it never decides what is supported.
        return rrule == null || toGraph(rrule, LocalDate.EPOCH, "UTC").isPresent();
    }

    static Optional<JSONObject> toGraph(final String rrule, final LocalDate start, final String timezone) {
        if (rrule == null || start == null) {
            return Optional.empty();
        }
        try {
            Map<String, String> parts = parts(rrule);
            JSONObject pattern = pattern(parts, start);
            JSONObject range = range(parts, start, timezone);
            if (pattern == null || !parts.isEmpty()) {
                return Optional.empty();
            }
            return Optional.of(new JSONObject().put("pattern", pattern).put("range", range));
        } catch (IllegalArgumentException | DateTimeException e) {
            return Optional.empty();
        }
    }

    private static Map<String, String> parts(final String rrule) {
        Map<String, String> parts = new HashMap<>();
        String rule = rrule.trim().toUpperCase(Locale.ROOT);
        if (rule.startsWith("RRULE:")) {
            rule = rule.substring(6);
        }
        for (String part : rule.split(";")) {
            String[] pair = part.split("=", 2);
            if (pair.length != 2 || parts.put(pair[0], pair[1]) != null) {
                throw new IllegalArgumentException("Malformed rule: " + rrule);
            }
        }
        return parts;
    }

    // Each part that is understood is removed; a leftover one means unsupported.
    private static JSONObject pattern(final Map<String, String> parts, final LocalDate start) {
        String frequency = String.valueOf(parts.remove("FREQ"));
        String rawInterval = parts.remove("INTERVAL");
        int interval = rawInterval == null ? 1 : positive(rawInterval);
        String byDay = parts.remove("BYDAY");
        String weekStart = parts.remove("WKST");
        JSONObject pattern = new JSONObject().put("interval", interval);

        return switch (frequency) {
            // "Every weekday" is a weekly pattern for Graph.
            case "DAILY" -> byDay == null ? pattern.put("type", "daily")
                    : interval == 1 ? weekly(pattern, byDay, weekStart, start) : null;
            case "WEEKLY" -> weekly(pattern, byDay, weekStart, start);
            case "MONTHLY" -> byDay == null
                    ? pattern.put("type", "absoluteMonthly").put("dayOfMonth", dayOfMonth(parts, start))
                    : relative(pattern.put("type", "relativeMonthly"), byDay, parts);
            case "YEARLY" -> {
                String month = parts.remove("BYMONTH");
                pattern.put("month", month == null ? start.getMonthValue() : positive(month));
                yield byDay == null
                        ? pattern.put("type", "absoluteYearly").put("dayOfMonth", dayOfMonth(parts, start))
                        : relative(pattern.put("type", "relativeYearly"), byDay, parts);
            }
            default -> null;
        };
    }

    private static int dayOfMonth(final Map<String, String> parts, final LocalDate start) {
        String day = parts.remove("BYMONTHDAY");
        return day == null ? start.getDayOfMonth() : positive(day);
    }

    private static JSONObject weekly(final JSONObject pattern, final String byDay,
                                     final String weekStart, final LocalDate start) {
        List<String> days = new ArrayList<>();
        if (byDay == null) {
            days.add(name(start.getDayOfWeek()));
        } else {
            for (String day : byDay.split(",")) {
                days.add(name(day(day)));
            }
        }
        return pattern.put("type", "weekly")
                .put("daysOfWeek", new JSONArray(days))
                .put("firstDayOfWeek", name(weekStart == null ? DayOfWeek.MONDAY : day(weekStart)));
    }

    /** "2MO", or "MO" with BYSETPOS=2: the second Monday. */
    private static JSONObject relative(final JSONObject pattern, final String byDay,
                                       final Map<String, String> parts) {
        Matcher day = DAY.matcher(byDay);
        if (!day.matches()) {
            return null;
        }
        String position = day.group(1) != null ? day.group(1) : parts.remove("BYSETPOS");
        String index = position == null ? null : INDEXES.get(position.replace("+", ""));
        return index == null ? null : pattern
                .put("daysOfWeek", new JSONArray().put(name(DAYS.get(day.group(2)))))
                .put("index", index);
    }

    private static JSONObject range(final Map<String, String> parts, final LocalDate start,
                                    final String timezone) {
        JSONObject range = new JSONObject()
                .put("startDate", start.toString())
                .put("recurrenceTimeZone", timezone);
        String count = parts.remove("COUNT");
        String until = parts.remove("UNTIL");
        if (count != null && until != null) {
            throw new IllegalArgumentException("COUNT and UNTIL are exclusive");
        }
        if (count != null) {
            return range.put("type", "numbered").put("numberOfOccurrences", positive(count));
        }
        if (until != null) {
            LocalDate end = LocalDate.parse(until.substring(0, Math.min(8, until.length())),
                    DateTimeFormatter.BASIC_ISO_DATE);
            return range.put("type", "endDate").put("endDate", end.toString());
        }
        return range.put("type", "noEnd");
    }

    private static int positive(final String value) {
        int number = Integer.parseInt(value);
        if (number <= 0) {
            throw new IllegalArgumentException("Not a positive number: " + value);
        }
        return number;
    }

    private static DayOfWeek day(final String code) {
        DayOfWeek day = DAYS.get(code);
        if (day == null) {
            throw new IllegalArgumentException("Unknown weekday: " + code);
        }
        return day;
    }

    private static String name(final DayOfWeek day) {
        return day.name().toLowerCase(Locale.ROOT);
    }
}
