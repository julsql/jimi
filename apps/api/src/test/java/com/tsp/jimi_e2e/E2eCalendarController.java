package com.tsp.jimi_e2e;

import com.tsp.jimi_api.records.CalendarEvent;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.ZoneOffset;
import java.util.List;

/** Lets the tests check what really reached the calendar. */
@RestController
class E2eCalendarController {

    private final E2eCalendarProvider calendar;

    E2eCalendarController(final E2eCalendarProvider calendar) {
        this.calendar = calendar;
    }

    @GetMapping("/e2e/events")
    List<CalendarEvent> events(@RequestParam("userId") final String userId) {
        return calendar.findEvents(userId, null, null, ZoneOffset.UTC);
    }
}
