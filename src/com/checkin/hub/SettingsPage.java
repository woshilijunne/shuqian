package com.checkin.hub;

import android.app.AlertDialog;
import android.app.Dialog;
import android.graphics.Color;
import android.view.View;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

final class SettingsPage {
    static void show(MainActivity a, int siteCount) {
        SqUi ui = a.ui;
        Dialog settings = new Dialog(a, ui.dark ? android.R.style.Theme_Material_NoActionBar
                : android.R.style.Theme_Material_Light_NoActionBar);
        settings.setTitle("设置");
        ui.applyBars(settings.getWindow());
        settings.getWindow().setNavigationBarColor(ui.bg);

        LinearLayout page = ui.column();
        page.setBackgroundColor(ui.bg);
        LinearLayout bar = ui.row();
        bar.setPadding(ui.dp(4), ui.dp(8), ui.dp(16), ui.dp(8));
        ImageButton back = ui.iconButton("back", "返回");
        back.setOnClickListener(v -> settings.dismiss());
        bar.addView(back);
        bar.addView(ui.text("设置", 21, ui.ink, false));
        page.addView(bar);

        ScrollView scroll = new ScrollView(a);
        LinearLayout body = ui.column();
        body.setPadding(ui.dp(16), 0, ui.dp(16), ui.dp(28));
        scroll.addView(body);
        page.addView(scroll, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));

        LinearLayout appearance = section(ui, body, "外观");
        String[] themes = {"跟随系统", "浅色", "深色"};
        int mode = ui.prefs.getInt("theme", 0);
        row(a, appearance, "palette", "应用主题", themes[mode], v -> new AlertDialog.Builder(a)
                .setTitle("应用主题")
                .setSingleChoiceItems(themes, mode, (dialog, selected) -> {
                    dialog.dismiss();
                    if (selected == mode) return;
                    ui.prefs.edit().putInt("theme", selected).apply();
                    settings.dismiss();
                    a.recreate();
                })
                .setNegativeButton("取消", null)
                .show());

        LinearLayout backup = section(ui, body, "站点与备份");
        row(a, backup, "download", "导出备份", siteCount + " 个站点 · JSON 格式", v -> {
            settings.dismiss();
            a.selectBackupFile(true);
        });
        View divider = new View(a);
        divider.setBackgroundColor(ui.line);
        LinearLayout.LayoutParams line = new LinearLayout.LayoutParams(MATCH_PARENT, ui.dp(1));
        line.setMarginStart(ui.dp(68));
        line.setMarginEnd(ui.dp(16));
        backup.addView(divider, line);
        row(a, backup, "upload", "恢复备份", "从 JSON 文件恢复站点列表", v -> {
            settings.dismiss();
            a.selectBackupFile(false);
        });

        TextView note = ui.text("备份包含站点配置、最近的余额和签到状态，不含登录状态和 API 密钥。", 13, ui.muted, false);
        ui.leading(note, "info", 18, 10);
        note.setPadding(ui.dp(8), ui.dp(16), ui.dp(8), 0);
        body.addView(note);
        settings.setContentView(page);
        settings.show();
    }

    private static LinearLayout section(SqUi ui, LinearLayout body, String title) {
        TextView heading = ui.text(title, 14, ui.primary, true);
        heading.setPadding(ui.dp(6), ui.dp(16), 0, ui.dp(8));
        body.addView(heading);
        LinearLayout card = ui.column();
        card.setBackground(ui.shape(ui.card, 22));
        body.addView(card);
        return card;
    }

    private static void row(MainActivity a, LinearLayout card, String icon, String title, String detail,
                            View.OnClickListener action) {
        SqUi ui = a.ui;
        LinearLayout row = ui.row();
        row.setMinimumHeight(ui.dp(76));
        row.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
        row.setBackground(ui.ripple(Color.TRANSPARENT, 22));
        row.setOnClickListener(action);
        row.setFocusable(true);
        ImageView glyph = new ImageView(a);
        glyph.setBackground(ui.shape(ui.tone, 20));
        glyph.setImageDrawable(SqIcons.icon(a, icon, ui.onTone, 22));
        glyph.setScaleType(ImageView.ScaleType.CENTER);
        row.addView(glyph, new LinearLayout.LayoutParams(ui.dp(40), ui.dp(40)));
        LinearLayout labels = ui.column();
        labels.setPadding(ui.dp(12), 0, ui.dp(8), 0);
        labels.addView(ui.text(title, 16, ui.ink, false));
        labels.addView(ui.text(detail, 13, ui.muted, false));
        row.addView(labels, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));
        ImageView chevron = new ImageView(a);
        chevron.setImageDrawable(SqIcons.icon(a, "chevron", ui.muted, 18));
        row.addView(chevron);
        card.addView(row);
    }
}
