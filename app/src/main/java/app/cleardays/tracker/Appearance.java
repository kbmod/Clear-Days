package app.cleardays.tracker;

import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

final class Appearance {
    private final MainActivity app;
    private final SharedPreferences prefs;
    final boolean dark;
    final boolean material;
    final boolean custom;
    private final String prefix;

    // Stable keys keep the two palettes independent when System changes the theme.
    enum Role {
        ACCENT("accent", "Accent", 0xFF305FC7, 0xFF96BAFF),
        PAGE("page", "Background", 0xFFFFFFFF, 0xFF111317),
        CARD("card", "Cards", 0xFFFFFFFF, 0xFF1D2026),
        BANNER("banner", "Home banner", 0xFFEBF2FF, 0xFF1C2639);

        final String key, label;
        final int light, dark;

        Role(String key, String label, int light, int dark) {
            this.key = key;
            this.label = label;
            this.light = light;
            this.dark = dark;
        }
    }

    Appearance(MainActivity app) {
        this.app = app;
        prefs = app.getSharedPreferences("appearance", MainActivity.MODE_PRIVATE);
        boolean night = (app.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        dark = switch (prefs.getInt("mode", 0)) {
            case 1 -> false;
            case 2 -> true;
            default -> night;
        };
        prefix = dark ? "dark." : "light.";
        int style = prefs.getInt("style", 0);
        material = style == 1;
        custom = style == 2;
        app.setTheme(material ? (dark ? R.style.MaterialDark : R.style.MaterialLight)
                : (dark ? R.style.ClassicDark : R.style.Theme_ClearDays));
    }

    int color(Role role) {
        int fallback = dark ? role.dark : role.light;
        if (custom) return prefs.getInt(prefix + role.key, fallback);
        if (!material) return fallback;
        return switch (role) {
            case ACCENT -> app.getColor(dark ? R.color.primary_dark : R.color.primary_light);
            case PAGE -> app.getColor(dark ? R.color.surface_dark : R.color.surface_light);
            case CARD -> app.getColor(dark ? R.color.paper_dark : R.color.paper_light);
            case BANNER -> Design.mix(color(Role.CARD), color(Role.ACCENT), 0.14f);
        };
    }

    int tone(int light, int night, int dynamicLight, int dynamicDark) {
        return material
                ? app.getColor(dark ? dynamicDark : dynamicLight) : (dark ? night : light);
    }

    void options(Design ui, LinearLayout body) {
        LinearLayout card = ui.card(16);
        choices(ui, card, "Theme", "mode", "System", "Light", "Dark");
        ui.gap(card, 16);
        choices(ui, card, "Interface colors", "style", "Default", "Material", "Custom");
        ui.gap(card, 10);
        if (custom) {
            String mode = dark ? "dark" : "light";
            card.addView(ui.copy("Editing the " + mode + " theme. Tracker colors stay separate.", ui.MUTED));
            ui.gap(card, 10);
            for (Role role : Role.values()) addSwatch(ui, card, role);
            ui.gap(card, 10);
            card.addView(ui.button("Reset " + mode + " colors", false, v ->
                    app.confirm("Reset " + mode + " colors?", "Restore the four default colors for this theme?",
                            "Reset", () -> {
                                SharedPreferences.Editor edit = prefs.edit();
                                for (Role role : Role.values()) edit.remove(prefix + role.key);
                                edit.apply();
                                app.recreate();
                            })));
        } else {
            card.addView(ui.copy(material
                    ? "Material uses your phone’s colors on Android 12 and later."
                    : "Blue accents on a white or charcoal background. Choose Custom to set your own colors.", ui.MUTED));
        }
        body.addView(card);
    }

    private void addSwatch(Design ui, LinearLayout card, Role role) {
        int value = color(role);
        LinearLayout row = ui.row();
        row.setBackground(ui.ripple(ui.PAPER, 13, 0));
        row.setMinimumHeight(ui.dp(56));
        ui.pad(row, 4, 6, 4, 6);
        View swatch = new View(app);
        swatch.setBackground(ui.shape(value, 11, ui.LINE));
        row.addView(swatch, new LinearLayout.LayoutParams(ui.dp(35), ui.dp(35)));
        ui.gap(row, 12);
        row.addView(ui.text(role.label, 15, ui.INK, Design.BOLD), new LinearLayout.LayoutParams(0, -2, 1));
        TextView hex = ui.text(TrackerColor.hex(value), 13, ui.MUTED, Design.REGULAR);
        row.addView(hex);
        ui.gap(row, 6);
        row.addView(ui.icon(Design.Glyph.ARROW, ui.MUTED, 16), new LinearLayout.LayoutParams(ui.dp(18), ui.dp(22)));
        row.setFocusable(true);
        row.setContentDescription(role.label + ", " + TrackerColor.hex(value));
        row.setOnClickListener(v -> new ColorPicker(app, value, role.label, selected -> {
            if (value == selected) return;
            prefs.edit().putInt(prefix + role.key, selected).apply();
            app.recreate();
        }).show());
        card.addView(row);
    }

    private void choices(Design ui, LinearLayout card, String label, String key, String... choices) {
        card.addView(ui.text(label, 16, ui.INK, Design.BOLD));
        ui.gap(card, 8);
        LinearLayout row = ui.row();
        for (int i = 0; i < choices.length; i++) {
            int value = i;
            boolean selected = prefs.getInt(key, 0) == i;
            Button button = ui.button(choices[i], selected, v -> {
                if (selected) return;
                prefs.edit().putInt(key, value).apply();
                app.recreate();
            });
            button.setSelected(selected);
            ui.pad(button, 4, 9, 4, 9);
            if (i > 0) ui.gap(row, 6);
            row.addView(button, new LinearLayout.LayoutParams(0, -2, 1));
        }
        card.addView(row);
    }
}
