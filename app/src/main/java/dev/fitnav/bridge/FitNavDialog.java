package dev.fitnav.bridge;

import android.app.Activity;
import android.app.Dialog;
import android.content.DialogInterface;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** App-owned popups share the main screen's typography, surfaces and actions. */
final class FitNavDialog {

    static final class Builder {
        private final Activity activity;
        private final FitNavColors colors;
        private final Typeface medium, semibold, bold;
        private CharSequence title, message, positive, negative;
        private DialogInterface.OnClickListener positiveClick, negativeClick, itemClick;
        private DialogInterface.OnCancelListener cancel;
        private String[] items;

        Builder(Activity activity) {
            this.activity = activity;
            colors = FitNavColors.from(activity);
            Typeface font = activity.getResources().getFont(R.font.manrope);
            medium = Build.VERSION.SDK_INT >= 28 ? Typeface.create(font, 500, false) : font;
            semibold = Build.VERSION.SDK_INT >= 28 ? Typeface.create(font, 650, false)
                    : Typeface.create(font, Typeface.BOLD);
            bold = Build.VERSION.SDK_INT >= 28 ? Typeface.create(font, 750, false) : semibold;
        }

        Builder setTitle(CharSequence value) { title = value; return this; }
        Builder setTitle(int value) { return setTitle(activity.getText(value)); }
        Builder setMessage(CharSequence value) { message = value; return this; }
        Builder setMessage(int value) { return setMessage(activity.getText(value)); }
        Builder setPositiveButton(CharSequence value, DialogInterface.OnClickListener click) {
            positive = value; positiveClick = click; return this;
        }
        Builder setPositiveButton(int value, DialogInterface.OnClickListener click) {
            return setPositiveButton(activity.getText(value), click);
        }
        Builder setNegativeButton(CharSequence value, DialogInterface.OnClickListener click) {
            negative = value; negativeClick = click; return this;
        }
        Builder setNegativeButton(int value, DialogInterface.OnClickListener click) {
            return setNegativeButton(activity.getText(value), click);
        }
        Builder setItems(String[] values, DialogInterface.OnClickListener click) {
            items = values; itemClick = click; return this;
        }
        Builder setOnCancelListener(DialogInterface.OnCancelListener listener) {
            cancel = listener; return this;
        }

        Dialog create() {
            Dialog dialog = new Dialog(activity);
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
            LinearLayout panel = new LinearLayout(activity);
            panel.setOrientation(LinearLayout.VERTICAL);
            panel.setPadding(dp(24), dp(24), dp(24), dp(24));
            panel.setBackground(surface(colors.surface, 26, colors.outline));

            ScrollView scroll = new ScrollView(activity) {
                @Override protected void onMeasure(int width, int height) {
                    int heightPixels = activity.getResources().getDisplayMetrics().heightPixels;
                    int limit = Math.max(dp(80), Math.min(heightPixels * 3 / 5,
                            heightPixels - dp(240)));
                    super.onMeasure(width, MeasureSpec.makeMeasureSpec(limit, MeasureSpec.AT_MOST));
                }
            };
            scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
            LinearLayout content = new LinearLayout(activity);
            content.setOrientation(LinearLayout.VERTICAL);
            scroll.addView(content);
            panel.addView(scroll, layout(0));

            ImageView icon = new ImageView(activity);
            icon.setImageResource(R.drawable.ic_navigation);
            icon.setImageTintList(ColorStateList.valueOf(colors.primary));
            icon.setPadding(dp(11), dp(11), dp(11), dp(11));
            icon.setBackground(surface(colors.secondaryContainer, 14, 0));
            icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            content.addView(icon, new LinearLayout.LayoutParams(dp(44), dp(44)));
            if (title != null) {
                TextView heading = text(title, 23, colors.onSurface, bold, 750);
                if (Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
                content.addView(heading, layout(16));
                dialog.setTitle(title);
            }
            if (message != null) content.addView(text(message, 16, colors.onSurfaceVariant, medium, 550), layout(12));
            if (items != null) {
                for (int i = 0; i < items.length; i++) {
                    final int index = i;
                    content.addView(button(items[i], false, dialog, index, itemClick), layout(12));
                }
            }
            if (positive != null) panel.addView(button(positive, true, dialog,
                    DialogInterface.BUTTON_POSITIVE, positiveClick), layout(24));
            if (negative != null) panel.addView(button(negative, false, dialog,
                    DialogInterface.BUTTON_NEGATIVE, negativeClick), layout(positive == null ? 24 : 10));
            dialog.setContentView(panel);
            if (cancel != null) dialog.setOnCancelListener(cancel);
            dialog.setOnShowListener(ignored -> {
                Window window = dialog.getWindow();
                if (window == null) return;
                window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
                window.setDimAmount(0.65f);
                int available = activity.getResources().getDisplayMetrics().widthPixels - dp(40);
                window.setLayout(Math.min(dp(420), available), WindowManager.LayoutParams.WRAP_CONTENT);
            });
            return dialog;
        }

        Dialog show() { Dialog dialog = create(); dialog.show(); return dialog; }

        private Button button(CharSequence label, boolean primary, Dialog dialog,
                              int which, DialogInterface.OnClickListener listener) {
            Button button = new Button(activity);
            button.setText(label);
            button.setAllCaps(false);
            button.setTypeface(semibold);
            button.setFontVariationSettings("'wght' 650");
            button.setTextSize(15);
            button.setTextColor(primary ? colors.onPrimary : colors.primary);
            button.setMinHeight(dp(50));
            button.setPadding(dp(14), dp(12), dp(14), dp(12));
            button.setStateListAnimator(null);
            button.setBackground(new RippleDrawable(ColorStateList.valueOf(colors.ripple),
                    surface(primary ? colors.primary : colors.secondaryContainer, 14, 0), null));
            button.setOnClickListener(view -> {
                dialog.dismiss();
                if (listener != null) listener.onClick(dialog, which);
            });
            return button;
        }

        private TextView text(CharSequence value, int size, int color, Typeface font, int weight) {
            TextView view = new TextView(activity);
            view.setText(value);
            view.setTypeface(font);
            view.setFontVariationSettings("'wght' " + weight);
            view.setTextSize(size);
            view.setTextColor(color);
            view.setLineSpacing(0, 1.2f);
            return view;
        }

        private GradientDrawable surface(int color, int radius, int border) {
            GradientDrawable drawable = new GradientDrawable();
            drawable.setColor(color);
            drawable.setCornerRadius(dp(radius));
            if (border != 0) drawable.setStroke(dp(1), border);
            return drawable;
        }

        private LinearLayout.LayoutParams layout(int top) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            params.topMargin = dp(top);
            return params;
        }

        private int dp(int value) {
            return Math.round(value * activity.getResources().getDisplayMetrics().density);
        }
    }
}
