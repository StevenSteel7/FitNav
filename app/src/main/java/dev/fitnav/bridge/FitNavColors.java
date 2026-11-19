package dev.fitnav.bridge;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;

/** Shared dark color roles; v31 resources supply the system's Material You palette. */
final class FitNavColors {
    final int background, surface, onSurface, onSurfaceVariant, primary, onPrimary;
    final int outline, secondaryContainer, ready, readyContainer, readyOutline;
    final int ripple, primaryRipple;

    private FitNavColors(Context context) {
        background = context.getColor(R.color.fitnav_background);
        onSurface = context.getColor(R.color.fitnav_on_surface);
        onSurfaceVariant = context.getColor(R.color.fitnav_on_surface_variant);
        primary = context.getColor(R.color.fitnav_primary);
        onPrimary = context.getColor(R.color.fitnav_on_primary);
        outline = context.getColor(R.color.fitnav_outline);
        secondaryContainer = context.getColor(R.color.fitnav_secondary_container);
        int baseSurface = context.getColor(R.color.fitnav_surface);
        surface = Build.VERSION.SDK_INT >= 31
                ? blend(baseSurface, secondaryContainer, 0.35f) : baseSurface;
        ready = context.getColor(R.color.fitnav_ready);
        readyContainer = context.getColor(R.color.fitnav_ready_container);
        readyOutline = context.getColor(R.color.fitnav_ready_outline);
        ripple = (primary & 0x00ffffff) | 0x33000000;
        primaryRipple = (onPrimary & 0x00ffffff) | 0x33000000;
    }

    static FitNavColors from(Context context) { return new FitNavColors(context); }

    boolean matches(FitNavColors other) {
        return background == other.background && surface == other.surface
                && primary == other.primary && secondaryContainer == other.secondaryContainer
                && onPrimary == other.onPrimary && onSurface == other.onSurface
                && onSurfaceVariant == other.onSurfaceVariant && outline == other.outline
                && ready == other.ready && readyContainer == other.readyContainer
                && readyOutline == other.readyOutline;
    }

    void applyWindow(Activity activity) {
        activity.getWindow().setBackgroundDrawable(new ColorDrawable(background));
        activity.getWindow().setStatusBarColor(background);
        activity.getWindow().setNavigationBarColor(background);
    }

    private static int blend(int base, int tint, float fraction) {
        return Color.rgb(Math.round(Color.red(base) * (1 - fraction) + Color.red(tint) * fraction),
                Math.round(Color.green(base) * (1 - fraction) + Color.green(tint) * fraction),
                Math.round(Color.blue(base) * (1 - fraction) + Color.blue(tint) * fraction));
    }
}
