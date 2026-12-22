package app.cleardays.tracker;

import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import java.util.function.Predicate;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36, qualifiers = "w390dp-h944dp-port-notnight-xhdpi")
public class AppearanceTest {
    private final SharedPreferences prefs = RuntimeEnvironment.getApplication()
            .getSharedPreferences("appearance", 0);

    private MainActivity launch() {
        MainActivity app = Robolectric.buildActivity(MainActivity.class).setup().get();
        shadowOf(Looper.getMainLooper()).idle();
        return app;
    }

    private static View find(View v, Predicate<View> matches) {
        if (matches.test(v)) return v;
        if (v instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                View result = find(group.getChildAt(i), matches);
                if (result != null) return result;
            }
        }
        return null;
    }

    private static View item(MainActivity app, String name) {
        View result = find(app.getWindow().getDecorView(), v ->
                (v instanceof TextView text && name.contentEquals(text.getText()))
                || name.equals(v.getContentDescription()));
        assertNotNull(name, result);
        return result;
    }

    private static void click(MainActivity app, String name) {
        View view = item(app, name);
        while (!view.isClickable()) view = (View) view.getParent();
        assertTrue(view.performClick());
    }

    @Test public void systemUsesNeutralLightByDefault() {
        MainActivity app = launch();
        assertEquals(Color.WHITE, app.ui.PAGE);
        assertEquals(0xff305fc7, app.ui.ACCENT);
        assertFalse(app.ui.darkPage);
        assertTrue(item(app, "+ New tracker").isShown());
        click(app, "Settings");
        assertTrue(item(app, "Default").isSelected());
        assertTrue(item(app, "System").isSelected());
        click(app, "Custom");
        assertEquals(2, prefs.getInt("style", -1));
    }

    @Test @Config(qualifiers = "+night")
    public void systemUsesNeutralDarkAtNight() {
        MainActivity app = launch();
        assertTrue(app.ui.appearance.dark);
        assertTrue(app.ui.darkPage);
        assertEquals(0xff111317, app.ui.PAGE);
        assertEquals(0xff96baff, app.ui.ACCENT);
        assertTrue(Design.contrast(app.ui.BANNER, app.ui.BANNER_MUTED) >= 4.5);
    }

    @Test public void customColorsPersistPerThemeAndResetIndependently() {
        prefs.edit().putInt("style", 2).putInt("mode", 1).putInt("dark.accent", 0xffdb8877).apply();
        String[] roles = {"Accent", "Background", "Cards", "Home banner"};
        String[] values = {"FAD812", "050505", "F4EEC0", "795A8C"};
        for (int i = 0; i < roles.length; i++) {
            MainActivity app = launch();
            click(app, "Settings");
            click(app, roles[i]);
            AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
            EditText input = (EditText) find(dialog.getWindow().getDecorView(), v -> v instanceof EditText);
            input.setText(values[i]);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            assertFalse(dialog.isShowing());
        }
        MainActivity app = launch();
        Design ui = app.ui;
        assertEquals(0xfffad812, ui.ACCENT);
        assertEquals(0xff050505, ui.PAGE);
        assertTrue(ui.darkPage);
        assertEquals(0xfff4eec0, ui.PAPER);
        assertEquals(0xff795a8c, ui.BANNER);
        assertTrue(Design.contrast(ui.PAGE, ui.PAGE_INK) >= 4.5);
        assertTrue(Design.contrast(ui.PAPER, ui.MUTED) >= 4.5);
        assertTrue(Design.contrast(ui.ACCENT, ui.ON_ACCENT) >= 4.5);
        click(app, "Settings");
        click(app, "Reset light colors");
        AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(0xff305fc7, launch().ui.ACCENT);
        prefs.edit().putInt("mode", 2).apply();
        assertEquals(0xffdb8877, launch().ui.ACCENT);
    }

    @Test public void cancelAndInvalidHexLeavePaletteUntouched() {
        prefs.edit().putInt("style", 2).apply();
        MainActivity app = launch();
        click(app, "Settings");
        click(app, "Accent");
        AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
        EditText input = (EditText) find(dialog.getWindow().getDecorView(), v -> v instanceof EditText);
        input.setText("#12ab");
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        assertTrue(dialog.isShowing());
        input.setText("#ffeedd");
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertFalse(prefs.contains("light.accent"));
        assertEquals(0xff305fc7, launch().ui.ACCENT);
    }

    @Test public void changingStyleDoesNotModifyTrackerColors() {
        MainActivity app = launch();
        click(app, "+ New tracker");
        ((EditText) find(app.body, v -> v instanceof EditText)).setText("Test");
        click(app, "Create tracker");
        TrackerStore.State before = app.store.read();
        assertEquals(0xffdce9ff, before.trackers().get(0).color());
        prefs.edit().putInt("style", 2).putInt("light.accent", 0xff330000).apply();
        assertEquals(before, launch().store.read());
        prefs.edit().putInt("style", 1).apply();
        assertEquals(before, launch().store.read());
    }

    @Test public void foregroundsAreReadableOnArbitraryColors() {
        java.util.Random random = new java.util.Random(2026L);
        for (int i = 0; i < 4096; i++) {
            int fill = random.nextInt() | 0xff000000;
            int text = Design.readable(random.nextInt() | 0xff000000, fill);
            assertTrue(Design.contrast(fill, text) >= 4.5);
        }
    }
}
