package app.cleardays.tracker;

import android.graphics.Color;

import java.util.Locale;

final class TrackerColor {
    static final int[] ORIGINAL = {0xFFDAE8CE, 0xFFF5DFC9, 0xFFD9E6F3, 0xFFEADDF0, 0xFFF4E9B6};

    static int normalize(int value) {
        if (value >= 0 && value < ORIGINAL.length) return ORIGINAL[value];
        return value | 0xff000000;
    }

    static String hex(int color) {
        return String.format(Locale.ROOT, "#%06X", color & 0xffffff);
    }

    static int foreground(int color) {
        return Color.luminance(color) > 0.1791288 ? Color.BLACK : Color.WHITE;
    }

    private TrackerColor() {}
}
