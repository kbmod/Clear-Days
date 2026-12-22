package app.cleardays.tracker;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import static app.cleardays.tracker.Model.*;
import static app.cleardays.tracker.TrackerStore.State;

final class Backup {
    private static final int IMPORT = 72;
    private static final int EXPORT = 73;
    private static final int MAX_BYTES = 4 * 1024 * 1024;

    static void exportFile(MainActivity app) {
        if (app.store.read().trackers().isEmpty()) {
            message(app, "There are no trackers to export.");
            return;
        }
        app.confirm("Export trackers?", "This unencrypted file contains your names, dates, notes and reminders. Choose a private folder on your device.", "Choose folder",
                () -> open(app, new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/json")
                        .putExtra(Intent.EXTRA_TITLE, "Clear-Days-" + app.today() + ".json"), EXPORT));
    }

    static void importFile(MainActivity app) {
        open(app, new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*"), IMPORT);
    }

    private static void open(MainActivity app, Intent intent, int request) {
        try {
            app.startActivityForResult(intent.addCategory(Intent.CATEGORY_OPENABLE)
                    .putExtra(Intent.EXTRA_LOCAL_ONLY, true), request);
        } catch (ActivityNotFoundException unavailable) {
            message(app, "A document picker is required.");
        }
    }

    static void handle(MainActivity app, int request, Uri uri) {
        if (request != IMPORT && request != EXPORT) return;
        if (!"content".equals(uri.getScheme())) {
            message(app, "Choose a local document.");
            return;
        }
        State snapshot = app.store.read();
        new Thread(() -> {
            try {
                if (request == EXPORT) {
                    byte[] bytes = app.store.encode(snapshot);
                    if (bytes.length > MAX_BYTES) throw new IOException();
                    try (OutputStream out = app.getContentResolver().openOutputStream(uri, "wt")) {
                        if (out == null) throw new IOException();
                        out.write(bytes);
                    }
                    app.runOnUiThread(() -> message(app, "Trackers exported."));
                } else {
                    State incoming;
                    try (InputStream in = app.getContentResolver().openInputStream(uri)) {
                        if (in == null) throw new IOException();
                        incoming = readBackup(app.store, in);
                    }
                    app.runOnUiThread(() -> preview(app, incoming));
                }
            } catch (Exception error) {
                app.runOnUiThread(() -> message(app, request == IMPORT
                        ? "Couldn’t read this backup. No trackers changed." : "Couldn’t export trackers."));
            }
        }, "ClearDaysDocuments").start();
    }

    static State readBackup(TrackerStore store, InputStream in) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int count;
        while ((count = in.read(buf)) != -1) {
            if (bytes.size() + count > MAX_BYTES) throw new IOException();
            bytes.write(buf, 0, count);
        }
        State state = store.decode(bytes.toByteArray());
        Set<String> ids = new HashSet<>();
        int alarms = 0;
        for (Tracker t : state.trackers()) {
            if (!ids.add(UUID.fromString(t.id()).toString()) || t.name().trim().isEmpty()
                    || t.name().length() > 48 || t.motivation().length() > 280
                    || t.start().isAfter(Instant.now())) throw new IOException();
            for (Reminder r : t.reminders()) {
                int days = r.schedule().weekdays();
                if (!ids.add(UUID.fromString(r.id()).toString()) || days < 0 || days > 127
                        || (r.schedule().repeat() == Repeat.WEEKLY && days == 0)
                        || ++alarms > 450) throw new IOException();
            }
        }
        return state;
    }

    static State merge(State current, State incoming) {
        var combined = new java.util.ArrayList<>(current.trackers());
        Set<String> reminders = new HashSet<>();
        for (Tracker t : combined) for (Reminder r : t.reminders()) reminders.add(r.id());
        for (Tracker t : incoming.trackers()) {
            if (current.tracker(t.id()) != null) continue;
            for (Reminder r : t.reminders()) {
                if (!reminders.add(r.id()) || reminders.size() > 450) throw new IllegalArgumentException();
            }
            combined.add(t);
        }
        // Do not enable detailed notifications from an imported file.
        return new State(combined, current.detailedNotifications());
    }

    private static void preview(MainActivity app, State incoming) {
        if (app.isFinishing() || app.isDestroyed()) return;
        State current = app.store.read();
        int added;
        try {
            added = merge(current, incoming).trackers().size() - current.trackers().size();
        } catch (IllegalArgumentException error) {
            message(app, "This file has too many reminders or conflicting reminder IDs.");
            return;
        }
        if (added == 0) {
            message(app, "No new trackers to import.");
            return;
        }
        app.confirm(added == 1 ? "Import 1 tracker?" : "Import " + added + " trackers?",
                "Dates, colors, notes and reminders will be added. Existing trackers and privacy settings stay unchanged.",
                "Import", () -> {
                    try {
                        State updated = merge(app.store.read(), incoming);
                        if (app.store.write(updated)) app.imported(updated);
                        else message(app, "Couldn’t save the imported trackers.");
                    } catch (IllegalArgumentException error) {
                        message(app, "Couldn’t merge these trackers.");
                    }
                });
    }

    private static void message(MainActivity app, String text) {
        Toast.makeText(app, text, Toast.LENGTH_LONG).show();
    }

    private Backup() {}
}
