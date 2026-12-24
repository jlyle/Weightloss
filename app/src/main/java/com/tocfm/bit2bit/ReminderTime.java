package com.tocfm.bit2bit;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;

/** Works out when the next reminder is due. No Android code, so it can be tested anywhere. */
final class ReminderTime {
    private ReminderTime() {}

    /**
     * The first moment after now that falls on the weekday (0 is Sunday) at the given time,
     * and not before the day the next weigh-in is due.
     */
    static ZonedDateTime next(ZonedDateTime now, long dueEpochDay, int weekday, int hour, int minute) {
        LocalDate day = now.toLocalDate();
        LocalDate due = LocalDate.ofEpochDay(dueEpochDay);
        if (due.isAfter(day)) {
            day = due;
        }
        while (day.getDayOfWeek().getValue() % 7 != weekday) {
            day = day.plusDays(1);
        }
        ZonedDateTime at = day.atTime(LocalTime.of(hour, minute)).atZone(now.getZone());
        return at.isAfter(now) ? at : day.plusDays(7).atTime(LocalTime.of(hour, minute)).atZone(now.getZone());
    }
}
