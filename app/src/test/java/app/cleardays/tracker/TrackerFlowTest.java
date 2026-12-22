package app.cleardays.tracker;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.PopupMenu;
import android.widget.RadioButton;
import android.widget.SeekBar;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowPopupMenu;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.function.Predicate;

import static app.cleardays.tracker.Model.*;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36, qualifiers = "w360dp-h800dp-port-xxhdpi")
public class TrackerFlowTest {
    private static final String ID = "3560b930-cfd3-4568-924c-ff77fd620d13";
    private static final String OTHER = "9714a2fe-683b-46b5-902f-a3d849574d69";
    private static final Instant START = Instant.parse("2024-08-01T06:30:23.123Z");
    private final TrackerStore store = new TrackerStore(RuntimeEnvironment.getApplication());

    private MainActivity launch() {
        return Robolectric.buildActivity(MainActivity.class, new Intent(RuntimeEnvironment.getApplication(),
                MainActivity.class).putExtra(ReminderReceiver.TRACKER_EXTRA, ID)).setup().get();
    }

    private TrackerStore.State seed() {
        Reminder r = new Reminder("72721b91-598a-4322-b8e3-c77d0efba154",
                new Schedule(Repeat.DAILY, LocalDate.of(2024, 8, 1), LocalTime.NOON, 0), null);
        Tracker a = new Tracker(ID, "First", START, 0xff215789, "A note", List.of(r));
        Tracker b = new Tracker(OTHER, "Other", START.minusSeconds(3600), 0xffffebff, "", List.of());
        TrackerStore.State data = new TrackerStore.State(List.of(a, b), true);
        assertTrue(store.write(data));
        return data;
    }

    private static View find(View view, Predicate<View> matches) {
        if (matches.test(view)) return view;
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = find(group.getChildAt(i), matches);
                if (child != null) return child;
            }
        }
        return null;
    }

    private static View label(MainActivity app, String text) {
        View result = find(app.getWindow().getDecorView(), v ->
                (v instanceof TextView t && text.contentEquals(t.getText()))
                        || text.equals(v.getContentDescription()));
        assertNotNull(text, result);
        return result;
    }

    private static void tap(MainActivity app, String text) {
        View button = label(app, text);
        assertTrue(text, button.performClick());
    }

    private static void dateScreen(MainActivity app) {
        tap(app, "Tracker options");
        PopupMenu menu = ShadowPopupMenu.getLatestPopupMenu();
        assertEquals("Update sobriety date", menu.getMenu().getItem(0).getTitle());
        assertTrue(menu.getMenu().performIdentifierAction(1, 0));
        menu.dismiss();
        assertTrue(((RadioButton) label(app, "Now")).isChecked());
    }

    @Test public void nowIsConfirmedPerTrackerAndCanBeUndone() {
        TrackerStore.State before = seed();
        MainActivity app = launch();
        dateScreen(app);
        tap(app, "Back");
        assertEquals(before, store.read());
        dateScreen(app);
        Instant lowerBound = Instant.ofEpochMilli(System.currentTimeMillis());
        tap(app, "Update date");
        TrackerStore.State after = store.read();
        Tracker a = after.tracker(ID);
        assertFalse(a.start().isBefore(lowerBound));
        assertFalse(a.start().isAfter(Instant.now()));
        assertEquals(before.tracker(ID).withStart(a.start(), Instant.now()), a);
        assertEquals(before.tracker(OTHER), after.tracker(OTHER));
        assertTrue(after.detailedNotifications());
        label(app, "Since " + app.dateTime(a.start()));
        tap(app, "Undo");
        assertEquals(before, store.read());
    }

    @Test public void earlierCustomDatePersistsAfterReopening() {
        TrackerStore.State before = seed();
        MainActivity app = launch();
        dateScreen(app);
        RadioButton custom = (RadioButton) label(app, "Choose date and time");
        custom.performClick();
        assertTrue(custom.isChecked());
        tap(app, app.date(app.today()));
        DatePickerDialog picker = (DatePickerDialog) ShadowDialog.getLatestDialog();
        picker.updateDate(2022, 4, 17);
        picker.onClick(picker, AlertDialog.BUTTON_POSITIVE);
        picker.dismiss();
        View timeButton = find(app.body, v -> v instanceof android.widget.Button t
                && t.getText().toString().contains(":"));
        assertNotNull(timeButton);
        timeButton.performClick();
        TimePickerDialog time = (TimePickerDialog) ShadowDialog.getLatestDialog();
        time.updateTime(14, 25);
        time.onClick(time, AlertDialog.BUTTON_POSITIVE);
        time.dismiss();
        tap(app, "Update date");
        Instant expected = LocalDate.of(2022, 5, 17).atTime(14, 25).atZone(app.zone()).toInstant();
        assertEquals(expected, store.read().tracker(ID).start());
        assertEquals(before.tracker(OTHER), store.read().tracker(OTHER));
        label(launch(), "Since " + app.dateTime(expected));
    }

    @Test public void legacyDataImportsOnceAndRoundTripsWithoutPastIntervals() throws Exception {
        String old = """
            {"trackers":[{"id":"3560b930-cfd3-4568-924c-ff77fd620d13","name":"First",
            "start":1722493823123,"color":2,"motivation":"A note",
            "history":[{"start":1500000000000,"end":1600000000000}],
            "reminders":[{"id":"72721b91-598a-4322-b8e3-c77d0efba154","repeat":"WEEKLY",
            "date":19936,"minute":420,"weekdays":5}]}],"detailedNotifications":true}
            """;
        var incoming = Backup.readBackup(store, new ByteArrayInputStream(old.getBytes(StandardCharsets.UTF_8)));
        var merged = Backup.merge(new TrackerStore.State(List.of(), false), incoming);
        assertFalse(merged.detailedNotifications());
        assertEquals(0xffd9e6f3, merged.tracker(ID).color());
        assertEquals("A note", merged.tracker(ID).motivation());
        assertEquals(LocalTime.of(7, 0), merged.tracker(ID).reminders().get(0).schedule().time());
        assertEquals(merged, Backup.merge(merged, incoming));
        byte[] encoded = store.encode(merged);
        assertFalse(new String(encoded, StandardCharsets.UTF_8).contains("history"));
        assertEquals(merged, Backup.readBackup(store, new ByteArrayInputStream(encoded)));
        var existing = seed();
        assertEquals(existing, Backup.merge(existing, incoming));
    }

    @Test public void createWithArbitraryRgbAndSaveReminder() {
        MainActivity app = Robolectric.buildActivity(MainActivity.class).setup().get();
        assertTrue(label(app, "+ New tracker").isShown());
        tap(app, "+ New tracker");
        ((EditText) find(app.body, v -> v instanceof EditText)).setText("Test");
        find(app.body, v -> v instanceof TextView t && t.getText().toString().startsWith("Choose color")).performClick();
        AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
        View panel = dialog.getWindow().getDecorView();
        EditText hex = (EditText) find(panel, v -> v instanceof EditText);
        hex.setText("#EDAB90");
        SeekBar red = (SeekBar) find(panel, v -> "Red".equals(v.getContentDescription()));
        assertEquals(237, red.getProgress());
        red.setProgress(45);
        assertEquals("#2DAB90", hex.getText().toString());
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        tap(app, "Create tracker");
        assertEquals(0xff2dab90, store.read().trackers().get(0).color());
        assertEquals(Color.BLACK, ((TextView) label(app, "Test")).getCurrentTextColor());
        tap(app, "+ Add");
        tap(app, "Save reminder");
        assertEquals(1, store.read().trackers().get(0).reminders().size());
    }

    @Test public void importingAFileRequiresConfirmation() throws Exception {
        MainActivity app = Robolectric.buildActivity(MainActivity.class).setup().get();
        tap(app, "Settings");
        tap(app, "Import trackers");
        var request = shadowOf(app).getNextStartedActivityForResult();
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, request.intent.getAction());
        byte[] incoming = store.encode(seed());
        assertTrue(store.write(new TrackerStore.State(List.of(), false)));
        Uri uri = Uri.parse("content://test/documents/backup.json");
        shadowOf(app.getContentResolver()).registerInputStream(uri, new ByteArrayInputStream(incoming));
        app.onActivityResult(request.requestCode, MainActivity.RESULT_OK, new Intent().setData(uri));
        for (int i = 0; i < 200 && ShadowDialog.getLatestDialog() == null; i++) {
            Thread.sleep(10);
            shadowOf(Looper.getMainLooper()).idle();
        }
        AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
        assertNotNull(dialog);
        assertTrue(store.read().trackers().isEmpty());
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(2, store.read().trackers().size());
        assertFalse(store.read().detailedNotifications());
        label(app, "First");
        label(app, "Other");
    }

    @Test public void customTimeCannotBeInTheFuture() {
        TrackerStore.State before = seed();
        assertThrows(IllegalArgumentException.class, () ->
                before.tracker(ID).withStart(START.plusMillis(1), START));
        assertEquals(before, store.read());
    }

    @Test public void darkAndMaterialHonorTrackerContrast() {
        seed();
        RuntimeEnvironment.getApplication().getSharedPreferences("appearance", 0)
                .edit().putInt("mode", 2).putInt("style", 1).commit();
        MainActivity app = launch();
        assertTrue(app.ui.appearance.dark);
        assertTrue(app.ui.appearance.material);
        assertEquals(Color.WHITE, ((TextView) label(app, "First")).getCurrentTextColor());
        dateScreen(app);
        tap(app, "Back");
        tap(app, "Back");
        tap(app, "Settings");
        assertTrue(label(app, "Dark").isSelected());
        assertTrue(label(app, "Material").isSelected());
    }
}
