package app.cleardays.tracker;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static app.cleardays.tracker.Design.*;
import static app.cleardays.tracker.Model.*;

public final class MainActivity extends Activity {
    private static final int NOTIFICATION_REQUEST = 31;

    private enum Screen { HOME, TRACKER, SETTINGS, EDIT_TRACKER, EDIT_REMINDER, SOBRIETY_DATE }

    Design ui;
    TrackerStore store;
    LinearLayout body;
    private FrameLayout root;
    private LinearLayout page;
    private LinearLayout header;
    private ScrollView scroll;
    private LinearLayout footer;
    private Screen screen = Screen.HOME;
    private String trackerId;
    private Editors editor;
    private record DateChange(String id, Instant before, Instant after) {}
    private DateChange undo;
    private Bundle draft;
    private Boolean exactAlarms;
    private boolean notifications;
    private OnBackInvokedCallback backCallback;
    private int scrollAfterEditor;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refreshReminders = this::refreshReminderState;
    private final List<Runnable> clocks = new ArrayList<>();
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            for (Runnable update : clocks) update.run();
            if (!clocks.isEmpty()) handler.postDelayed(this, 3000);
        }
    };

    @Override
    protected void onCreate(Bundle saved) {
        Appearance appearance = new Appearance(this);
        super.onCreate(saved);
        ui = new Design(this, appearance);
        store = new TrackerStore(this);
        makeLayout();

        if (saved != null) {
            if (getLastNonConfigurationInstance() instanceof DateChange change) undo = change;
            screen = Screen.valueOf(saved.getString("screen", Screen.HOME.name()));
            trackerId = saved.getString("tracker");
            draft = saved.getBundle("draft");
            scrollAfterEditor = saved.getInt("returnScroll");
        } else {
            openFromNotification(getIntent());
        }
        render(saved == null ? 0 : saved.getInt("scroll"));
    }

    // Retain Undo through folding or rotation without writing previous dates to disk.
    @Override
    public Object onRetainNonConfigurationInstance() {
        return undo;
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (openFromNotification(intent)) render(0);
    }

    private boolean openFromNotification(Intent intent) {
        String id = intent.getStringExtra(ReminderReceiver.TRACKER_EXTRA);
        if (id == null) return false;
        undo = null;
        trackerId = id;
        screen = Screen.TRACKER;
        draft = null;
        return true;
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("screen", screen.name());
        out.putString("tracker", trackerId);
        out.putInt("scroll", scroll.getScrollY());
        out.putInt("returnScroll", scrollAfterEditor);
        if (editor != null) out.putBundle("draft", editor.snapshot());
    }

    @Override
    protected void onResume() {
        super.onResume();
        root.post(refreshReminders);
        startClocks();
    }

    private void refreshReminderState() {
        try {
            TrackerStore.State state = store.read();
            boolean hasReminders = state.trackers().stream().anyMatch(tracker -> !tracker.reminders().isEmpty());
            boolean showingNotificationSettings = screen == Screen.SETTINGS;
            if (!hasReminders && !showingNotificationSettings) return;

            boolean exactNow = ReminderReceiver.canScheduleExactly(this);
            boolean exactChanged = exactAlarms != null && exactNow != exactAlarms;
            boolean notificationsNow = ReminderReceiver.notificationsEnabled(this);
            boolean notificationsChanged = notificationsNow != notifications;
            exactAlarms = exactNow;
            notifications = notificationsNow;
            if (hasReminders) ReminderReceiver.recover(this, state, exactChanged);
            if ((screen == Screen.SETTINGS || screen == Screen.TRACKER) && (exactChanged || notificationsChanged)) {
                render(scroll.getScrollY());
            }
        } catch (IllegalStateException error) {
            android.util.Log.w("ClearDays", "Could not refresh reminder state", error);
        }
    }

    @Override
    protected void onPause() {
        root.removeCallbacks(refreshReminders);
        handler.removeCallbacks(tick);
        super.onPause();
    }

    @SuppressLint("GestureBackNavigation")
    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() {
        // Android 12 and earlier use the legacy back callback.
        if (screen == Screen.HOME) super.onBackPressed();
        else navigateBack();
    }

    private void navigateBack() {
        if (editor != null) closeEditor();
        else showHome();
    }

    private void updateBackCallback() {
        if (Build.VERSION.SDK_INT < 33) return;
        OnBackInvokedDispatcher dispatcher = getOnBackInvokedDispatcher();
        if (screen == Screen.HOME && backCallback != null) {
            dispatcher.unregisterOnBackInvokedCallback(backCallback);
            backCallback = null;
        } else if (screen != Screen.HOME && backCallback == null) {
            backCallback = this::navigateBack;
            dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, backCallback);
        }
    }

    @SuppressWarnings("deprecation")
    private void makeLayout() {
        root = new FrameLayout(this);
        root.setBackgroundColor(ui.PAGE);
        if (Build.VERSION.SDK_INT >= 29) root.setForceDarkAllowed(false);
        page = ui.column();
        page.setFocusableInTouchMode(true);
        page.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        header = ui.row();
        page.addView(header, new LinearLayout.LayoutParams(-1, -2));
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        body = ui.column();
        scroll.addView(body, new ScrollView.LayoutParams(-1, -2));
        page.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        footer = ui.column();
        page.addView(footer, new LinearLayout.LayoutParams(-1, -2));
        root.addView(page, new FrameLayout.LayoutParams(-1, -1, Gravity.TOP | Gravity.CENTER_HORIZONTAL));

        if (Build.VERSION.SDK_INT >= 30) {
            if (Build.VERSION.SDK_INT < 35) {
                getWindow().setDecorFitsSystemWindows(false);
                getWindow().setStatusBarColor(Color.TRANSPARENT);
                getWindow().setNavigationBarColor(Color.TRANSPARENT);
            }
            getWindow().setNavigationBarContrastEnforced(false);
            root.setOnApplyWindowInsetsListener((view, insets) -> {
                var safe = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                var keyboard = insets.getInsets(WindowInsets.Type.ime());
                root.setPadding(safe.left, safe.top, safe.right, Math.max(safe.bottom, keyboard.bottom));
                WindowInsetsController bars = view.getWindowInsetsController();
                if (bars != null) {
                    int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                    int desired = ui.darkPage ? 0 : light;
                    if ((bars.getSystemBarsAppearance() & light) != desired) {
                        bars.setSystemBarsAppearance(desired, light);
                    }
                }
                return WindowInsets.CONSUMED;
            });
        } else {
            getWindow().setStatusBarColor(ui.PAGE);
            getWindow().setNavigationBarColor(ui.PAGE);
            getWindow().getDecorView().setSystemUiVisibility(ui.darkPage ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                    | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        }
        root.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            int width = Math.min(right - left - root.getPaddingLeft() - root.getPaddingRight(), ui.dp(620));
            var params = page.getLayoutParams();
            if (width > 0 && params.width != width) {
                params.width = width;
                page.post(() -> page.setLayoutParams(params));
            }
        });
        setContentView(root);
    }

    private void render(int scrollTo) {
        handler.removeCallbacks(tick);
        clocks.clear();
        header.removeAllViews();
        body.removeAllViews();
        footer.removeAllViews();
        footer.setVisibility(View.GONE);
        editor = null;
        try {
            TrackerStore.State state = store.read();
            Tracker tracker = state.tracker(trackerId);
            if (tracker == null && (screen == Screen.TRACKER || screen == Screen.EDIT_REMINDER
                    || screen == Screen.SOBRIETY_DATE || (screen == Screen.EDIT_TRACKER && trackerId != null))) {
                screen = Screen.HOME;
                trackerId = null;
            }
            ui.pad(body, 22, 10, 22, 26);
            switch (screen) {
                case HOME -> home(state);
                case TRACKER -> detail(tracker);
                case SETTINGS -> settings(state);
                case EDIT_TRACKER -> {
                    backHeader(tracker == null ? "New tracker" : "Edit tracker", this::closeEditor);
                    editor = Editors.tracker(this, tracker, draft);
                }
                case EDIT_REMINDER -> {
                    backHeader("Reminder", this::closeEditor);
                    editor = Editors.reminder(this, tracker, draft);
                }
                case SOBRIETY_DATE -> {
                    backHeader("Sobriety date", this::closeEditor);
                    editor = Editors.sobrietyDate(this, tracker, draft);
                }
            }
            draft = null;
        } catch (IllegalStateException error) {
            android.util.Log.e("ClearDays", "Could not open local tracker data", error);
            backHeader(getString(R.string.app_name), this::showHome);
            body.addView(ui.copy("Your local tracker data couldn’t be opened.", ui.PAGE_MUTED));
            ui.gap(body, 12);
            body.addView(ui.button("Try again", true, view -> render(0)));
        }
        updateBackCallback();
        page.requestFocus();
        scroll.scrollTo(0, 0);
        if (scrollTo > 0) scroll.post(() -> scroll.scrollTo(0, scrollTo));
        startClocks();
    }

    private void startClocks() {
        handler.removeCallbacks(tick);
        if (!clocks.isEmpty()) tick.run();
    }

    private void showHome() {
        go(Screen.HOME, null, null, 0);
    }

    private void go(Screen next, String id, Bundle initial, int scrollTo) {
        hideKeyboard();
        if (next != Screen.TRACKER) undo = null;
        screen = next;
        trackerId = id;
        draft = initial;
        render(scrollTo);
    }

    private void openEditor(Screen next, Tracker tracker, Bundle initial) {
        scrollAfterEditor = scroll.getScrollY();
        go(next, tracker == null ? null : tracker.id(), initial, 0);
    }

    void closeEditor() {
        go(trackerId == null ? Screen.HOME : Screen.TRACKER, trackerId, null, scrollAfterEditor);
    }

    void trackerSaved(String id, boolean created) {
        go(Screen.TRACKER, id, null, created ? 0 : scrollAfterEditor);
    }

    void saveReminder(String id, Reminder reminder) {
        ReminderReceiver.createChannel(this);
        ReminderReceiver.cancel(this, id, reminder.id());
        ReminderReceiver.schedule(this, id, reminder);
        go(Screen.TRACKER, id, null, scrollAfterEditor);
        if (!askedForNotifications()) requestNotificationPermission(false);
        Toast.makeText(this, "Reminder saved", Toast.LENGTH_SHORT).show();
    }

    private void hideKeyboard() {
        View focused = getCurrentFocus();
        if (focused != null) {
            getSystemService(InputMethodManager.class).hideSoftInputFromWindow(focused.getWindowToken(), 0);
        }
    }

    void primaryAction(String label, View.OnClickListener listener) {
        footer.setVisibility(View.VISIBLE);
        footer.setBackgroundColor(ui.PAGE);
        View edge = new View(this);
        edge.setBackgroundColor(Design.mix(ui.PAGE, ui.PAGE_INK, 0.14f));
        footer.addView(edge, new LinearLayout.LayoutParams(-1, ui.dp(1)));
        LinearLayout area = ui.column();
        ui.pad(area, 22, 12, 22, 12);
        area.addView(ui.button(label, true, listener));
        footer.addView(area);
    }

    private void home(TrackerStore.State state) {
        ui.pad(header, 22, 9, 22, 13);
        View logo = ui.icon(Glyph.SPARK, ui.ON_ACCENT, 24);
        logo.setBackground(ui.shape(ui.ACCENT, 13, 0));
        header.addView(logo, new LinearLayout.LayoutParams(ui.dp(43), ui.dp(43)));
        ui.gap(header, 10);
        TextView wordmark = ui.title(getString(R.string.app_name), 33, ui.PAGE_INK);
        header.addView(wordmark, new LinearLayout.LayoutParams(0, -2, 1));
        header.addView(ui.iconButton(Glyph.GEAR, "Settings", view -> go(Screen.SETTINGS, null, null, 0)),
                new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));

        LinearLayout hero = hero(body, 24, 26);
        hero.addView(ui.title("One day\nat a time.", 59, ui.BANNER_INK));
        ui.gap(hero, 12);
        TextView caption = ui.copy("A private space to track your clean time.", ui.BANNER_MUTED);
        hero.addView(caption, new LinearLayout.LayoutParams(-2, -2));

        ui.gap(body, 24);
        body.addView(ui.title("Your trackers", 36, ui.PAGE_INK));
        ui.gap(body, 12);
        if (state.trackers().isEmpty()) {
            emptyTrackers();
        } else {
            for (Tracker tracker : state.trackers()) {
                trackerCard(tracker);
                ui.gap(body, 10);
            }
        }
        primaryAction("+ New tracker", view -> openEditor(Screen.EDIT_TRACKER, null, null));
    }

    private LinearLayout hero(LinearLayout parent, int horizontal, int vertical) {
        FrameLayout frame = ui.hero();
        LinearLayout content = ui.column();
        ui.pad(content, horizontal, vertical, horizontal, vertical);
        frame.addView(content, new FrameLayout.LayoutParams(-1, -2));
        parent.addView(frame, new LinearLayout.LayoutParams(-1, -2));
        return content;
    }

    private void emptyTrackers() {
        LinearLayout card = ui.card(20);
        View mark = badge(Glyph.LEAF, ui.SOFT, 20);
        card.addView(mark, new LinearLayout.LayoutParams(ui.dp(43), ui.dp(43)));
        ui.gap(card, 13);
        card.addView(ui.title("Add your first tracker", 31, ui.INK));
        ui.gap(card, 6);
        card.addView(ui.copy("Give it a name and choose the date you got clean. You can add a separate tracker for each addiction.", ui.MUTED));
        body.addView(card);
    }

    private void backHeader(String title, Runnable back) {
        ui.pad(header, 22, 9, 22, 11);
        header.addView(ui.iconButton(Glyph.BACK, "Back", view -> back.run()),
                new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        ui.gap(header, 12);
        header.addView(ui.title(title, 33, ui.PAGE_INK), new LinearLayout.LayoutParams(0, -2, 1));
    }

    private void trackerCard(Tracker tracker) {
        LinearLayout card = ui.row();
        card.setBackground(ui.ripple(ui.PAPER, 20, ui.LINE));
        ui.pad(card, 15, 15, 11, 15);
        View mark = badge(Glyph.SPARK, tracker.color(), 23);
        card.addView(mark, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        ui.gap(card, 13);
        LinearLayout text = ui.column();
        text.addView(ui.text(tracker.name(), 18, ui.INK, BOLD));
        ui.gap(text, 5);
        TextView elapsed = ui.text("", 15, ui.MUTED, REGULAR);
        text.addView(elapsed);
        clocks.add(() -> {
            String value = getString(R.string.clean_duration, Elapsed.between(tracker.start(), Instant.now()).compact());
            if (!value.contentEquals(elapsed.getText())) elapsed.setText(value);
        });
        card.addView(text, new LinearLayout.LayoutParams(0, -2, 1f));
        card.addView(ui.icon(Glyph.ARROW, ui.MUTED, 19), new LinearLayout.LayoutParams(ui.dp(29), ui.dp(29)));
        card.setFocusable(true);
        card.setOnClickListener(view -> go(Screen.TRACKER, tracker.id(), null, 0));
        body.addView(card);
    }

    void dateSaved(Tracker previous, Instant at) {
        undo = new DateChange(previous.id(), previous.start(), at);
        clearOldNotifications(previous);
        go(Screen.TRACKER, previous.id(), null, 0);
    }

    private void clearOldNotifications(Tracker tracker) {
        for (Reminder reminder : tracker.reminders()) {
            getSystemService(android.app.NotificationManager.class).cancel(reminder.id(), 1);
        }
    }

    private void undoDate(DateChange change) {
        Tracker latest = store.read().tracker(change.id());
        Instant now = Instant.now();
        if (latest == null || !latest.start().equals(change.after()) || change.before().isAfter(now)
                || !store.saveTracker(latest.withStart(change.before(), now))) {
            Toast.makeText(this, "Couldn’t restore the date.", Toast.LENGTH_LONG).show();
            return;
        }
        clearOldNotifications(latest);
        undo = null;
        render(0);
    }

    private void trackerMenu(View anchor, Tracker tracker) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add(0, 1, 0, "Update sobriety date").setOnMenuItemClickListener(item -> {
            openEditor(Screen.SOBRIETY_DATE, tracker, null);
            return true;
        });
        menu.getMenu().add(0, 2, 1, "Edit tracker").setOnMenuItemClickListener(item -> {
            openEditor(Screen.EDIT_TRACKER, tracker, null);
            return true;
        });
        menu.show();
    }

    private void detail(Tracker tracker) {
        backHeader("Your trackers", this::showHome);
        header.addView(ui.iconButton(Glyph.MORE, "Tracker options", v -> trackerMenu(v, tracker)),
                new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        DateChange change = undo;
        if (change != null && change.id().equals(tracker.id()) && change.after().equals(tracker.start())) {
            LinearLayout message = ui.row();
            message.addView(ui.copy("Sobriety date updated", ui.PAGE_INK), new LinearLayout.LayoutParams(0, -2, 1));
            message.addView(ui.button("Undo", false, v -> undoDate(change)));
            body.addView(message);
            ui.gap(body, 12);
        }
        int foreground = TrackerColor.foreground(tracker.color());
        LinearLayout panel = ui.column();
        panel.setBackground(ui.shape(tracker.color(), 27, ui.LINE));
        ui.pad(panel, 21, 21, 21, 21);
        body.addView(panel);
        panel.addView(ui.title(tracker.name(), 43, foreground));
        ui.gap(panel, 7);
        panel.addView(ui.label("CLEAN TIME", foreground));
        ui.gap(panel, 12);
        LinearLayout counts = ui.row();
        counts.setBaselineAligned(false);
        counts.setGravity(Gravity.TOP);
        panel.addView(counts);
        TextView days = counter(counts, "Days", foreground);
        TextView hours = counter(counts, "Hours", foreground);
        TextView minutes = counter(counts, "Minutes", foreground);
        clocks.add(() -> {
            Elapsed elapsed = Elapsed.between(tracker.start(), Instant.now());
            setCounter(days, elapsed.days(), "days");
            setCounter(hours, elapsed.hours(), "hours");
            setCounter(minutes, elapsed.minutes(), "minutes");
        });
        ui.gap(panel, 15);
        panel.addView(ui.copy("Since " + dateTime(tracker.start()), foreground));

        ui.gap(body, 23);
        reminders(tracker);
        ui.gap(body, 23);
        milestones(tracker);

        if (!tracker.motivation().isEmpty()) {
            ui.gap(body, 23);
            sectionTitle("My reason");
            LinearLayout card = ui.card(16);
            card.addView(ui.copy(tracker.motivation(), ui.INK));
            body.addView(card);
        }
    }

    private TextView counter(LinearLayout row, String label, int foreground) {
        LinearLayout column = ui.column();
        TextView value = ui.title("", 49, foreground);
        if (Build.VERSION.SDK_INT >= 28) value.setAccessibilityHeading(false);
        value.setAutoSizeTextTypeUniformWithConfiguration(24, 49, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        value.setMaxLines(1);
        column.addView(value, new LinearLayout.LayoutParams(-1, -2));
        TextView units = ui.copy(label, foreground);
        units.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        column.addView(units);
        row.addView(column, new LinearLayout.LayoutParams(0, -2, 1f));
        return value;
    }

    private void setCounter(TextView counter, long value, String units) {
        String text = Long.toString(value);
        if (!text.contentEquals(counter.getText())) {
            counter.setText(text);
            counter.setContentDescription(text + " " + units);
        }
    }

    private void reminders(Tracker tracker) {
        LinearLayout title = ui.row();
        title.addView(ui.title("Reminders", 34, ui.PAGE_INK), new LinearLayout.LayoutParams(0, -2, 1));
        title.addView(ui.button("+ Add", false, view -> openEditor(Screen.EDIT_REMINDER, tracker, null)));
        body.addView(title);
        ui.gap(body, 10);
        if (tracker.reminders().isEmpty()) {
            LinearLayout card = ui.card(16);
            card.addView(ui.copy("Choose when you’d like a reminder to check your clean time.", ui.MUTED));
            body.addView(card);
            return;
        }

        notifications = ReminderReceiver.notificationsEnabled(this);
        if (!notifications) {
            body.addView(ui.button("Enable notifications", false, view -> requestNotificationPermission(true)));
            ui.gap(body, 8);
        }
        for (Reminder reminder : tracker.reminders()) {
            LinearLayout row = ui.row();
            row.setBackground(ui.ripple(ui.PAPER, 18, ui.LINE));
            ui.pad(row, 12, 10, 9, 10);
            row.addView(badge(Glyph.BELL, tracker.color(), 19), new LinearLayout.LayoutParams(ui.dp(39), ui.dp(39)));
            ui.gap(row, 11);
            LinearLayout labels = ui.column();
            labels.addView(ui.text(time(reminder.schedule().time()), 17, ui.INK, BOLD));
            ui.gap(labels, 4);
            labels.addView(ui.copy(scheduleLabel(reminder), ui.MUTED));
            row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
            row.addView(ui.icon(Glyph.ARROW, ui.MUTED, 18), new LinearLayout.LayoutParams(ui.dp(30), ui.dp(30)));
            row.setFocusable(true);
            row.setOnClickListener(view -> {
                Bundle initial = new Bundle();
                initial.putString("reminderId", reminder.id());
                openEditor(Screen.EDIT_REMINDER, tracker, initial);
            });
            body.addView(row);
            ui.gap(body, 7);
        }
    }

    private String scheduleLabel(Reminder reminder) {
        Schedule rule = reminder.schedule();
        return switch (rule.repeat()) {
            case DAILY -> "Every day";
            case WEEKLY -> weekdayNames(rule.weekdays());
            case ONCE -> {
                String date = date(rule.date());
                if (reminder.delivered() != null) yield date + " · Completed";
                Instant at = rule.date().atTime(rule.time()).atZone(zone()).toInstant();
                if (at.isBefore(Instant.now())) yield date + " · Past";
                yield date + " · Once";
            }
        };
    }

    private String weekdayNames(int mask) {
        if (mask == 127) return "Every day";
        List<String> names = new ArrayList<>();
        for (DayOfWeek day : DayOfWeek.values()) {
            if ((mask & (1 << (day.getValue() - 1))) != 0) {
                names.add(day.getDisplayName(TextStyle.SHORT, Locale.getDefault()));
            }
        }
        return String.join(", ", names);
    }

    private void milestones(Tracker tracker) {
        LinearLayout card = ui.card(16);
        TextView title = ui.text("", 17, ui.INK, BOLD);
        TextView when = ui.copy("", ui.MUTED);
        card.addView(title);
        ui.gap(card, 5);
        card.addView(when);
        clocks.add(new Runnable() {
            private long lastDays = -1;

            @Override public void run() {
                long days = Elapsed.between(tracker.start(), Instant.now()).days();
                if (days == lastDays) return;
                lastDays = days;
                for (int mark : MILESTONES) {
                    if (days > mark) continue;
                    String duration = mark == 1 ? "1 day" : mark + " days";
                    title.setText(getString(days == mark ? R.string.milestone_today : R.string.milestone_next, duration));
                    when.setText(dateTime(tracker.start().plus(mark, ChronoUnit.DAYS)));
                    return;
                }
                card.setVisibility(View.GONE);
            }
        });
        body.addView(card);
    }

    private void settings(TrackerStore.State state) {
        ReminderReceiver.createChannel(this);
        notifications = ReminderReceiver.notificationsEnabled(this);
        backHeader("Settings", this::showHome);
        sectionTitle("Appearance");
        ui.appearance.options(ui, body);
        ui.gap(body, 24);
        sectionTitle("Notifications");
        LinearLayout card = ui.card(16);
        card.addView(ui.text(notifications ? "Notifications enabled" : "Notifications off",
                17, ui.INK, BOLD));
        ui.gap(card, 9);
        card.addView(ui.button("Android notification settings", false, view -> openNotificationSettings()));
        ui.gap(card, 14);
        ui.divider(card);
        ui.gap(card, 14);

        Switch details = new Switch(this);
        details.setText(R.string.detailed_notifications);
        details.setTextSize(16);
        details.setThumbTintList(ui.controlColors());
        details.setTrackTintList(android.content.res.ColorStateList.valueOf(ui.MUTED));
        details.setTextColor(ui.INK);
        details.setTypeface(BOLD);
        details.setMinHeight(ui.dp(48));
        details.setChecked(state.detailedNotifications());
        card.addView(details);
        card.addView(ui.copy("Include the tracker name and clean time in notifications. Off by default.", ui.MUTED));
        details.setOnCheckedChangeListener((button, checked) -> {
            TrackerStore.State current = store.read();
            if (!store.write(new TrackerStore.State(current.trackers(), checked))) {
                Toast.makeText(this, "Couldn’t save the setting.", Toast.LENGTH_LONG).show();
                render(scroll.getScrollY());
            } else if (!checked) {
                getSystemService(android.app.NotificationManager.class).cancelAll();
            }
        });
        if (Build.VERSION.SDK_INT >= 31) {
            ui.gap(card, 15);
            ui.divider(card);
            ui.gap(card, 14);
            boolean exact = ReminderReceiver.canScheduleExactly(this);
            exactAlarms = exact;
            card.addView(ui.text(exact ? "Precise timing enabled" : "Approximate reminder timing", 17, ui.INK, BOLD));
            ui.gap(card, 7);
            card.addView(ui.copy(exact ? "Android allows reminders at your chosen time."
                    : "Android may delay reminders. Enable Alarms & reminders for more precise timing.", ui.MUTED));
            ui.gap(card, 10);
            card.addView(ui.button("Alarms & reminders", false, view -> openExactAlarmSettings()));
        }
        body.addView(card);

        ui.gap(body, 24);
        sectionTitle("Privacy");
        LinearLayout privacy = ui.card(16);
        LinearLayout line = ui.row();
        line.addView(badge(Glyph.LOCK, ui.SOFT, 20), new LinearLayout.LayoutParams(ui.dp(39), ui.dp(39)));
        ui.gap(line, 11);
        line.addView(ui.text("Stored on this device", 17, ui.INK, BOLD), new LinearLayout.LayoutParams(0, -2, 1));
        privacy.addView(line);
        ui.gap(privacy, 9);
        privacy.addView(ui.copy("Clear Days works offline and needs no account. Uninstalling the app or clearing its storage removes your trackers.", ui.MUTED));
        ui.gap(privacy, 14);
        privacy.addView(ui.button("Export trackers", false, view -> Backup.exportFile(this)));
        ui.gap(privacy, 8);
        privacy.addView(ui.button("Import trackers", false, view -> Backup.importFile(this)));
        body.addView(privacy);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result == RESULT_OK && data != null && data.getData() != null) {
            Backup.handle(this, request, data.getData());
        }
    }

    void imported(TrackerStore.State state) {
        showHome();
        ReminderReceiver.createChannel(this);
        ReminderReceiver.recover(this, state, true);
        if (state.trackers().stream().anyMatch(t -> !t.reminders().isEmpty())) {
            requestNotificationPermission(false);
        }
    }

    private void sectionTitle(String value) {
        body.addView(ui.title(value, 34, ui.PAGE_INK));
        ui.gap(body, 9);
    }

    private View badge(Glyph glyph, int fill, int size) {
        View view = ui.icon(glyph, TrackerColor.foreground(fill), size);
        view.setBackground(ui.shape(fill, 13, 0));
        return view;
    }

    void confirm(String title, String message, String action, Runnable onConfirm) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setNegativeButton("Cancel", null)
                .setPositiveButton(action, (dialog, which) -> onConfirm.run())
                .show();
    }

    void deleteTracker(String id) {
        Tracker current = store.read().tracker(id);
        if (current == null) return;
        confirm("Delete tracker?", "This removes the sobriety date, reminders and personal note for this tracker.",
                "Delete", () -> {
                    if (!store.removeTracker(id)) {
                        Toast.makeText(this, "Couldn’t delete the tracker.", Toast.LENGTH_LONG).show();
                        return;
                    }
                    for (Reminder reminder : current.reminders()) ReminderReceiver.cancel(this, id, reminder.id());
                    showHome();
                });
    }

    void deleteReminder(String id, String reminderId) {
        Tracker current = store.read().tracker(id);
        if (current == null) return;
        confirm("Delete reminder?", "This removes the scheduled notification.", "Delete", () -> {
            Tracker latest = store.read().tracker(id);
            if (latest == null) return;
            List<Reminder> remaining = new ArrayList<>(latest.reminders());
            remaining.removeIf(reminder -> reminder.id().equals(reminderId));
            if (!store.saveTracker(latest.withReminders(remaining))) {
                Toast.makeText(this, "Couldn’t delete the reminder.", Toast.LENGTH_LONG).show();
                return;
            }
            ReminderReceiver.cancel(this, id, reminderId);
            closeEditor();
        });
    }

    private boolean askedForNotifications() {
        return getPreferences(MODE_PRIVATE).getBoolean("askedForNotifications", false);
    }

    private void requestNotificationPermission(boolean userInitiated) {
        if (ReminderReceiver.notificationsEnabled(this)) return;
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
                && (!askedForNotifications() || shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))) {
            getPreferences(MODE_PRIVATE).edit().putBoolean("askedForNotifications", true).apply();
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, NOTIFICATION_REQUEST);
        } else if (userInitiated) {
            openNotificationSettings();
        }
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request == NOTIFICATION_REQUEST && editor == null) {
            notifications = ReminderReceiver.notificationsEnabled(this);
            render(scroll.getScrollY());
        }
    }

    private void openNotificationSettings() {
        startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
    }

    private void openExactAlarmSettings() {
        if (Build.VERSION.SDK_INT < 31) return;
        try {
            startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                    Uri.parse("package:" + getPackageName())));
        } catch (ActivityNotFoundException error) {
            Toast.makeText(this, "This device has no alarm access screen.", Toast.LENGTH_SHORT).show();
        }
    }

    LocalDate today() {
        return LocalDate.now(zone());
    }

    ZoneId zone() {
        return ZoneId.systemDefault();
    }

    String date(LocalDate date) {
        return DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.getDefault()).format(date);
    }

    String time(LocalTime time) {
        String pattern = android.text.format.DateFormat.is24HourFormat(this) ? "HH:mm" : "h:mm a";
        return time.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()));
    }

    String dateTime(Instant instant) {
        var local = instant.atZone(zone());
        return date(local.toLocalDate()) + " · " + time(local.toLocalTime().truncatedTo(ChronoUnit.MINUTES));
    }
}
