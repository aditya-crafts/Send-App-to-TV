package com.aditya.sendapptotv;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.util.TypedValue;

final class ThemePrefs {
    static final String SYSTEM = "system", LIGHT = "light", DARK = "dark";
    static final String GLASS = "glass", DYNAMIC = "dynamic", MONO = "mono";
    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("appearance", Context.MODE_PRIVATE); }
    static String mode(Context c) { return prefs(c).getString("mode", SYSTEM); }
    static String palette(Context c) { return prefs(c).getString("palette", GLASS); }
    static boolean black(Context c) { return prefs(c).getBoolean("black", false); }
    static int scale(Context c) { return Math.max(75, Math.min(125, prefs(c).getInt("scale", 100))); }
    static String key(Context c) { return mode(c) + "/" + palette(c) + "/" + black(c) + "/" + scale(c); }
    static Context wrap(Context base) {
        String mode = mode(base);
        int scale = scale(base);
        if (SYSTEM.equals(mode) && scale == 100) return base;
        Configuration current = base.getResources().getConfiguration();
        // Override only the chosen fields, allowing locale and orientation to follow Android.
        Configuration config = new Configuration();
        config.fontScale = 0f;
        if (LIGHT.equals(mode) || DARK.equals(mode))
            config.uiMode = (current.uiMode & ~Configuration.UI_MODE_NIGHT_MASK) |
                    (DARK.equals(mode) ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO);
        if (scale != 100) {
            config.densityDpi = Math.max(1, Math.round(current.densityDpi * scale / 100f));
            if (current.screenWidthDp > 0) config.screenWidthDp = Math.round(current.screenWidthDp * 100f / scale);
            if (current.screenHeightDp > 0) config.screenHeightDp = Math.round(current.screenHeightDp * 100f / scale);
            if (current.smallestScreenWidthDp > 0) config.smallestScreenWidthDp = Math.round(current.smallestScreenWidthDp * 100f / scale);
        }
        return base.createConfigurationContext(config);
    }
    static boolean dark(Context c) {
        return (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }
    static int color(Context c, int resource) {
        int attr = attr(resource);
        TypedValue value = new TypedValue();
        if (attr != 0 && c.getTheme().resolveAttribute(attr, value, true)) {
            if (value.type >= TypedValue.TYPE_FIRST_COLOR_INT && value.type <= TypedValue.TYPE_LAST_COLOR_INT)
                return value.data;
            if (value.resourceId != 0) return c.getColor(value.resourceId);
        }
        return c.getColor(resource);
    }
    private static int attr(int resource) {
        if (resource == R.color.canvas) return R.attr.relay_canvas;
        if (resource == R.color.surface) return R.attr.relay_surface;
        if (resource == R.color.surface_variant) return R.attr.relay_surface_variant;
        if (resource == R.color.nav_surface) return R.attr.relay_nav_surface;
        if (resource == R.color.primary) return R.attr.relay_primary;
        if (resource == R.color.on_primary) return R.attr.relay_on_primary;
        if (resource == R.color.accent) return R.attr.relay_accent;
        if (resource == R.color.ink) return R.attr.relay_ink;
        if (resource == R.color.muted) return R.attr.relay_muted;
        if (resource == R.color.hint) return R.attr.relay_hint;
        if (resource == R.color.stroke) return R.attr.relay_stroke;
        if (resource == R.color.divider) return R.attr.relay_divider;
        if (resource == R.color.soft) return R.attr.relay_soft;
        if (resource == R.color.mint) return R.attr.relay_mint;
        if (resource == R.color.teal) return R.attr.relay_teal;
        if (resource == R.color.danger) return R.attr.relay_danger;
        if (resource == R.color.ripple) return R.attr.relay_ripple;
        if (resource == R.color.disabled_fill) return R.attr.relay_disabled_fill;
        if (resource == R.color.backdrop_start) return R.attr.relay_backdrop_start;
        if (resource == R.color.backdrop_center) return R.attr.relay_backdrop_center;
        if (resource == R.color.backdrop_end) return R.attr.relay_backdrop_end;
        if (resource == R.color.glass_surface) return R.attr.relay_glass_surface;
        if (resource == R.color.glass_border) return R.attr.relay_glass_border;
        if (resource == R.color.glass_control) return R.attr.relay_glass_control;
        if (resource == R.color.glass_nav) return R.attr.relay_glass_nav;
        if (resource == R.color.glass_nav_edge) return R.attr.relay_glass_nav_edge;
        if (resource == R.color.terminal_command_ink) return R.attr.relay_terminal_command_ink;
        if (resource == R.color.terminal_command_surface) return R.attr.relay_terminal_command_surface;
        if (resource == R.color.terminal_output_label) return R.attr.relay_terminal_output_label;
        return 0;
    }
    private ThemePrefs() {}
}
