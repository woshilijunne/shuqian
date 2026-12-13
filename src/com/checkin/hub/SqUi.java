package com.checkin.hub;

import android.app.Activity;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Shared palette and native controls for the dashboard, site editor and browser. */
final class SqUi {
    private final Activity activity;
    final SharedPreferences prefs;
    final boolean dark;
    final int bg, card, soft, primary, onPrimary, tone, onTone, ink, muted, line, danger, amber;

    SqUi(Activity activity) {
        this.activity = activity;
        prefs = activity.getSharedPreferences("appearance", Activity.MODE_PRIVATE);
        int mode = prefs.getInt("theme", 0);
        int night = activity.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        dark = mode == 2 || (mode == 0 && night == Configuration.UI_MODE_NIGHT_YES);
        activity.setTheme(activity.getResources().getIdentifier(dark ? "SqDark" : "SqLight",
                "style", activity.getPackageName()));
        bg = dark ? 0xFF101C19 : 0xFFF6F9F5;
        card = dark ? 0xFF1C2A25 : Color.WHITE;
        soft = dark ? 0xFF253731 : 0xFFE9F1EC;
        primary = dark ? 0xFF91D6BF : 0xFF216656;
        onPrimary = dark ? 0xFF00382D : Color.WHITE;
        tone = dark ? 0xFF204E43 : 0xFFCCECDF;
        onTone = dark ? 0xFFC5F4E3 : 0xFF164F41;
        ink = dark ? 0xFFE2EFE8 : 0xFF192B25;
        muted = dark ? 0xFFB5C8BE : 0xFF536860;
        line = dark ? 0xFF354840 : 0xFFDCE7E0;
        danger = dark ? 0xFFFFB4A5 : 0xFFAF341D;
        amber = dark ? 0xFFFFCD85 : 0xFF835000;
    }

    void applyBars(Window window) {
        window.setStatusBarColor(bg);
        window.setNavigationBarColor(card);
        window.getDecorView().setSystemUiVisibility(dark ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
    }

    int dp(int value) { return Math.round(value * activity.getResources().getDisplayMetrics().density); }

    LinearLayout column() {
        LinearLayout group = new LinearLayout(activity);
        group.setOrientation(LinearLayout.VERTICAL);
        return group;
    }

    LinearLayout row() {
        LinearLayout group = new LinearLayout(activity);
        group.setGravity(Gravity.CENTER_VERTICAL);
        return group;
    }

    GradientDrawable shape(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        return drawable;
    }

    RippleDrawable ripple(int color, int radius) {
        return new RippleDrawable(ColorStateList.valueOf(dark ? 0x32FFFFFF : 0x20165346),
                shape(color, radius), shape(Color.WHITE, radius));
    }

    TextView text(String label, int size, int color, boolean bold) {
        TextView view = new TextView(activity);
        view.setText(label);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(null, Typeface.BOLD);
        return view;
    }

    void leading(TextView view, String icon, int size, int gap) {
        view.setCompoundDrawablesRelative(SqIcons.icon(activity, icon, view.getCurrentTextColor(), size),
                null, null, null);
        view.setCompoundDrawablePadding(dp(gap));
    }

    Button button(String title, String icon, boolean filled) {
        Button button = new Button(activity);
        button.setAllCaps(false);
        button.setText(title);
        button.setTextSize(15);
        button.setTypeface(null, Typeface.BOLD);
        button.setTextColor(filled ? onPrimary : onTone);
        button.setBackground(ripple(filled ? primary : soft, 28));
        button.setStateListAnimator(null);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setMinHeight(dp(48));
        button.setMinimumHeight(dp(48));
        button.setPadding(dp(14), dp(8), dp(14), dp(8));
        if (icon != null) leading(button, icon, 20, 6);
        return button;
    }

    ImageButton iconButton(String icon, String title) {
        ImageButton button = new ImageButton(activity);
        button.setImageDrawable(SqIcons.icon(activity, icon, ink, 22));
        button.setBackground(ripple(Color.TRANSPARENT, 24));
        button.setContentDescription(title);
        button.setTooltipText(title);
        button.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(48)));
        button.setPadding(dp(12), dp(12), dp(12), dp(12));
        return button;
    }
}
