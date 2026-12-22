package app.cleardays.tracker;

import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.RadioButton;
import android.widget.RadioGroup;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Consumer;

import static app.cleardays.tracker.Design.*;
import static app.cleardays.tracker.Model.*;

final class Editors {
    private final MainActivity app;
    private final Design ui;
    private final Tracker tracker;
    private final String reminderId;
    private LocalDate date;
    private LocalTime time;
    private Instant originalInstant;
    private boolean dateTimeChanged;
    private boolean customDate;
    private Repeat repeat;
    private int weekdays;
    private int color;
    private EditText name;
    private EditText motivation;
    private TextView error;
    private Button dateButton;
    private Button timeButton;
    private LinearLayout weekdayArea;
    private LinearLayout dateArea;

    private Editors(MainActivity app, Tracker tracker, Bundle restored) {
        this.app = app;
        this.ui = app.ui;
        this.tracker = tracker;
        reminderId = restored == null ? null : restored.getString("reminderId");
        if (restored == null || !restored.containsKey("epochDay")) return;
        date = LocalDate.ofEpochDay(restored.getLong("epochDay"));
        time = LocalTime.ofNanoOfDay(restored.getLong("nanoOfDay"));
        if (restored.containsKey("original")) originalInstant = Instant.ofEpochMilli(restored.getLong("original"));
        dateTimeChanged = restored.getBoolean("dateTimeChanged");
        customDate = restored.getBoolean("customDate");
        color = restored.getInt("color");
        weekdays = restored.getInt("weekdays");
        if (restored.containsKey("repeat")) repeat = Repeat.valueOf(restored.getString("repeat"));
    }

    static Editors tracker(MainActivity app, Tracker tracker, Bundle restored) {
        Editors editor = new Editors(app, tracker, restored);
        editor.trackerForm(restored);
        return editor;
    }

    static Editors sobrietyDate(MainActivity app, Tracker tracker, Bundle restored) {
        Editors editor = new Editors(app, tracker, restored);
        editor.dateForm();
        return editor;
    }

    static Editors reminder(MainActivity app, Tracker tracker, Bundle initial) {
        Editors editor = new Editors(app, tracker, initial);
        editor.reminderForm();
        return editor;
    }

    Bundle snapshot() {
        Bundle state = new Bundle();
        state.putString("reminderId", reminderId);
        state.putLong("epochDay", date.toEpochDay());
        state.putLong("nanoOfDay", time.toNanoOfDay());
        state.putBoolean("dateTimeChanged", dateTimeChanged);
        if (originalInstant != null) state.putLong("original", originalInstant.toEpochMilli());
        state.putBoolean("customDate", customDate);
        state.putInt("color", color);
        state.putInt("weekdays", weekdays);
        if (repeat != null) state.putString("repeat", repeat.name());
        if (name != null) state.putString("name", name.getText().toString());
        if (motivation != null) state.putString("motivation", motivation.getText().toString());
        return state;
    }

    private void trackerForm(Bundle restored) {
        boolean creating = tracker == null;
        if (date == null) {
            setOriginal(creating ? Instant.now() : tracker.start());
            color = creating ? 0xFFDCE9FF : tracker.color();
        }

        LinearLayout form = app.body;
        form.addView(ui.copy("Track an addiction using a name and the date you got clean.", ui.PAGE_MUTED));
        ui.gap(form, 20);

        LinearLayout card = ui.card(16);
        name = field(card, "Tracker name", "e.g. Alcohol, nicotine, gambling",
                restored == null ? (creating ? "" : tracker.name()) : restored.getString("name", ""),
                48, false);
        ui.gap(card, 17);
        dateTimeFields(card, "Sobriety date", "Time", null, app.today());
        ui.gap(card, 17);
        colors(card);
        form.addView(card);
        ui.gap(form, 12);

        LinearLayout reason = ui.card(16);
        motivation = field(reason, "My reason (optional)", "What would you like to remember?",
                restored == null ? (creating ? "" : tracker.motivation()) : restored.getString("motivation", ""),
                280, true);
        form.addView(reason);
        addError();
        if (!creating) {
            ui.gap(form, 16);
            form.addView(ui.button("Delete tracker", ui.PAPER, ui.DANGER, ui.LINE, view -> app.deleteTracker(tracker.id())));
        }
        app.primaryAction(creating ? "Create tracker" : "Save changes", view -> saveTracker());
    }

    private void dateForm() {
        if (date == null) setOriginal(Instant.now());
        LinearLayout card = ui.card(18);
        card.addView(ui.text(tracker.name(), 20, ui.INK, BOLD));
        ui.gap(card, 5);
        card.addView(ui.copy("Current date · " + app.dateTime(tracker.start()), ui.MUTED));
        ui.gap(card, 16);
        ui.divider(card);
        ui.gap(card, 16);
        card.addView(ui.text("When should counting begin?", 17, ui.INK, BOLD));
        ui.gap(card, 6);

        RadioGroup group = new RadioGroup(app);
        RadioButton now = option(group, "Now");
        RadioButton choose = option(group, "Choose date and time");
        card.addView(group);
        LinearLayout fields = ui.column();
        ui.gap(fields, 10);
        dateTimeFields(fields, "Date", "Time", null, app.today());
        card.addView(fields);
        group.setOnCheckedChangeListener((buttons, id) -> {
            customDate = id == choose.getId();
            fields.setVisibility(customDate ? View.VISIBLE : View.GONE);
            if (error != null) error.setVisibility(View.GONE);
        });
        group.check(customDate ? choose.getId() : now.getId());
        app.body.addView(card);
        ui.gap(app.body, 12);
        app.body.addView(ui.copy("Only this tracker’s date will change. Your reminders and note will stay the same.", ui.PAGE_MUTED));
        addError();
        app.primaryAction("Update date", view -> {
            Instant currentTime = Instant.now().truncatedTo(ChronoUnit.MILLIS);
            if (customDate && app.zone().getRules().getValidOffsets(date.atTime(time)).isEmpty()) {
                invalid("That time doesn’t exist on this date. Choose another time.");
                return;
            }
            Instant at = customDate ? date.atTime(time).atZone(app.zone()).toInstant() : currentTime;
            if (at.isAfter(currentTime)) {
                invalid("Choose a date and time in the past or present.");
                return;
            }
            Tracker current = app.store.read().tracker(tracker.id());
            if (current == null || !app.store.saveTracker(current.withStart(at, currentTime))) {
                invalid("Couldn’t save the date. Try again.");
                return;
            }
            app.dateSaved(current, at);
        });
    }

    private RadioButton option(RadioGroup group, String text) {
        RadioButton button = new RadioButton(app);
        button.setId(View.generateViewId());
        button.setText(text);
        button.setTextColor(ui.INK);
        button.setButtonTintList(ui.controlColors());
        button.setTextSize(16);
        button.setMinHeight(ui.dp(50));
        group.addView(button, new RadioGroup.LayoutParams(-1, -2));
        return button;
    }

    private void reminderForm() {
        Reminder existing = null;
        for (Reminder reminder : tracker.reminders()) {
            if (reminder.id().equals(reminderId)) {
                existing = reminder;
                break;
            }
        }
        if (date == null) {
            if (existing == null) {
                repeat = Repeat.DAILY;
                time = LocalTime.of(9, 0);
                date = app.today();
                if (LocalTime.now(app.zone()).compareTo(time) >= 0) date = date.plusDays(1);
                weekdays = 31;
            } else {
                Schedule previous = existing.schedule();
                repeat = previous.repeat();
                date = previous.date();
                time = previous.time();
                weekdays = previous.weekdays();
            }
        }

        LinearLayout form = app.body;
        form.addView(ui.copy("Set a reminder for " + tracker.name() + ".", ui.PAGE_MUTED));
        ui.gap(form, 18);

        LinearLayout card = ui.card(16);
        fieldLabel(card, "Repeat");
        LinearLayout frequencies = ui.row();
        List<Button> choices = new ArrayList<>();
        String[] labels = {"Daily", "Weekly", "Once"};
        for (Repeat mode : Repeat.values()) {
            if (mode.ordinal() > 0) ui.gap(frequencies, 6);
            Button choice = ui.button(labels[mode.ordinal()], false, view -> {
                repeat = mode;
                refreshRepeat(choices);
            });
            ui.pad(choice, 6, 9, 6, 9);
            choices.add(choice);
            frequencies.addView(choice, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        card.addView(frequencies);

        weekdayArea = ui.column();
        ui.gap(weekdayArea, 17);
        fieldLabel(weekdayArea, "Days of the week");
        days(weekdayArea);
        card.addView(weekdayArea);

        dateArea = ui.column();
        ui.gap(dateArea, 17);
        fieldLabel(dateArea, "Reminder date");
        dateArea.addView(dateControl(app.today(), null));
        card.addView(dateArea);

        ui.gap(card, 17);
        fieldLabel(card, "Reminder time");
        card.addView(timeControl());
        refreshRepeat(choices);
        form.addView(card);

        ui.gap(form, 11);
        form.addView(ui.copy(ReminderReceiver.canScheduleExactly(app)
                ? "Reminders use your device’s local time."
                : "Reminders use local time. Android may delay delivery without Alarms & reminders access.",
                ui.PAGE_MUTED));
        addError();
        if (existing != null) {
            ui.gap(form, 15);
            form.addView(ui.button("Delete reminder", ui.PAPER, ui.DANGER, ui.LINE,
                    view -> app.deleteReminder(tracker.id(), reminderId)));
        }
        app.primaryAction("Save reminder", view -> saveReminder());
    }

    private void refreshRepeat(List<Button> choices) {
        for (Repeat mode : Repeat.values()) {
            selection(choices.get(mode.ordinal()), repeat == mode);
        }
        weekdayArea.setVisibility(repeat == Repeat.WEEKLY ? View.VISIBLE : View.GONE);
        dateArea.setVisibility(repeat == Repeat.ONCE ? View.VISIBLE : View.GONE);
    }

    private void days(LinearLayout card) {
        LinearLayout row = ui.row();
        for (DayOfWeek day : DayOfWeek.values()) {
            int bit = 1 << (day.getValue() - 1);
            if (day != DayOfWeek.MONDAY) ui.gap(row, 3);
            Button button = ui.button(day.getDisplayName(java.time.format.TextStyle.NARROW, Locale.getDefault()), false,
                    view -> {
                        weekdays ^= bit;
                        selection((Button) view, (weekdays & bit) != 0);
                    });
            button.setContentDescription(day.getDisplayName(java.time.format.TextStyle.FULL, Locale.getDefault()));
            ui.pad(button, 0, 8, 0, 8);
            selection(button, (weekdays & bit) != 0);
            row.addView(button, new LinearLayout.LayoutParams(0, -2, 1));
        }
        card.addView(row);
    }

    private void colors(LinearLayout card) {
        fieldLabel(card, "Tracker color");
        Button preview = ui.button("", false, null);
        Runnable refresh = () -> {
            preview.setText(app.getString(R.string.choose_rgb, TrackerColor.hex(color)));
            preview.setTextColor(TrackerColor.foreground(color));
            preview.setBackground(ui.ripple(color, 15, ui.LINE));
        };
        preview.setOnClickListener(v -> new ColorPicker(app, color, selected -> {
            color = selected;
            refresh.run();
        }).show());
        refresh.run();
        card.addView(preview);
    }

    private void selection(Button button, boolean selected) {
        button.setSelected(selected);
        button.setTextColor(selected ? ui.ON_ACCENT : ui.INK);
        button.setBackground(ui.ripple(selected ? ui.ACCENT : ui.PAPER, 13, selected ? ui.selectionBorder() : ui.LINE));
    }

    private EditText field(LinearLayout card, String label, String hint, String initial, int max, boolean multi) {
        TextView title = fieldLabel(card, label);
        EditText input = new EditText(app);
        input.setId(View.generateViewId());
        title.setLabelFor(input.getId());
        input.setHint(hint);
        input.setTextColor(ui.PAGE_INK);
        input.setHintTextColor(ui.PAGE_MUTED);
        input.setTextSize(16);
        input.setTypeface(REGULAR);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | (multi ? InputType.TYPE_TEXT_FLAG_MULTI_LINE : 0));
        input.setSingleLine(!multi);
        input.setImeOptions(input.getImeOptions() | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        if (multi) {
            input.setMinLines(3);
            input.setGravity(Gravity.TOP | Gravity.START);
        }
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(max)});
        input.setText(initial);
        input.setMinHeight(ui.dp(50));
        input.setBackground(ui.shape(ui.PAGE, 13, ui.LINE));
        ui.pad(input, 13, 13, 13, 13);
        card.addView(input);
        return input;
    }

    private TextView fieldLabel(LinearLayout layout, String label) {
        TextView text = ui.text(label, 15, ui.INK, BOLD);
        layout.addView(text);
        ui.gap(layout, 7);
        return text;
    }

    private void dateTimeFields(LinearLayout card, String dateLabel, String timeLabel, LocalDate min, LocalDate max) {
        fieldLabel(card, dateLabel);
        card.addView(dateControl(min, max));
        ui.gap(card, 12);
        fieldLabel(card, timeLabel);
        card.addView(timeControl());
    }

    private Button dateControl(LocalDate min, LocalDate max) {
        dateButton = ui.button(app.date(date), false, view -> pickDate(min, max, picked -> {
            dateTimeChanged |= !date.equals(picked);
            date = picked;
            dateButton.setText(app.date(date));
        }));
        return dateButton;
    }

    private Button timeControl() {
        timeButton = ui.button(app.time(time), false, view -> {
            TimePickerDialog dialog = new TimePickerDialog(app, (picker, hour, minute) -> {
                LocalTime picked = LocalTime.of(hour, minute);
                dateTimeChanged |= !time.equals(picked);
                time = picked;
                timeButton.setText(app.time(time));
            }, time.getHour(), time.getMinute(), android.text.format.DateFormat.is24HourFormat(app));
            dialog.show();
        });
        return timeButton;
    }

    private void pickDate(LocalDate min, LocalDate max, Consumer<LocalDate> picked) {
        LocalDate initial = date;
        if (min != null && initial.isBefore(min)) initial = min;
        if (max != null && initial.isAfter(max)) initial = max;
        DatePickerDialog dialog = new DatePickerDialog(app, (picker, year, month, day) ->
                picked.accept(LocalDate.of(year, month + 1, day)), initial.getYear(), initial.getMonthValue() - 1,
                initial.getDayOfMonth());
        if (min != null) dialog.getDatePicker().setMinDate(min.atStartOfDay(app.zone()).toInstant().toEpochMilli());
        if (max != null) {
            dialog.getDatePicker().setMaxDate(max.plusDays(1).atStartOfDay(app.zone()).toInstant().toEpochMilli() - 1);
        }
        dialog.show();
    }

    private void addError() {
        error = ui.copy("", ui.PAGE_DANGER);
        error.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = ui.dp(10);
        app.body.addView(error, params);
        error.setVisibility(View.GONE);
    }

    private void invalid(String message) {
        error.setText(message);
        error.setVisibility(View.VISIBLE);
        error.post(() -> error.requestRectangleOnScreen(new android.graphics.Rect(0, 0, error.getWidth(),
                error.getHeight()), false));
    }

    private void setOriginal(Instant instant) {
        originalInstant = instant.truncatedTo(ChronoUnit.MILLIS);
        var local = instant.atZone(app.zone());
        date = local.toLocalDate();
        time = local.toLocalTime().truncatedTo(ChronoUnit.MINUTES);
    }

    private Instant chosenInstant() {
        if (!dateTimeChanged && originalInstant != null) return originalInstant;
        return date.atTime(time).atZone(app.zone()).toInstant();
    }

    private void saveTracker() {
        String title = name.getText().toString().trim();
        if (title.isEmpty()) {
            name.setError("Enter a tracker name.");
            name.requestFocus();
            return;
        }
        Instant at = chosenInstant();
        if (at.isAfter(Instant.now())) {
            invalid("Choose a clean date and time in the past or present.");
            return;
        }
        boolean creating = tracker == null;
        Tracker current = creating ? null : app.store.read().tracker(tracker.id());
        if (!creating && current == null) return;
        List<Reminder> reminders = creating ? Collections.emptyList() : current.reminders();
        String id = creating ? UUID.randomUUID().toString() : current.id();
        Tracker updated = new Tracker(id, title, at, color, motivation.getText().toString().trim(), reminders);
        if (!app.store.saveTracker(updated)) {
            invalid("Couldn’t save the tracker. Try again.");
            return;
        }
        app.trackerSaved(id, creating);
    }

    private void saveReminder() {
        if (repeat == Repeat.WEEKLY && weekdays == 0) {
            invalid("Select at least one day of the week.");
            return;
        }
        Schedule schedule = new Schedule(repeat, date, time, weekdays);
        if (schedule.nextAfter(Instant.now(), app.zone()) == null) {
            invalid("Choose a reminder date and time in the future.");
            return;
        }
        Tracker latest = app.store.read().tracker(tracker.id());
        if (latest == null) return;
        List<Reminder> reminders = new ArrayList<>(latest.reminders());
        String id = reminderId == null ? UUID.randomUUID().toString() : reminderId;
        Reminder replacement = new Reminder(id, schedule, null);
        boolean replacing = false;
        for (int index = 0; index < reminders.size(); index++) {
            if (reminders.get(index).id().equals(id)) {
                reminders.set(index, replacement);
                replacing = true;
                break;
            }
        }
        if (!replacing) reminders.add(replacement);
        if (!app.store.saveTracker(latest.withReminders(reminders))) {
            invalid("Couldn’t save the reminder. Try again.");
            return;
        }
        app.saveReminder(latest.id(), replacement);
    }
}
