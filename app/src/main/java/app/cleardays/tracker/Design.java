package app.cleardays.tracker;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

final class Design {
    final Appearance appearance;
    final int PAGE, PAGE_INK, PAGE_MUTED, PAGE_DANGER;
    final int PAPER, INK, MUTED, LINE, DANGER;
    final int ACCENT, ON_ACCENT, SOFT, BANNER, BANNER_INK, BANNER_MUTED;
    final boolean darkPage;
    static final Typeface REGULAR = Typeface.create("sans-serif", Typeface.NORMAL);
    static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    static final Typeface BOLD = Typeface.create("sans-serif", Typeface.BOLD);

    enum Glyph { MORE, SPARK, GEAR, PLUS, ARROW, BACK, CALENDAR, CLOCK, BELL, LEAF, CHECK, LOCK, FLAG }

    final Context context;
    private final Typeface editorial;

    Design(Context context, Appearance appearance) {
        this.appearance = appearance;
        this.context = context;
        PAGE = appearance.color(Appearance.Role.PAGE);
        PAPER = appearance.color(Appearance.Role.CARD);
        ACCENT = appearance.color(Appearance.Role.ACCENT);
        BANNER = appearance.color(Appearance.Role.BANNER);
        darkPage = TrackerColor.foreground(PAGE) == Color.WHITE;
        int ink = appearance.tone(0xFF182132, 0xFFF3F5FA, R.color.ink_light, R.color.ink_dark);
        int muted = appearance.tone(0xFF536074, 0xFFB7C0D0, R.color.muted_light, R.color.muted_dark);
        int danger = appearance.dark ? 0xFFFFB4AB : 0xFFA3313B;
        PAGE_INK = readable(ink, PAGE);
        PAGE_MUTED = readable(muted, PAGE);
        PAGE_DANGER = readable(danger, PAGE);
        INK = readable(ink, PAPER);
        MUTED = readable(muted, PAPER);
        DANGER = readable(danger, PAPER);
        LINE = appearance.custom ? mix(PAPER, INK, 0.19f)
                : appearance.tone(0xFFDDE3EC, 0xFF363B45, R.color.line_light, R.color.line_dark);
        ON_ACCENT = readable(appearance.dark ? 0xFF0A214B : Color.WHITE, ACCENT);
        SOFT = mix(PAPER, ACCENT, 0.18f);
        BANNER_INK = readable(ink, BANNER);
        BANNER_MUTED = readable(muted, BANNER);
        Typeface titleFont;
        try {
            titleFont = context.getResources().getFont(R.font.instrument_serif);
        } catch (Resources.NotFoundException error) {
            titleFont = Typeface.SERIF;
        }
        editorial = appearance.material ? MEDIUM : titleFont;
    }

    static int mix(int from, int to, float amount) {
        float rest = 1f - amount;
        return Color.rgb(Math.round(Color.red(from) * rest + Color.red(to) * amount),
                Math.round(Color.green(from) * rest + Color.green(to) * amount),
                Math.round(Color.blue(from) * rest + Color.blue(to) * amount));
    }

    static double contrast(int a, int b) {
        double l1 = Color.luminance(a) + 0.05;
        double l2 = Color.luminance(b) + 0.05;
        return Math.max(l1, l2) / Math.min(l1, l2);
    }

    // Keep the chosen fill exact. Move foregrounds toward black or white as needed.
    static int readable(int preferred, int surface) {
        if (contrast(preferred, surface) >= 4.5) return preferred;
        int end = TrackerColor.foreground(surface);
        for (int step = 1; step < 10; step++) {
            int candidate = mix(preferred, end, step / 10f);
            if (contrast(candidate, surface) >= 4.5) return candidate;
        }
        return end;
    }

    ColorStateList controlColors() {
        return new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{readable(ACCENT, PAPER), MUTED});
    }

    int selectionBorder() {
        return contrast(ACCENT, PAPER) < 1.65 ? ON_ACCENT : 0;
    }

    int dp(float value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    LinearLayout column() {
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    LinearLayout row() {
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.HORIZONTAL);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        return layout;
    }

    void pad(View view, int left, int top, int right, int bottom) {
        view.setPaddingRelative(dp(left), dp(top), dp(right), dp(bottom));
    }

    void gap(LinearLayout layout, int size) {
        View space = new View(context);
        layout.addView(space, layout.getOrientation() == LinearLayout.VERTICAL
                ? new LinearLayout.LayoutParams(1, dp(size)) : new LinearLayout.LayoutParams(dp(size), 1));
    }

    TextView text(String value, float size, int color, Typeface typeface) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        view.setTextColor(color);
        view.setTypeface(typeface);
        view.setIncludeFontPadding(false);
        return view;
    }

    TextView title(String value, float size, int color) {
        TextView view = text(value, appearance.material ? size * 0.84f : size, color, editorial);
        if (android.os.Build.VERSION.SDK_INT >= 28) view.setAccessibilityHeading(true);
        return view;
    }

    TextView label(String value, int color) {
        TextView view = text(value, 12, color, BOLD);
        view.setLetterSpacing(0.09f);
        return view;
    }

    TextView copy(String value, int color) {
        TextView view = text(value, 15, color, REGULAR);
        view.setLineSpacing(dp(3), 1);
        return view;
    }

    GradientDrawable shape(int fill, int radius, int border) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(dp(radius));
        if (border != 0) drawable.setStroke(dp(1), border);
        return drawable;
    }

    RippleDrawable ripple(int fill, int radius, int border) {
        int overlay = TrackerColor.foreground(fill) == Color.WHITE ? 0x26FFFFFF : 0x19000000;
        return new RippleDrawable(ColorStateList.valueOf(overlay), shape(fill, radius, border),
                shape(0xFFFFFFFF, radius, 0));
    }

    LinearLayout card(int padding) {
        LinearLayout panel = column();
        panel.setBackground(shape(PAPER, 22, LINE));
        pad(panel, padding, padding, padding, padding);
        return panel;
    }

    Button button(String value, boolean primary, View.OnClickListener listener) {
        return button(value, primary ? ACCENT : PAPER, primary ? ON_ACCENT : INK, primary ? selectionBorder() : LINE, listener);
    }

    Button button(String value, int fill, int color, int border, View.OnClickListener listener) {
        Button button = new Button(context);
        button.setText(value);
        button.setAllCaps(false);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        button.setTextColor(color);
        button.setTypeface(BOLD);
        button.setMinHeight(dp(50));
        button.setMinimumHeight(dp(50));
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setStateListAnimator(null);
        button.setBackground(ripple(fill, appearance.material ? 28 : 15, border));
        pad(button, 14, 9, 14, 9);
        button.setOnClickListener(listener);
        return button;
    }

    View icon(Glyph glyph, int tint, int size) {
        return new Icon(context, glyph, tint, dp(size));
    }

    View iconButton(Glyph glyph, String label, View.OnClickListener listener) {
        View view = icon(glyph, INK, 21);
        view.setBackground(ripple(PAPER, 15, LINE));
        view.setContentDescription(label);
        view.setFocusable(true);
        view.setOnClickListener(listener);
        return view;
    }

    void divider(LinearLayout layout) {
        View line = new View(context);
        line.setBackgroundColor(LINE);
        layout.addView(line, new LinearLayout.LayoutParams(-1, dp(1)));
    }

    FrameLayout hero() {
        int ornament = readable(ACCENT, BANNER);
        FrameLayout panel = new HeroPanel(context, ornament);
        panel.setBackground(shape(BANNER, 27, contrast(BANNER, PAGE) < 1.08 ? mix(BANNER, BANNER_INK, 0.14f) : 0));
        panel.setClipToOutline(true);
        return panel;
    }

    private static final class Icon extends View {
        private final Glyph glyph;
        private final int tint;
        private final int size;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        Icon(Context context, Glyph glyph, int tint, int size) {
            super(context);
            this.glyph = glyph;
            this.tint = tint;
            this.size = size;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override
        public void setContentDescription(CharSequence description) {
            super.setContentDescription(description);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        }

        @Override
        public CharSequence getAccessibilityClassName() {
            return isClickable() ? Button.class.getName() : View.class.getName();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            canvas.save();
            canvas.translate((getWidth() - size) / 2f, (getHeight() - size) / 2f);
            canvas.scale(size / 24f, size / 24f);
            paint.setColor(tint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.65f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            switch (glyph) {
                case MORE -> {
                    paint.setStyle(Paint.Style.FILL);
                    for (int y = 5; y <= 19; y += 7) canvas.drawCircle(12, y, 2, paint);
                }
                case SPARK -> {
                    paint.setStyle(Paint.Style.FILL);
                    star(canvas, 10.4f, 13, 8.5f);
                    star(canvas, 18.8f, 5.3f, 4);
                }
                case GEAR -> {
                    path.reset();
                    for (int i = 0; i < 32; i++) {
                        double angle = Math.PI * i / 16.0;
                        float radius = (i % 4 == 0 || i % 4 == 3) ? 8.5f : 10.2f;
                        float x = 12 + (float) Math.cos(angle) * radius;
                        float y = 12 + (float) Math.sin(angle) * radius;
                        if (i == 0) path.moveTo(x, y);
                        else path.lineTo(x, y);
                    }
                    path.close();
                    canvas.drawPath(path, paint);
                    canvas.drawCircle(12, 12, 3.1f, paint);
                }
                case PLUS -> {
                    canvas.drawLine(5, 12, 19, 12, paint);
                    canvas.drawLine(12, 5, 12, 19, paint);
                }
                case ARROW -> stroke(canvas, 9, 6, 15, 12, 9, 18);
                case BACK -> {
                    if (getLayoutDirection() == LAYOUT_DIRECTION_RTL) {
                        canvas.translate(24f, 0f);
                        canvas.scale(-1f, 1f);
                    }
                    stroke(canvas, 11, 5, 4, 12, 11, 19);
                    canvas.drawLine(4, 12, 20, 12, paint);
                }
                case CALENDAR -> {
                    canvas.drawRoundRect(3, 5, 21, 21, 3, 3, paint);
                    canvas.drawLine(3, 10, 21, 10, paint);
                    canvas.drawLine(7, 3, 7, 7, paint);
                    canvas.drawLine(17, 3, 17, 7, paint);
                    canvas.drawCircle(12, 15, 1, paint);
                }
                case CLOCK -> {
                    canvas.drawCircle(12, 12, 9, paint);
                    stroke(canvas, 12, 7, 12, 12, 15.5f, 14);
                }
                case BELL -> {
                    path.reset();
                    path.moveTo(4, 17);
                    path.quadTo(6.5f, 15, 6.5f, 12);
                    path.lineTo(6.5f, 9);
                    path.cubicTo(6.5f, 2, 17.5f, 2, 17.5f, 9);
                    path.lineTo(17.5f, 12);
                    path.quadTo(17.5f, 15, 20, 17);
                    path.close();
                    canvas.drawPath(path, paint);
                    canvas.drawArc(9.5f, 17, 14.5f, 21.5f, 0, 180, false, paint);
                }
                case LEAF -> {
                    path.reset();
                    path.moveTo(6, 18);
                    path.cubicTo(0, 8, 10, 3, 20, 4);
                    path.cubicTo(21, 14, 16, 23, 6, 18);
                    canvas.drawPath(path, paint);
                    canvas.drawLine(4, 21, 15, 10, paint);
                }
                case CHECK -> stroke(canvas, 5, 12, 10, 17, 19, 7);
                case LOCK -> {
                    canvas.drawRoundRect(5, 10, 19, 21, 2, 2, paint);
                    canvas.drawArc(8, 3, 16, 14, 180, 180, false, paint);
                    canvas.drawLine(8, 8, 8, 10, paint);
                    canvas.drawLine(16, 8, 16, 10, paint);
                    canvas.drawLine(12, 14, 12, 17, paint);
                }
                case FLAG -> {
                    canvas.drawLine(5, 3, 5, 21, paint);
                    stroke(canvas, 5, 4, 20, 4, 17, 9, 20, 14, 5, 14);
                }
            }
            canvas.restore();
        }

        private void stroke(Canvas canvas, float... positions) {
            path.reset();
            path.moveTo(positions[0], positions[1]);
            for (int i = 2; i < positions.length; i += 2) path.lineTo(positions[i], positions[i + 1]);
            canvas.drawPath(path, paint);
        }

        private void star(Canvas canvas, float x, float y, float radius) {
            path.reset();
            path.moveTo(x, y - radius);
            path.quadTo(x + radius * 0.16f, y - radius * 0.16f, x + radius, y);
            path.quadTo(x + radius * 0.16f, y + radius * 0.16f, x, y + radius);
            path.quadTo(x - radius * 0.16f, y + radius * 0.16f, x - radius, y);
            path.quadTo(x - radius * 0.16f, y - radius * 0.16f, x, y - radius);
            path.close();
            canvas.drawPath(path, paint);
        }
    }

    private static final class HeroPanel extends FrameLayout {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF oval = new RectF();

        private final int ornament;
        private final Path clip = new Path();

        HeroPanel(Context context, int ornament) {
            super(context);
            this.ornament = ornament;
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldW, int oldH) {
            super.onSizeChanged(w, h, oldW, oldH);
            float radius = 27 * getResources().getDisplayMetrics().density;
            clip.reset();
            clip.addRoundRect(0, 0, w, h, radius, radius, Path.Direction.CW);
        }

        @Override
        protected void dispatchDraw(Canvas canvas) {
            // The artwork follows the size of the content without participating in measurement.
            float scale = Math.min(getWidth() / 370f, getHeight() / 196f);
            canvas.save();
            if (!canvas.isHardwareAccelerated()) canvas.clipPath(clip);
            canvas.translate(getWidth() - 370 * scale, 0);
            canvas.scale(scale, scale);
            paint.setColor(ornament);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(0.85f);
            for (int i = 0; i < 11; i++) {
                float radius = 19 + i * 9;
                paint.setAlpha(i % 3 == 0 ? 68 : 42);
                oval.set(337 - radius, 74 - radius, 337 + radius, 74 + radius);
                canvas.drawOval(oval, paint);
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setAlpha(255);
            canvas.drawCircle(337, 74, 4, paint);
            paint.setAlpha(195);
            canvas.drawCircle(295, 40, 2, paint);
            canvas.drawCircle(358, 117, 2, paint);
            canvas.restore();
            super.dispatchDraw(canvas);
        }
    }
}
