package com.aditya.sendapptotv;

import android.content.res.ColorStateList;
import android.os.Build;
import android.os.Bundle;
import android.view.WindowInsets;
import android.widget.*;

public final class AppearanceActivity extends ThemedActivity {
    private LinearLayout content;
    private int dp(float n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundResource(R.drawable.glass_canvas);
        if (Build.VERSION.SDK_INT >= 35) root.setOnApplyWindowInsetsListener((v, i) -> {
            android.graphics.Insets p = i.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(p.left,p.top,p.right,p.bottom);
            return WindowInsets.CONSUMED;
        });
        LinearLayout header = new LinearLayout(this);
        header.setGravity(android.view.Gravity.CENTER_VERTICAL);
        header.setPadding(dp(8),dp(8),dp(16),dp(8));
        ImageButton back = new ImageButton(this);
        back.setImageResource(R.drawable.ic_back);
        back.setImageTintList(ColorStateList.valueOf(color(R.color.ink)));
        back.setBackgroundResource(R.drawable.text_action);
        back.setContentDescription("Back");
        back.setOnClickListener(v -> finish());
        header.addView(back,new LinearLayout.LayoutParams(dp(48),dp(48)));
        TextView title = label("Appearance",22,true);
        header.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        root.addView(header,new LinearLayout.LayoutParams(-1,-2));
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16),dp(8),dp(16),dp(24));
        scroll.addView(content,new ScrollView.LayoutParams(-1,-2));
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        setContentView(root);

        LinearLayout theme = card();
        theme.addView(label("Theme mode",20,true));
        theme.addView(label("Choose how the app follows your phone.",12,false));
        choice(theme,"mode",new String[]{"System","Light","Dark"},
                new String[]{ThemePrefs.SYSTEM,ThemePrefs.LIGHT,ThemePrefs.DARK},ThemePrefs.mode(this),-1);

        LinearLayout colors = card();
        colors.addView(label("Color style",20,true));
        colors.addView(label("Customize the accent and surfaces.",13,false));
        choice(colors,"palette",new String[]{"Ambient Glass","Material You","Monochrome"},
                new String[]{ThemePrefs.GLASS,ThemePrefs.DYNAMIC,ThemePrefs.MONO},ThemePrefs.palette(this),
                Build.VERSION.SDK_INT < 31 ? 1 : -1);
        if (Build.VERSION.SDK_INT < 31) colors.addView(label("Material You requires Android 12 or later.",12,false));
        Switch black = new Switch(this);
        black.setText("Pure black");
        black.setTextColor(color(R.color.ink));
        black.setTextSize(16);
        black.setMinHeight(dp(48));
        black.setChecked(ThemePrefs.black(this));
        black.setOnCheckedChangeListener((v,checked) -> {
            ThemePrefs.prefs(this).edit().putBoolean("black",checked).apply();
            recreate();
        });
        colors.addView(black,new LinearLayout.LayoutParams(-1,-2));
        colors.addView(label("True black background in dark mode.",13,false));

        LinearLayout sizing = card();
        sizing.addView(label("Interface scale",20,true));
        TextView value = label(ThemePrefs.scale(this)+"%",28,true);
        value.setGravity(android.view.Gravity.CENTER);
        value.setPadding(0,dp(15),0,dp(5));
        sizing.addView(value,new LinearLayout.LayoutParams(-1,-2));
        SeekBar slider = new SeekBar(this);
        slider.setMax(10); slider.setProgress((ThemePrefs.scale(this)-75)/5);
        slider.setContentDescription("Interface scale, 75 to 125 percent");
        slider.setProgressTintList(ColorStateList.valueOf(color(R.color.accent)));
        slider.setThumbTintList(ColorStateList.valueOf(color(R.color.accent)));
        sizing.addView(slider,new LinearLayout.LayoutParams(-1,dp(48)));
        Button apply = new Button(this);
        apply.setText("Apply scale"); apply.setAllCaps(false);
        apply.setBackgroundTintList(null); apply.setBackgroundResource(R.drawable.secondary);
        apply.setTextColor(color(R.color.accent)); apply.setEnabled(false);
        apply.setOnClickListener(v -> applyScale(75+5*slider.getProgress()));

        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar,int progress,boolean fromUser) {
                value.setText((75+5*progress)+"%");
                apply.setEnabled(75+5*progress != ThemePrefs.scale(AppearanceActivity.this));
            }
            public void onStartTrackingTouch(SeekBar bar) {}
            public void onStopTrackingTouch(SeekBar bar) { applyScale(75+5*bar.getProgress()); }
        });
        LinearLayout scaleLabels=new LinearLayout(this);
        scaleLabels.addView(label("75%",12,false),new LinearLayout.LayoutParams(0,-2,1));
        TextView end=label("125%",12,false); end.setGravity(android.view.Gravity.END);
        scaleLabels.addView(end,new LinearLayout.LayoutParams(0,-2,1));
        sizing.addView(scaleLabels);
        sizing.addView(apply,new LinearLayout.LayoutParams(-1,-2));
        Button reset = new Button(this);
        reset.setText("Reset appearance"); reset.setAllCaps(false);
        reset.setBackgroundTintList(null); reset.setBackgroundResource(R.drawable.secondary);
        reset.setTextColor(color(R.color.accent));
        reset.setOnClickListener(v -> { ThemePrefs.prefs(this).edit().clear().apply(); recreate(); });
        LinearLayout.LayoutParams resetParams = new LinearLayout.LayoutParams(-1,-2);
        resetParams.topMargin=dp(4); content.addView(reset,resetParams);
    }
    private void applyScale(int scale) {
        if (ThemePrefs.scale(this)==scale) return;
        ThemePrefs.prefs(this).edit().putInt("scale",scale).apply();
        recreate();
    }
    private int color(int id) { return ThemePrefs.color(this,id); }
    private TextView label(String text,int size,boolean strong) {
        TextView label = new TextView(this);
        label.setText(text); label.setTextSize(VisualTokens.textSize(size));
        label.setTextColor(color(strong ? R.color.ink : R.color.muted));
        if (strong) label.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));
        label.setPadding(0,dp(3),0,dp(4));
        return label;
    }
    private LinearLayout card() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.card);
        card.setPadding(dp(16),dp(16),dp(16),dp(16));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1,-2);
        params.bottomMargin=dp(16);
        content.addView(card,params); return card;
    }
    private void choice(LinearLayout parent,String key,String[] labels,String[] values,String selected,int disabled) {
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0,dp(8),0,dp(8));
        for (int i=0;i<labels.length;i++) {
            final String option=values[i];
            Button button=new Button(this);
            button.setText(labels[i]); button.setAllCaps(false);
            button.setTextSize(12); button.setMinWidth(0);
            button.setPadding(dp(3),dp(8),dp(3),dp(8));
            button.setStateListAnimator(null); button.setBackgroundTintList(null);
            button.setBackgroundResource(option.equals(selected)?R.drawable.primary:R.drawable.secondary);
            button.setTextColor(color(option.equals(selected)?R.color.on_primary:R.color.accent));
            button.setSelected(option.equals(selected)); button.setEnabled(i!=disabled);
            if (i==disabled) button.setAlpha(.45f);
            button.setOnClickListener(v -> {
                if (!option.equals(selected)) {
                    ThemePrefs.prefs(this).edit().putString(key,option).apply();
                    recreate();
                }
            });
            LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(0,-2,1);
            if(i>0) params.leftMargin=dp(8);
            row.addView(button,params);
        }
        parent.addView(row,new LinearLayout.LayoutParams(-1,-2));
    }
}
