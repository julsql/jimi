package com.tsp.jimi_api.services.calendar.microsoft;

import com.tsp.jimi_api.configurations.MicrosoftOAuthProperties;
import com.tsp.jimi_api.global.TimeZones;
import com.tsp.jimi_api.records.CalendarEvent;
import com.tsp.jimi_api.records.EventDraft;
import com.tsp.jimi_api.services.CalendarAccountService;
import com.tsp.jimi_api.services.calendar.CalendarProvider;
import com.tsp.jimi_api.services.calendar.EventTimes;
import org.json.JSONArray;
import org.json.JSONObject;
import org.springframework.stereotype.Component;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/**
 * {@link CalendarProvider} backed by the user's Outlook / Microsoft 365 calendar
 * via Microsoft Graph. Connected only when OAuth is configured AND the user has
 * linked a Microsoft account; otherwise falls back to NEEDS_CONNECTION.
 */
@Component
public class MicrosoftCalendarProvider implements CalendarProvider {

    private final CalendarAccountService accounts;
    private final MicrosoftApiClient api;
    private final MicrosoftOAuthProperties props;
    private final String defaultTimezone = ZoneId.systemDefault().getId();

    public MicrosoftCalendarProvider(final CalendarAccountService accounts,
                                     final MicrosoftApiClient api,
                                     final MicrosoftOAuthProperties props) {
        this.accounts = accounts;
        this.api = api;
        this.props = props;
    }

    @Override
    public String id() {
        return MicrosoftTokenStore.MICROSOFT;
    }

    @Override
    public boolean isConnected(final String userId) {
        return props.isConfigured() && accounts.isConnected(userId, id());
    }

    @Override
    public List<CalendarEvent> findEvents(final String userId, final String fromIso, final String toIso,
                                          final ZoneId zone) {
        JSONObject response = api.listEvents(userId, fromIso, toIso);
        List<CalendarEvent> events = new ArrayList<>();
        JSONArray items = response.optJSONArray("value");
        if (items != null) {
            for (int i = 0; i < items.length(); i++) {
                events.add(MicrosoftEventMapper.toCalendarEvent(items.getJSONObject(i), zone));
            }
        }
        return events;
    }

    @Override
    public boolean supportsRecurrence(final String userId, final CalendarEvent target,
                                      final EventDraft draft) {
        if (!MicrosoftRecurrence.isSupported(draft.recurrence())) {
            return false;
        }
        // calendarView lists occurrences; only the series master holds the rule.
        return target == null
                || !api.getEvent(userId, target.id()).optString("type").matches("occurrence|exception");
    }

    @Override
    public CalendarEvent create(final String userId, final EventDraft draft) {
        JSONObject created = api.insertEvent(userId,
                MicrosoftEventMapper.toGraphEvent(EventTimes.withDefaultEnd(draft), defaultTimezone));
        return MicrosoftEventMapper.toCalendarEvent(created);
    }

    @Override
    public CalendarEvent update(final String userId, final String eventId, final EventDraft changes) {
        JSONObject patch = MicrosoftEventMapper.toGraphEvent(changes, defaultTimezone);
        if (changes.recurrence() != null && changes.start() == null) {
            // Graph anchors a recurrence on a start date: keep the event's own.
            String timezone = changes.timezone() != null ? changes.timezone() : defaultTimezone;
            CalendarEvent current = MicrosoftEventMapper.toCalendarEvent(
                    api.getEvent(userId, eventId), TimeZones.orDefault(timezone));
            MicrosoftRecurrence.toGraph(changes.recurrence(), TimeZones.date(current.start()), timezone)
                    .ifPresent(recurrence -> patch.put("recurrence", recurrence));
        }
        JSONObject patched = api.patchEvent(userId, eventId, patch);
        return MicrosoftEventMapper.toCalendarEvent(patched);
    }

    @Override
    public void delete(final String userId, final String eventId) {
        api.deleteEvent(userId, eventId);
    }
}
