package com.checkin.hub;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

final class SiteSheet {
    static void show(MainActivity a, ConfigStore store, ConfigStore.Site site,
                     TodayStatus status, boolean hideBalances) {
        SqUi ui = a.ui;
        Dialog sheet = new Dialog(a, ui.dark ? android.R.style.Theme_Material_Dialog_NoActionBar
                : android.R.style.Theme_Material_Light_Dialog_NoActionBar);
        sheet.setCanceledOnTouchOutside(true);
        Window window = sheet.getWindow();
        window.setGravity(Gravity.BOTTOM);
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setDimAmount(.38f);

        LinearLayout panel = ui.column();
        GradientDrawable background = ui.shape(ui.card, 0);
        float r = ui.dp(28);
        background.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        panel.setBackground(background);
        panel.setPadding(ui.dp(20), ui.dp(10), ui.dp(20), 0);
        View handle = new View(a);
        handle.setBackground(ui.shape(ui.line, 2));
        LinearLayout.LayoutParams grip = new LinearLayout.LayoutParams(ui.dp(34), ui.dp(4));
        grip.gravity = Gravity.CENTER_HORIZONTAL;
        grip.bottomMargin = ui.dp(12);
        panel.addView(handle, grip);

        LinearLayout header = ui.row();
        ImageView mark = new ImageView(a);
        mark.setImageDrawable(SqIcons.mark(a, site.id, ui.dark));
        header.addView(mark, new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)));
        LinearLayout identity = ui.column();
        identity.setPadding(ui.dp(12), 0, ui.dp(4), 0);
        TextView name = ui.text(site.name, 20, ui.ink, true);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        identity.addView(name);
        TextView host = ui.text(a.safeUrl(site.baseUrl), 13, ui.muted, false);
        host.setSingleLine(true);
        host.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        identity.addView(host);
        header.addView(identity, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));
        ImageButton close = ui.iconButton("close", "关闭站点操作");
        close.setOnClickListener(v -> sheet.dismiss());
        header.addView(close);
        panel.addView(header);

        ScrollView scroll = new ScrollView(a);
        LinearLayout body = ui.column();
        body.setPadding(0, ui.dp(16), 0, ui.dp(16));
        scroll.addView(body);
        panel.addView(scroll, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));

        LinearLayout summary = ui.row();
        summary.setBackground(ui.shape(ui.soft, 20));
        summary.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14));
        int color = switch (status) {
            case DONE -> ui.primary;
            case LOGIN, FAILED -> ui.danger;
            case UNCONFIRMED -> ui.amber;
            default -> ui.muted;
        };
        String balance = store.getMeta(site.id, "bal");
        String display = balance.isEmpty() ? "—" : hideBalances ? "••••" : balance;
        metric(ui, summary, "今日状态", status.label, color);
        View divider = new View(a);
        divider.setBackgroundColor(ui.line);
        summary.addView(divider, new LinearLayout.LayoutParams(ui.dp(1), ui.dp(36)));
        metric(ui, summary, "上次余额", display, ui.ink);
        body.addView(summary);

        String result = store.getMeta(site.id, "st");
        String resultTime = store.getMeta(site.id, "stTime");
        String balanceTime = store.getMeta(site.id, "balTime");
        String error = store.getMeta(site.id, "balErr");
        if (!result.isEmpty() && !result.startsWith("余额") && !result.startsWith("未读到余额")) {
            String time = resultTime.isEmpty() ? "日期未知" : resultTime;
            note(ui, body, result.replace("今日已签到", "已签到").replace("已点击", "已提交，待站点确认") + " · " + time, ui.muted);
        }
        if (!balanceTime.isEmpty()) note(ui, body, "余额更新于 " + balanceTime, ui.muted);
        if (!error.isEmpty()) note(ui, body, "余额读取失败 · " + error, ui.danger);

        Runnable login = () -> a.openWeb(site, "login");
        Runnable checkin = () -> a.openWeb(site, "checkin");
        boolean needsLogin = status == TodayStatus.LOGIN;
        String mainAction = switch (status) {
            case LOGIN -> "重新登录";
            case DONE -> "再次签到";
            case FAILED -> "重试签到";
            default -> "立即签到";
        };
        Button primary = ui.button(mainAction, needsLogin ? "login" : "checkCircle", true);
        primary.setOnClickListener(v -> run(sheet, needsLogin ? login : checkin));
        LinearLayout.LayoutParams action = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        action.setMargins(0, ui.dp(16), 0, ui.dp(6));
        body.addView(primary, action);
        option(ui, body, sheet, "刷新余额", "refresh", ui.ink, () -> a.openWeb(site, "balance"));
        if (needsLogin) option(ui, body, sheet, "单站签到", "checkCircle", ui.ink, checkin);
        else option(ui, body, sheet, "登录站点", "login", ui.ink, login);
        option(ui, body, sheet, "编辑站点", "edit", ui.ink, () -> a.editSite(site));
        option(ui, body, sheet, "学习接口（录制）", "settings", ui.ink, () -> a.startLearn(site));
        String learned = a.learnedSummary(site);
        if (!learned.isEmpty()) note(ui, body, learned, ui.muted);
        option(ui, body, sheet, site.enabled ? "停用站点" : "启用站点", "power", ui.ink, () -> a.toggleSite(site));
        option(ui, body, sheet, "删除站点", "trash", ui.danger, () -> a.confirmDelete(site));

        sheet.setContentView(panel);
        sheet.show();
        int width = Math.min(a.getResources().getDisplayMetrics().widthPixels, ui.dp(600));
        window.setLayout(width, WRAP_CONTENT);
    }

    private static void metric(SqUi ui, LinearLayout row, String title, String value, int color) {
        LinearLayout column = ui.column();
        if (row.getChildCount() > 0) column.setPadding(ui.dp(16), 0, 0, 0);
        column.addView(ui.text(title, 13, ui.muted, false));
        column.addView(ui.text(value, 17, color, true));
        row.addView(column, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));
    }

    private static void note(SqUi ui, LinearLayout body, String value, int color) {
        TextView text = ui.text(value, 13, color, false);
        text.setPadding(ui.dp(6), ui.dp(6), ui.dp(6), 0);
        body.addView(text);
    }

    private static void option(SqUi ui, LinearLayout body, Dialog sheet, String title, String icon, int color, Runnable action) {
        Button button = ui.button(title, null, false);
        button.setTextColor(color);
        button.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        button.setBackground(ui.ripple(Color.TRANSPARENT, 16));
        ui.leading(button, icon, 21, 14);
        button.setOnClickListener(v -> run(sheet, action));
        body.addView(button);
    }

    private static void run(Dialog sheet, Runnable action) {
        sheet.dismiss();
        action.run();
    }
}
