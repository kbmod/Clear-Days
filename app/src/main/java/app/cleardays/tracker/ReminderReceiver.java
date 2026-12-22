package app.cleardays.tracker;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.util.Log;

import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

import static app.cleardays.tracker.Model.*;

public final class ReminderReceiver extends BroadcastReceiver {
    private static final String TAG = "ClearDays";
    private static final String CHANNEL = "clean_time";
    private static final String FIRE = "app.cleardays.tracker.REMIND";
    private static final String WHEN = "scheduled_time";
    static final String TRACKER_EXTRA = "open_tracker";

    @Override
    public void onReceive(Context context, Intent intent) {
        TrackerStore store = new TrackerStore(context);
        try {
            TrackerStore.State state = store.read();
            if (!FIRE.equals(intent.getAction())) {
                recover(context, state, true);
                return;
            }
            Uri address = intent.getData();
            if (address == null || address.getPathSegments().size() != 2) return;
            Tracker tracker = state.tracker(address.getPathSegments().get(0));
            if (tracker == null) return;
            String reminderId = address.getLastPathSegment();
            for (Reminder reminder : tracker.reminders()) {
                if (reminder.id().equals(reminderId)) {
                    deliver(context, store, state, tracker, reminder, intent.getLongExtra(WHEN, 0));
                    return;
                }
            }
        } catch (IllegalStateException error) {
            Log.e(TAG, "Could not update local reminders", error);
        }
    }

    static void recover(Context context, TrackerStore.State state, boolean replace) {
        for (Tracker tracker : state.trackers()) {
            for (Reminder reminder : tracker.reminders()) {
                Intent intent = alarmIntent(context, tracker.id(), reminder.id());
                if (replace || reminderPendingIntent(context, intent, PendingIntent.FLAG_NO_CREATE) == null) {
                    schedule(context, tracker.id(), reminder);
                }
            }
        }
    }

    static void schedule(Context context, String trackerId, Reminder reminder) {
        Instant next = reminder.nextAfter(Instant.now(), ZoneId.systemDefault());
        if (next == null) {
            cancelAlarm(context, trackerId, reminder.id());
            return;
        }
        Intent intent = alarmIntent(context, trackerId, reminder.id()).putExtra(WHEN, next.toEpochMilli());
        PendingIntent pending = reminderPendingIntent(context, intent, PendingIntent.FLAG_UPDATE_CURRENT);
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        if (canScheduleExactly(context)) {
            try {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.toEpochMilli(), pending);
                return;
            } catch (SecurityException revoked) {
                // Exact alarm access can change between checking and scheduling.
            }
        }
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.toEpochMilli(), pending);
    }

    static void cancel(Context context, String trackerId, String reminderId) {
        cancelAlarm(context, trackerId, reminderId);
        context.getSystemService(NotificationManager.class).cancel(reminderId, 1);
    }

    private static void cancelAlarm(Context context, String trackerId, String reminderId) {
        PendingIntent pending = reminderPendingIntent(context, alarmIntent(context, trackerId, reminderId),
                PendingIntent.FLAG_NO_CREATE);
        if (pending != null) {
            context.getSystemService(AlarmManager.class).cancel(pending);
            pending.cancel();
        }
    }

    static boolean canScheduleExactly(Context context) {
        if (Build.VERSION.SDK_INT < 31) return true;
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        try {
            return alarms != null && alarms.canScheduleExactAlarms();
        } catch (IllegalStateException | SecurityException error) {
            Log.w(TAG, "Could not check exact alarm access", error);
            return false;
        }
    }

    static void createChannel(Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null) return;
        NotificationChannel channel = new NotificationChannel(CHANNEL, "Clean time reminders",
                NotificationManager.IMPORTANCE_DEFAULT);
        channel.setDescription("Reminders you schedule in Clear Days");
        channel.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);
        try {
            manager.createNotificationChannel(channel);
        } catch (IllegalStateException | SecurityException error) {
            Log.w(TAG, "Could not create the reminders notification channel", error);
        }
    }

    static boolean notificationsEnabled(Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null) return false;
        try {
            NotificationChannel channel = manager.getNotificationChannel(CHANNEL);
            return manager.areNotificationsEnabled()
                    && (channel == null || channel.getImportance() != NotificationManager.IMPORTANCE_NONE);
        } catch (IllegalStateException | SecurityException error) {
            Log.w(TAG, "Could not check notification access", error);
            return false;
        }
    }

    private void deliver(Context context, TrackerStore store, TrackerStore.State state, Tracker tracker,
                         Reminder reminder, long when) {
        Instant occurrence = Instant.ofEpochMilli(when);
        Instant now = Instant.now();
        if (occurrence.isAfter(now) || !occurrence.equals(reminder.nextAfter(occurrence.minusMillis(1),
                ZoneId.systemDefault()))) {
            schedule(context, tracker.id(), reminder);
            return;
        }
        Reminder recorded = new Reminder(reminder.id(), reminder.schedule(), occurrence);
        List<Reminder> updated = new ArrayList<>(tracker.reminders());
        updated.set(updated.indexOf(reminder), recorded);
        if (!store.saveTracker(tracker.withReminders(updated))) {
            schedule(context, tracker.id(), reminder);
            return;
        }

        schedule(context, tracker.id(), recorded);
        createChannel(context);
        if (!notificationsEnabled(context)) return;
        Intent open = new Intent(context, MainActivity.class)
                .setData(address(tracker.id(), reminder.id()))
                .putExtra(TRACKER_EXTRA, tracker.id())
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent tap = PendingIntent.getActivity(context, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        String body = state.detailedNotifications()
                ? tracker.name() + " · " + Elapsed.between(tracker.start(), now).compact() + " clean"
                : "Take a moment to check in on your progress.";
        Notification publicVersion = new Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification).setContentTitle(context.getString(R.string.app_name))
                .setContentText("You have a reminder.").build();
        Notification notification = new Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(context.getString(R.string.app_name))
                .setContentText(body)
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setPublicVersion(publicVersion)
                .setContentIntent(tap)
                .setAutoCancel(true)
                .build();
        try {
            context.getSystemService(NotificationManager.class).notify(reminder.id(), 1, notification);
        } catch (SecurityException revoked) {
            Log.i(TAG, "Notification permission changed before delivery");
        }
    }

    private static Intent alarmIntent(Context context, String trackerId, String reminderId) {
        return new Intent(context, ReminderReceiver.class).setAction(FIRE).setData(address(trackerId, reminderId));
    }

    private static Uri address(String trackerId, String reminderId) {
        return new Uri.Builder().scheme("cleardays").authority("reminders")
                .appendPath(trackerId).appendPath(reminderId).build();
    }

    private static PendingIntent reminderPendingIntent(Context context, Intent intent, int flags) {
        return PendingIntent.getBroadcast(context, 0, intent, flags | PendingIntent.FLAG_IMMUTABLE);
    }
}
