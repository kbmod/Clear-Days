package app.cleardays.tracker;

import org.junit.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;

import static app.cleardays.tracker.Model.*;
import static org.junit.Assert.*;

public class ModelTest {
    private static final ZoneId UTC = ZoneId.of("UTC");
    private static final LocalDate SATURDAY = LocalDate.of(2026, 11, 28);

    @Test
    public void cleanTimeMeasuresElapsedHoursAndMinutes() {
        Instant start = Instant.parse("2026-11-25T06:11:30Z");
        assertEquals(new Elapsed(3, 2, 5), Elapsed.between(start, Instant.parse("2026-11-28T08:17:00Z")));
        assertEquals(new Elapsed(0, 0, 0), Elapsed.between(start, start.minusSeconds(120)));
    }

    @Test
    public void dailyReminderKeepsItsLocalHourAcrossDaylightSaving() {
        Schedule morning = new Schedule(Repeat.DAILY, SATURDAY, LocalTime.of(9, 0), 0);
        ZoneId newYork = ZoneId.of("America/New_York");
        assertEquals(Instant.parse("2026-03-07T14:00:00Z"),
                morning.nextAfter(Instant.parse("2026-03-07T13:00:00Z"), newYork));
        assertEquals(Instant.parse("2026-03-08T13:00:00Z"),
                morning.nextAfter(Instant.parse("2026-03-07T14:00:00Z"), newYork));
    }

    @Test
    public void weeklyReminderAdvancesToNextSelectedDay() {
        Schedule mondayFriday = new Schedule(Repeat.WEEKLY, SATURDAY, LocalTime.of(17, 30), 0b0010001);
        assertEquals(Instant.parse("2026-11-30T17:30:00Z"),
                mondayFriday.nextAfter(Instant.parse("2026-11-28T19:00:00Z"), UTC));
        assertEquals(Instant.parse("2026-12-04T17:30:00Z"),
                mondayFriday.nextAfter(Instant.parse("2026-11-30T17:30:00Z"), UTC));
    }

    @Test
    public void oneTimeReminderUsesTheExactDateAndDoesNotRescheduleAfterDelivery() {
        Schedule once = new Schedule(Repeat.ONCE, SATURDAY, LocalTime.of(12, 10), 0);
        Instant occurrence = Instant.parse("2026-11-28T12:10:00Z");
        assertEquals(occurrence, once.nextAfter(occurrence.minusSeconds(1), UTC));
        assertNull(once.nextAfter(occurrence, UTC));
        assertNull(new Reminder("reminder", once, occurrence).nextAfter(occurrence.minusSeconds(1), UTC));
    }

    @Test
    public void recurringReminderDoesNotRepeatTheSameOccurrenceWhenTheClockMovesBack() {
        Schedule daily = new Schedule(Repeat.DAILY, SATURDAY, LocalTime.of(12, 10), 0);
        Instant delivered = Instant.parse("2026-11-28T12:10:00Z");
        Reminder reminder = new Reminder("reminder", daily, delivered);
        assertEquals(Instant.parse("2026-11-29T12:10:00Z"), reminder.nextAfter(delivered.minusSeconds(120), UTC));
    }
}
