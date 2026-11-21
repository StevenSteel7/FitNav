package dev.fitnav.bridge;

import android.app.Activity;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;

public final class MapSettingsActivity extends Activity {
    private FitNavColors colors;
    private RadioGroup intervals;
    private RadioButton everyThree;
    private RadioButton everyFive;
    private CheckBox fast;
    private Typeface regularFont;
    private Typeface semibold;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        colors = FitNavColors.from(this);
        colors.applyWindow(this);
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        Typeface typeface = getResources().getFont(R.font.manrope);
        regularFont = Build.VERSION.SDK_INT >= 28 ? Typeface.create(typeface, 450, false) : typeface;
        semibold = Build.VERSION.SDK_INT >= 28 ? Typeface.create(typeface, 650, false)
                : Typeface.create(typeface, Typeface.BOLD);
        SharedPreferences prefs = getSharedPreferences("bridge", MODE_PRIVATE);

        LinearLayout page = new LinearLayout(this);
        page.setBackgroundColor(colors.background);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets safe = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
            }
            return insets;
        });

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(20), dp(12), dp(20), dp(8));
        ImageButton back = new ImageButton(this);
        back.setImageResource(R.drawable.ic_back);
        back.setImageTintList(ColorStateList.valueOf(colors.primary));
        back.setContentDescription(getString(R.string.fitnav_settings_back));
        back.setPadding(dp(12), dp(12), dp(12), dp(12));
        back.setBackground(ripple(colors.secondaryContainer));
        back.setOnClickListener(v -> finish());
        header.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));
        TextView title = text(R.string.fitnav_settings_title, 26, colors.onSurface);
        title.setTypeface(semibold);
        if (Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        titleParams.setMarginStart(dp(14));
        header.addView(title, titleParams);
        page.addView(header);

        ScrollView scroll = new ScrollView(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(16), dp(20), dp(24));
        scroll.addView(content);
        page.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setBackground(surface(colors.surface, 22));
        content.addView(card, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        TextView label = text(R.string.fitnav_settings_interval, 17, colors.onSurface);
        label.setTypeface(semibold);
        if (Build.VERSION.SDK_INT >= 28) label.setAccessibilityHeading(true);
        card.addView(label);

        intervals = new RadioGroup(this);
        intervals.setOrientation(RadioGroup.VERTICAL);
        everyThree = interval(R.string.fitnav_settings_every_three);
        everyFive = interval(R.string.fitnav_settings_every_five);
        card.addView(intervals);

        View separator = new View(this);
        separator.setBackgroundColor(colors.outline);
        LinearLayout.LayoutParams separatorParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(1));
        separatorParams.setMargins(0, dp(6), 0, dp(6));
        card.addView(separator, separatorParams);

        fast = new CheckBox(this);
        fast.setText(R.string.fitnav_settings_fast);
        styleSubtext(fast);
        fast.setTextColor(colors.onSurface);
        fast.setMinHeight(dp(48));
        card.addView(fast);
        TextView explanation = text(R.string.fitnav_settings_fast_hint, 14, colors.onSurfaceVariant);
        explanation.setPaddingRelative(dp(10), 0, 0, 0);
        card.addView(explanation);

        int seconds = state == null
                ? prefs.getInt(MapUpdateRate.PREF_SECONDS, MapUpdateRate.DEFAULT_SECONDS)
                : state.getInt("interval");
        intervals.check(MapUpdateRate.normalSeconds(seconds) == 5 ? everyFive.getId() : everyThree.getId());
        fast.setChecked(state == null ? prefs.getBoolean(MapUpdateRate.PREF_FAST_NEAR_TURN, false)
                : state.getBoolean("fast"));

        Button save = new Button(this);
        save.setText(R.string.fitnav_settings_save);
        save.setAllCaps(false);
        save.setTypeface(semibold);
        save.setTextSize(15);
        save.setTextColor(colors.onPrimary);
        save.setMinHeight(dp(48));
        save.setBackground(ripple(colors.primary));
        save.setOnClickListener(v -> {
            prefs.edit()
                    .putInt(MapUpdateRate.PREF_SECONDS, selectedSeconds())
                    .putBoolean(MapUpdateRate.PREF_FAST_NEAR_TURN, fast.isChecked())
                    .apply();
            finish();
        });
        LinearLayout.LayoutParams saveParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        saveParams.setMargins(dp(20), dp(8), dp(20), dp(16));
        page.addView(save, saveParams);
        setContentView(page);
    }

    @Override protected void onResume() {
        super.onResume();
        if (colors != null && !colors.matches(FitNavColors.from(this))) recreate();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("interval", selectedSeconds());
        state.putBoolean("fast", fast.isChecked());
    }

    private int selectedSeconds() {
        return intervals.getCheckedRadioButtonId() == everyFive.getId() ? 5 : MapUpdateRate.DEFAULT_SECONDS;
    }

    private RadioButton interval(int title) {
        RadioButton choice = new RadioButton(this);
        choice.setId(View.generateViewId());
        choice.setText(title);
        styleSubtext(choice);
        choice.setTextColor(colors.onSurface);
        choice.setMinHeight(dp(48));
        intervals.addView(choice);
        return choice;
    }

    private TextView text(int value, int size, int color) {
        TextView view = new TextView(this);
        view.setText(value);
        styleSubtext(view);
        view.setTextSize(size);
        view.setTextColor(color);
        return view;
    }

    private void styleSubtext(TextView view) {
        view.setTypeface(regularFont);
        view.setTextSize(14);
        view.setLineSpacing(0, 1.15f);
    }

    private GradientDrawable surface(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        return drawable;
    }

    private RippleDrawable ripple(int color) {
        return new RippleDrawable(ColorStateList.valueOf(colors.ripple), surface(color, 14), null);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
