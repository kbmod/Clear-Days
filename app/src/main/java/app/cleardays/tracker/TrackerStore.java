package app.cleardays.tracker;

import android.content.Context;
import android.util.AtomicFile;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static app.cleardays.tracker.Model.*;

final class TrackerStore {
    private static final String TAG = "ClearDays";
    private final AtomicFile file;

    record State(List<Tracker> trackers, boolean detailedNotifications) {
        State {
            trackers = Collections.unmodifiableList(new ArrayList<>(trackers));
        }

        Tracker tracker(String id) {
            for (Tracker tracker : trackers) {
                if (tracker.id().equals(id)) return tracker;
            }
            return null;
        }
    }

    TrackerStore(Context context) {
        file = new AtomicFile(new File(context.getNoBackupFilesDir(), "trackers.json"));
    }

    State read() {
        try {
            return decode(file.readFully());
        } catch (FileNotFoundException missing) {
            return new State(Collections.emptyList(), false);
        } catch (IOException | JSONException | RuntimeException error) {
            throw new IllegalStateException("Could not read local tracker data", error);
        }
    }

    State decode(byte[] bytes) throws JSONException {
        JSONObject json = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
        JSONArray items = json.getJSONArray("trackers");
        List<Tracker> trackers = new ArrayList<>();
        for (int i = 0; i < items.length(); i++) {
            trackers.add(readTracker(items.getJSONObject(i)));
        }
        return new State(trackers, json.optBoolean("detailedNotifications"));
    }

    byte[] encode(State state) throws JSONException {
        JSONArray trackers = new JSONArray();
        for (Tracker tracker : state.trackers()) trackers.put(writeTracker(tracker));
        JSONObject json = new JSONObject()
                .put("trackers", trackers)
                .put("detailedNotifications", state.detailedNotifications());
        return json.toString().getBytes(StandardCharsets.UTF_8);
    }

    boolean write(State state) {
        FileOutputStream output = null;
        try {
            byte[] bytes = encode(state);
            output = file.startWrite();
            output.write(bytes);
            file.finishWrite(output);
            return true;
        } catch (IOException | JSONException error) {
            if (output != null) file.failWrite(output);
            Log.e(TAG, "Could not save local tracker data", error);
            return false;
        }
    }

    boolean saveTracker(Tracker updated) {
        State state = read();
        List<Tracker> trackers = new ArrayList<>(state.trackers());
        Tracker previous = state.tracker(updated.id());
        if (previous == null) {
            trackers.add(updated);
        } else {
            trackers.set(trackers.indexOf(previous), updated);
        }
        return write(new State(trackers, state.detailedNotifications()));
    }

    boolean removeTracker(String id) {
        State state = read();
        List<Tracker> trackers = new ArrayList<>(state.trackers());
        trackers.removeIf(tracker -> tracker.id().equals(id));
        return write(new State(trackers, state.detailedNotifications()));
    }

    private Tracker readTracker(JSONObject json) throws JSONException {
        List<Reminder> reminders = new ArrayList<>();
        JSONArray rules = json.getJSONArray("reminders");
        for (int i = 0; i < rules.length(); i++) {
            JSONObject item = rules.getJSONObject(i);
            Schedule schedule = new Schedule(Repeat.valueOf(item.getString("repeat")),
                    LocalDate.ofEpochDay(item.getLong("date")),
                    LocalTime.ofSecondOfDay(item.getInt("minute") * 60L),
                    item.getInt("weekdays"));
            Instant delivered = item.has("delivered") ? instant(item, "delivered") : null;
            reminders.add(new Reminder(item.getString("id"), schedule, delivered));
        }
        return new Tracker(json.getString("id"), json.getString("name"), instant(json, "start"),
                TrackerColor.normalize(json.getInt("color")), json.getString("motivation"), reminders);
    }

    private JSONObject writeTracker(Tracker tracker) throws JSONException {
        JSONArray reminders = new JSONArray();
        for (Reminder reminder : tracker.reminders()) {
            Schedule rule = reminder.schedule();
            JSONObject item = new JSONObject().put("id", reminder.id()).put("repeat", rule.repeat().name())
                    .put("date", rule.date().toEpochDay()).put("minute", rule.time().toSecondOfDay() / 60)
                    .put("weekdays", rule.weekdays());
            if (reminder.delivered() != null) item.put("delivered", reminder.delivered().toEpochMilli());
            reminders.put(item);
        }
        return new JSONObject().put("id", tracker.id()).put("name", tracker.name())
                .put("start", tracker.start().toEpochMilli()).put("color", tracker.color())
                .put("motivation", tracker.motivation()).put("reminders", reminders);
    }

    private Instant instant(JSONObject json, String key) throws JSONException {
        return Instant.ofEpochMilli(json.getLong(key));
    }
}
