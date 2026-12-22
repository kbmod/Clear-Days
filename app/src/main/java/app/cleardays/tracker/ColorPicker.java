package app.cleardays.tracker;

import android.app.AlertDialog;
import android.graphics.Color;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.function.IntConsumer;

final class ColorPicker {
    private final MainActivity app;
    private final String title;
    private final Design ui;
    private final IntConsumer accept;
    private final EditText hex;
    private final TextView preview;
    private final SeekBar[] sliders = new SeekBar[3];
    private final TextView[] values = new TextView[3];
    private boolean updating;
    private int color;

    ColorPicker(MainActivity app, int initial, IntConsumer accept) {
        this(app, initial, null, accept);
    }

    ColorPicker(MainActivity app, int initial, String role, IntConsumer accept) {
        title = role == null ? "Choose color" : role + " color";
        this.app = app;
        this.ui = app.ui;
        this.accept = accept;
        color = initial;
        hex = new EditText(app);
        preview = ui.text(role == null ? "Clean time" : role, 20, ui.INK, Design.BOLD);
    }

    void show() {
        LinearLayout panel = ui.column();
        ui.pad(panel, 22, 12, 22, 6);
        // Dialog controls follow the native dialog theme, even on custom card colors.
        int textColor = hex.getCurrentTextColor();
        preview.setGravity(Gravity.CENTER);
        panel.addView(preview, new LinearLayout.LayoutParams(-1, ui.dp(68)));
        ui.gap(panel, 12);
        String[] names = {"Red", "Green", "Blue"};
        for (int i = 0; i < 3; i++) {
            LinearLayout row = ui.row();
            row.addView(ui.copy(names[i], textColor), new LinearLayout.LayoutParams(ui.dp(55), -2));
            SeekBar slider = sliders[i] = new SeekBar(app);
            slider.setContentDescription(names[i]);
            slider.setMax(255);
            row.addView(slider, new LinearLayout.LayoutParams(0, ui.dp(48), 1));
            values[i] = ui.text("", 15, textColor, Design.BOLD);
            values[i].setGravity(Gravity.END);
            row.addView(values[i], new LinearLayout.LayoutParams(ui.dp(40), -2));
            panel.addView(row);
            slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                    if (updating) return;
                    update(Color.rgb(sliders[0].getProgress(), sliders[1].getProgress(),
                            sliders[2].getProgress()), true);
                }
                @Override public void onStartTrackingTouch(SeekBar bar) {}
                @Override public void onStopTrackingTouch(SeekBar bar) {}
            });
        }
        TextView label = ui.copy("Hex color", textColor);
        panel.addView(label);
        hex.setId(View.generateViewId());
        label.setLabelFor(hex.getId());
        hex.setSingleLine();
        hex.setSelectAllOnFocus(true);
        hex.setHint("#RRGGBB");
        hex.setMinHeight(ui.dp(48));
        panel.addView(hex);
        hex.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                if (!updating && valid()) update(Color.parseColor("#" + digits()), false);
            }
        });
        update(color, true);
        ScrollView scroll = new ScrollView(app);
        scroll.addView(panel);
        AlertDialog dialog = new AlertDialog.Builder(app).setTitle(title).setView(scroll)
                .setNegativeButton("Cancel", null).setPositiveButton("Use color", null).show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (!valid()) {
                hex.setError("Use six hex digits, such as #305FC7.");
                return;
            }
            dialog.dismiss();
            accept.accept(color);
        });
    }

    private String digits() {
        return hex.getText().toString().trim().replaceFirst("^#", "");
    }

    private boolean valid() {
        return digits().matches("[A-Fa-f0-9]{6}");
    }

    private void update(int chosen, boolean refreshHex) {
        updating = true;
        color = chosen;
        if (refreshHex) hex.setText(TrackerColor.hex(color));
        hex.setError(null);
        preview.setBackground(ui.shape(color, 16, ui.LINE));
        preview.setTextColor(TrackerColor.foreground(color));
        for (int i = 0; i < 3; i++) {
            int channel = (color >> (16 - 8 * i)) & 255;
            sliders[i].setProgress(channel);
            values[i].setText(java.text.NumberFormat.getIntegerInstance().format(channel));
        }
        updating = false;
    }
}
