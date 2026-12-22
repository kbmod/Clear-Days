package app.cleardays.tracker;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class Model {
    static final int[] MILESTONES = {1, 3, 7, 14, 30, 60, 90, 180, 365, 730, 1095, 1825, 3650};

    record Tracker(String id, String name, Instant start, int color, String motivation,
                   List<Reminder> reminders) {
        Tracker {
            reminders = Collections.unmodifiableList(new ArrayList<>(reminders));
        }

        Tracker withStart(Instant date, Instant now) {
            if (date.isAfter(now)) throw new IllegalArgumentException("Future sobriety date");
            return new Tracker(id, name, date, color, motivation, reminders);
        }

        Tracker withReminders(List<Reminder> updated) {
            return new Tracker(id, name, start, color, motivation, updated);
        }
    }

    record Elapsed(long days, int hours, int minutes) {
        static Elapsed between(Instant start, Instant end) {
            long minutes = Math.max(0, Duration.between(start, end).toMinutes());
            return new Elapsed(minutes / 1440, (int) (minutes / 60 % 24), (int) (minutes % 60));
        }

        String compact() {
            if (days > 0) return days + "d " + hours + "h " + minutes + "m";
            if (hours > 0) return hours + "h " + minutes + "m";
            return minutes + (minutes == 1 ? " minute" : " minutes");
        }
    }

    record Reminder(String id, Schedule schedule, Instant delivered) {
        Instant nextAfter(Instant after, ZoneId zone) {
            if (delivered != null) {
                if (schedule.repeat() == Repeat.ONCE) return null;
                if (delivered.isAfter(after)) after = delivered;
            }
            return schedule.nextAfter(after, zone);
        }
    }

    enum Repeat { DAILY, WEEKLY, ONCE }

    record Schedule(Repeat repeat, LocalDate date, LocalTime time, int weekdays) {
        Instant nextAfter(Instant after, ZoneId zone) {
            if (repeat == Repeat.ONCE) {
                Instant occurrence = date.atTime(time).atZone(zone).toInstant();
                return occurrence.isAfter(after) ? occurrence : null;
            }
            LocalDate first = after.atZone(zone).toLocalDate();
            for (int offset = 0; offset <= 7; offset++) {
                LocalDate day = first.plusDays(offset);
                int weekday = 1 << (day.getDayOfWeek().getValue() - 1);
                if (repeat == Repeat.DAILY || (weekdays & weekday) != 0) {
                    Instant occurrence = day.atTime(time).atZone(zone).toInstant();
                    if (occurrence.isAfter(after)) return occurrence;
                }
            }
            return null;
        }
    }

    private Model() {}
}
