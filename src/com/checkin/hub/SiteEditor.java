package com.checkin.hub;

import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

final class SiteEditor {
    static void show(MainActivity a, ConfigStore store, ConfigStore.Site existing, Runnable onSaved) {
        SqUi ui = a.ui;
        Dialog editor = new Dialog(a, ui.dark ? android.R.style.Theme_Material_NoActionBar
                : android.R.style.Theme_Material_Light_NoActionBar);
        Window window = editor.getWindow();
        window.setStatusBarColor(ui.bg);
        window.setNavigationBarColor(ui.bg);
        if (!ui.dark) window.getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);

        LinearLayout page = ui.column();
        page.setBackgroundColor(ui.bg);
        LinearLayout bar = ui.row();
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(ui.dp(4), ui.dp(8), ui.dp(16), ui.dp(8));
        ImageButton close = ui.iconButton("close", "取消并返回");
        close.setOnClickListener(v -> editor.dismiss());
        bar.addView(close);
        String title = existing == null ? "添加站点" : "编辑站点";
        editor.setTitle(title);
        bar.addView(ui.text(title, 21, ui.ink, false), new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));
        Button save = ui.button("保存", "check", true);
        bar.addView(save, new LinearLayout.LayoutParams(WRAP_CONTENT, ui.dp(48)));
        page.addView(bar);

        ScrollView scroll = new ScrollView(a);
        LinearLayout body = ui.column();
        body.setPadding(ui.dp(16), 0, ui.dp(16), ui.dp(28));
        scroll.addView(body);
        page.addView(scroll, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));

        LinearLayout basic = group(ui, body, "基本信息");
        EditText name = field(ui, basic, "站点名称", "例如，星驰 API", existing == null ? "" : existing.name, "edit");
        EditText url = field(ui, basic, "站点地址", "https://example.com", existing == null ? "" : existing.baseUrl, "globe");

        LinearLayout options = group(ui, body, "签到与余额");
        options.addView(ui.text("站点引擎", 14, ui.ink, true));
        Spinner engine = new Spinner(editor.getContext(), Spinner.MODE_DROPDOWN);
        engine.setContentDescription("站点引擎");
        ArrayAdapter<String> choices = new ArrayAdapter<>(editor.getContext(),
                android.R.layout.simple_spinner_item, ConfigStore.ENGINE_LABELS);
        choices.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        engine.setAdapter(choices);
        if (existing != null) {
            for (int i = 0; i < ConfigStore.ENGINES.length; i++) {
                if (ConfigStore.ENGINES[i].equals(existing.engine)) engine.setSelection(i);
            }
        }
        engine.setMinimumHeight(ui.dp(48));
        engine.setBackgroundTintList(ColorStateList.valueOf(ui.primary));
        options.addView(engine);
        options.addView(ui.text("不确定站点类型时，可选择自动识别。", 13, ui.muted, false));
        Switch enabled = new Switch(editor.getContext());
        enabled.setText("参与批量刷新和签到");
        enabled.setTextSize(15);
        enabled.setTextColor(ui.ink);
        enabled.setMinHeight(ui.dp(52));
        enabled.setSwitchPadding(ui.dp(8));
        enabled.setChecked(existing == null || existing.enabled);
        int[][] states = {{android.R.attr.state_checked}, {}};
        enabled.setThumbTintList(new ColorStateList(states, new int[]{ui.primary, ui.muted}));
        enabled.setTrackTintList(new ColorStateList(states, new int[]{ui.tone, ui.line}));
        options.addView(enabled);

        LinearLayout links = group(ui, body, "自定义地址（选填）");
        EditText console = field(ui, links, "余额页地址", "默认使用站点下的 /console", existing == null ? "" : existing.consoleUrl, null);
        EditText checkin = field(ui, links, "签到页地址", "默认与余额页相同", existing == null ? "" : existing.checkinUrl, null);
        EditText api = field(ui, links, "签到接口路径", "例如 /api/user/checkin", existing == null ? "" : existing.checkinApi, null);
        links.addView(ui.text("留空时使用引擎默认路径。", 13, ui.muted, false));
        engine.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                String path = ConfigStore.engineDefaultCheckinApi(ConfigStore.ENGINES[position]);
                if (value(api).isEmpty() && !path.isEmpty()) api.setText(path);
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });

        save.setOnClickListener(v -> {
            String label = value(name), base = value(url), con = value(console), chk = value(checkin), path = value(api);
            if (label.isEmpty()) { invalid(name, "请填写站点名称"); return; }
            if (base.isEmpty()) { invalid(url, "请填写站点地址"); return; }
            for (EditText address : new EditText[]{url, console, checkin}) {
                if (!value(address).isEmpty() && !a.validUrl(value(address))) {
                    invalid(address, "请填写有效的 HTTP 或 HTTPS 地址");
                    return;
                }
            }
            if (!a.validCheckinApi(path)) {
                invalid(api, "请填写同站点的路径，例如 /api/user/checkin");
                return;
            }
            if (con.isEmpty()) con = base.endsWith("/") ? base + "console" : base + "/console";
            if (chk.isEmpty()) chk = con;
            List<ConfigStore.Site> sites = store.load();
            ConfigStore.Site target = existing;
            if (existing == null) {
                target = new ConfigStore.Site(ConfigStore.newId(), label, base, con, chk, path, enabled.isChecked());
                sites.add(target);
            } else {
                for (ConfigStore.Site site : sites) {
                    if (site.id != null && site.id.equals(existing.id)) { target = site; break; }
                }
                target.name = label;
                target.baseUrl = base;
                target.consoleUrl = con;
                target.checkinUrl = chk;
                target.checkinApi = path;
                target.enabled = enabled.isChecked();
            }
            target.engine = ConfigStore.ENGINES[Math.max(0, engine.getSelectedItemPosition())];
            store.save(sites);
            editor.dismiss();
            onSaved.run();
            Toast.makeText(a, "已保存", Toast.LENGTH_SHORT).show();
        });
        editor.setContentView(page);
        editor.show();
    }

    private static LinearLayout group(SqUi ui, LinearLayout body, String title) {
        TextView heading = ui.text(title, 14, ui.primary, true);
        heading.setPadding(ui.dp(6), ui.dp(16), 0, ui.dp(8));
        body.addView(heading);
        LinearLayout card = ui.column();
        card.setBackground(ui.shape(ui.card, 22));
        card.setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(8));
        body.addView(card);
        return card;
    }

    private static EditText field(SqUi ui, LinearLayout group, String title, String hint, String initial, String icon) {
        TextView label = ui.text(title, 14, ui.ink, true);
        EditText input = new EditText(group.getContext());
        input.setId(View.generateViewId());
        label.setLabelFor(input.getId());
        group.addView(label);
        input.setSingleLine(true);
        if (!"edit".equals(icon)) input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        input.setHint(hint);
        input.setHintTextColor(ui.muted);
        input.setText(initial);
        input.setTextColor(ui.ink);
        input.setTextSize(16);
        input.setMinHeight(ui.dp(52));
        GradientDrawable surface = ui.shape(ui.soft, 14);
        input.setBackground(surface);
        input.setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10));
        input.setOnFocusChangeListener((v, focused) -> surface.setStroke(ui.dp(focused ? 2 : 1), focused ? ui.primary : ui.line));
        surface.setStroke(ui.dp(1), ui.line);
        if (icon != null) {
            input.setCompoundDrawablesRelativeWithIntrinsicBounds(SqIcons.icon(group.getContext(), icon, ui.muted, 20), null, null, null);
            input.setCompoundDrawablePadding(ui.dp(10));
        }
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        params.setMargins(0, ui.dp(6), 0, ui.dp(12));
        group.addView(input, params);
        return input;
    }

    private static String value(EditText input) { return input.getText().toString().trim(); }

    private static void invalid(EditText input, String message) {
        input.requestFocus();
        input.setError(message);
    }
}
