package com.aditya.sendapptotv;

import android.app.Activity;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.view.View;

/** All screens use the same locally stored appearance; no network or service restart. */
public abstract class ThemedActivity extends Activity {
    private String applied;
    protected final int themeColor(int resource) { return ThemePrefs.color(this, resource); }
    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(ThemePrefs.wrap(base));
    }
    @Override protected void onCreate(Bundle saved) {
        applied = ThemePrefs.key(this);
        String palette = ThemePrefs.palette(this);
        if (ThemePrefs.MONO.equals(palette)) getTheme().applyStyle(R.style.RelayMonochrome, true);
        else if (ThemePrefs.DYNAMIC.equals(palette) && Build.VERSION.SDK_INT >= 31)
            getTheme().applyStyle(R.style.RelayDynamic, true);
        if (ThemePrefs.dark(this) && ThemePrefs.black(this)) getTheme().applyStyle(R.style.RelayPureBlack, true);
        super.onCreate(saved);
        if (Build.VERSION.SDK_INT < 35) {
            getWindow().setStatusBarColor(ThemePrefs.color(this, R.color.canvas));
            getWindow().setNavigationBarColor(ThemePrefs.color(this, R.color.nav_surface));
        }
        int flags = getWindow().getDecorView().getSystemUiVisibility();
        if (ThemePrefs.dark(this)) flags &= ~(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        else flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        getWindow().getDecorView().setSystemUiVisibility(flags);
    }
    @Override protected void onResume() {
        super.onResume();
        if (!ThemePrefs.key(this).equals(applied)) recreate();
    }
}
