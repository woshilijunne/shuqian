package com.checkin.hub;

import android.graphics.Color;
import android.os.Bundle;
import android.text.Editable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.style.RelativeSizeSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

final class Dashboard extends LinearLayout {
    private static final int TODAY = 0, SITES = 1, BALANCES = 2;
    private static final String[] TABS = {"今日", "站点", "余额"};
    private static final String[] GLYPHS = {"calendar", "sites", "wallet"};
    private static final String[] FILTERS = {"全部", "待签到", "需处理", "已签到", "已启用", "已停用"};

    private final MainActivity activity;
    private final ConfigStore store;
    private final SqUi ui;
    private final LinearLayout bar, summary, filters, rows, nav;
    private final ScrollView scroll;
    private final HorizontalScrollView filterScroll;
    private final LinearLayout searchBox;
    private final EditText search;
    private final List<Snapshot> sites = new ArrayList<>();
    private final String[] queries = {"", "", ""};
    private final int[] positions = new int[3];
    private int page, filter;
    private boolean hideBalances, switchingPage;

    Dashboard(MainActivity activity, ConfigStore store, TextView batchProgress, Bundle state) {
        super(activity);
        this.activity = activity;
        this.store = store;
        ui = activity.ui;
        hideBalances = ui.prefs.getBoolean("hideBalances", false);
        if (state != null) {
            page = state.getInt("page");
            filter = state.getInt("filter");
            for (int i = 0; i < TABS.length; i++) {
                queries[i] = state.getString("query" + i, "");
                positions[i] = state.getInt("scroll" + i);
            }
        }

        setOrientation(VERTICAL);
        setFocusableInTouchMode(true);
        bar = ui.row();
        bar.setPadding(dp(18), dp(8), dp(8), dp(8));
        addView(bar);
        addView(batchProgress);

        scroll = new ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout content = ui.column();
        content.setPadding(dp(16), dp(6), dp(16), dp(22));
        scroll.addView(content);
        addView(scroll, new LayoutParams(MATCH_PARENT, 0, 1));
        summary = ui.column();
        content.addView(summary);

        searchBox = ui.row();
        searchBox.setBackground(ui.shape(ui.soft, 28));
        searchBox.setPadding(dp(16), 0, dp(2), 0);
        search = new EditText(activity);
        search.setSingleLine(true);
        search.setHint("搜索站点名称或域名");
        search.setHintTextColor(ui.muted);
        search.setTextColor(ui.ink);
        search.setBackground(null);
        search.setTextSize(15);
        search.setMinHeight(dp(52));
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        ui.leading(search, "search", 21, 9);
        searchBox.addView(search, weight());
        searchBox.addView(icon("close", "清除搜索和筛选", v -> clearSearch()));
        content.addView(searchBox, spaced(0, 10));
        filterScroll = new HorizontalScrollView(activity);
        filterScroll.setHorizontalScrollBarEnabled(false);
        filters = ui.row();
        filterScroll.addView(filters);
        content.addView(filterScroll, spaced(0, 8));
        rows = ui.column();
        rows.setBackground(ui.shape(ui.card, 24));
        rows.setClipToOutline(true);
        content.addView(rows);
        nav = ui.row();
        nav.setBackgroundColor(ui.card);
        nav.setPadding(0, dp(8), 0, dp(8));
        addView(nav);
        showPage();
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (switchingPage) return;
                queries[page] = s.toString();
                renderRows();
            }
            public void afterTextChanged(Editable s) {}
        });
    }

    private int dp(int value) { return ui.dp(value); }
    private LayoutParams weight() { return new LayoutParams(0, WRAP_CONTENT, 1); }
    private LayoutParams spaced(int top, int bottom) {
        LayoutParams params = new LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        params.setMargins(0, dp(top), 0, dp(bottom));
        return params;
    }

    private ImageButton icon(String id, String description, OnClickListener action) {
        ImageButton button = ui.iconButton(id, description);
        button.setOnClickListener(action);
        return button;
    }

    void save(Bundle state) {
        state.putInt("page", page);
        state.putInt("filter", filter);
        positions[page] = scroll.getScrollY();
        for (int i = 0; i < TABS.length; i++) {
            state.putString("query" + i, queries[i]);
            state.putInt("scroll" + i, positions[i]);
        }
    }

    boolean back() {
        if (page == TODAY) return false;
        if (!queries[page].isEmpty() || (page == SITES && filter != 0)) clearSearch();
        else navigate(TODAY);
        return true;
    }

    private void clearSearch() {
        if (page == SITES) {
            filter = 0;
            updateFilters();
            filterScroll.scrollTo(0, 0);
        }
        search.setText("");
        scroll.scrollTo(0, 0);
    }

    private void navigate(int target) {
        if (target == page) { scroll.smoothScrollTo(0, 0); return; }
        requestFocus();
        activity.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(getWindowToken(), 0);
        positions[page] = scroll.getScrollY();
        page = target;
        showPage();
        render();
    }

    private void showPage() {
        updateBar();
        searchBox.setVisibility(page == TODAY ? GONE : VISIBLE);
        filterScroll.setVisibility(page == SITES ? VISIBLE : GONE);
        switchingPage = true;
        search.setText(queries[page]);
        switchingPage = false;
        search.setSelection(search.length());
        scroll.addOnLayoutChangeListener(new OnLayoutChangeListener() {
            @Override public void onLayoutChange(View view, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                scroll.removeOnLayoutChangeListener(this);
                scroll.scrollTo(0, positions[page]);
            }
        });
        nav.removeAllViews();
        for (int i = 0; i < TABS.length; i++) {
            int index = i;
            boolean active = page == i;
            LinearLayout tab = ui.column();
            tab.setGravity(Gravity.CENTER);
            tab.setContentDescription(TABS[i]);
            tab.setSelected(active);
            tab.setFocusable(true);
            tab.setBackground(ui.ripple(Color.TRANSPARENT, 24));
            ImageView glyph = new ImageView(activity);
            glyph.setImageDrawable(SqIcons.icon(activity, GLYPHS[i], active ? ui.onTone : ui.muted, 22));
            glyph.setScaleType(ImageView.ScaleType.CENTER);
            if (active) glyph.setBackground(ui.shape(ui.tone, 18));
            tab.addView(glyph, new LayoutParams(dp(64), dp(32)));
            TextView caption = ui.text(TABS[i], 12, active ? ui.onTone : ui.muted, active);
            caption.setPadding(0, dp(3), 0, 0);
            tab.addView(caption, new LayoutParams(WRAP_CONTENT, WRAP_CONTENT));
            tab.setOnClickListener(v -> navigate(index));
            nav.addView(tab, weight());
        }
    }

    private void updateBar() {
        bar.removeAllViews();
        TextView title = ui.text(page == TODAY ? "枢签" : page == SITES ? "我的站点" : "余额总览", 23, ui.ink, true);
        if (page == TODAY) {
            android.graphics.drawable.Drawable logo = activity.getDrawable(getResources().getIdentifier(
                    "ic_launcher_foreground", "drawable", activity.getPackageName()));
            logo.setBounds(-dp(11), 0, dp(37), dp(48));
            title.setCompoundDrawablesRelative(logo, null, null, null);
            title.setCompoundDrawablePadding(-dp(15));
        }
        bar.addView(title, weight());
        if (page == TODAY) {
            bar.addView(icon("search", "搜索站点", v -> {
                navigate(SITES);
                scroll.scrollTo(0, 0);
                positions[SITES] = 0;
                search.requestFocus();
                search.post(() -> activity.getSystemService(InputMethodManager.class)
                        .showSoftInput(search, InputMethodManager.SHOW_IMPLICIT));
            }));
        } else if (page == SITES) {
            bar.addView(icon("sort", "调整站点顺序", v -> activity.showSiteOrderDialog()));
            bar.addView(icon("add", "添加站点", v -> activity.editSite(null)));
        } else {
            bar.addView(icon(hideBalances ? "visibility" : "visibilityOff", hideBalances ? "显示余额" : "隐藏余额", v -> {
                hideBalances = !hideBalances;
                ui.prefs.edit().putBoolean("hideBalances", hideBalances).apply();
                updateBar();
                renderRows();
            }));
            bar.addView(icon("refresh", "刷新全部余额", v -> activity.startBatch(false)));
        }
        if (page != BALANCES) bar.addView(icon("settings", "设置与备份", v -> activity.showSettings()));
    }

    private final class Snapshot {
        final ConfigStore.Site site;
        final TodayStatus status;
        final String balance, updated, error;

        Snapshot(ConfigStore.Site site, String today) {
            this.site = site;
            status = TodayStatus.of(site.enabled, store.getMeta(site.id, "st"), store.getMeta(site.id, "stTime"), today);
            balance = store.getMeta(site.id, "bal");
            updated = store.getMeta(site.id, "balTime");
            error = store.getMeta(site.id, "balErr");
        }

        boolean matches(int option) {
            return switch (option) {
                case 1 -> status == TodayStatus.PENDING;
                case 2 -> !error.isEmpty() || status == TodayStatus.FAILED || status == TodayStatus.LOGIN
                        || status == TodayStatus.UNCONFIRMED;
                case 3 -> status == TodayStatus.DONE;
                case 4 -> site.enabled;
                case 5 -> !site.enabled;
                default -> true;
            };
        }
    }

    void render() {
        String today = LocalDate.now().toString();
        sites.clear();
        for (ConfigStore.Site site : store.load()) sites.add(new Snapshot(site, today));
        summary.removeAllViews();
        if (page == TODAY) renderToday();
        if (page == BALANCES) renderBalances();
        if (page == SITES) updateFilters();
        renderRows();
    }

    private void renderToday() {
        int enabled = 0, done = 0, pending = 0;
        for (Snapshot item : sites) {
            if (item.site.enabled) enabled++;
            if (item.status == TodayStatus.DONE) done++;
            if (item.status == TodayStatus.PENDING) pending++;
        }
        int attention = enabled - done - pending;
        LinearLayout hero = ui.row();
        hero.setGravity(Gravity.BOTTOM);
        hero.setBackground(ui.shape(ui.tone, 28));
        hero.setClipToOutline(true);
        LinearLayout info = ui.column();
        info.setPadding(dp(20), dp(19), 0, dp(18));
        TextView label = ui.text("今日签到", 15, ui.onTone, true);
        ui.leading(label, "calendar", 18, 7);
        info.addView(label);
        TextView score = ui.text("", 44, ui.onTone, true);
        SpannableString value = new SpannableString(done + "  /  " + enabled);
        value.setSpan(new RelativeSizeSpan(.48f), String.valueOf(done).length(), value.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        score.setText(value);
        score.setMaxLines(1);
        score.setAutoSizeTextTypeUniformWithConfiguration(20, 44, 1, TypedValue.COMPLEX_UNIT_SP);
        info.addView(score, spaced(4, 7));

        LinearLayout track = ui.row();
        track.setBackground(ui.shape(ui.dark ? 0xFF467366 : 0xFFB1D6C9, 5));
        track.setWeightSum(Math.max(1, enabled));
        View completed = new View(activity);
        completed.setBackground(ui.shape(ui.primary, 5));
        track.addView(completed, new LayoutParams(0, MATCH_PARENT, done));
        track.setContentDescription("今日已签到 " + done + " 个，共启用 " + enabled + " 个站点");
        info.addView(track, new LayoutParams(MATCH_PARENT, dp(7)));
        String caption = enabled == 0 ? "暂无启用的站点" : done == enabled ? "今日签到已完成"
                : pending + " 个待签到" + (attention > 0 ? "  ·  " + attention + " 个签到异常" : "");
        info.addView(ui.text(caption, 12, ui.onTone, false), spaced(10, 0));
        hero.addView(info, new LayoutParams(0, WRAP_CONTENT, 1));
        ImageView lake = new ImageView(activity);
        lake.setImageDrawable(SqIcons.lake(activity));
        lake.setScaleType(ImageView.ScaleType.FIT_END);
        float scale = getResources().getConfiguration().fontScale;
        int width = getResources().getConfiguration().screenWidthDp;
        if (width / scale >= 260) {
            hero.addView(lake, new LayoutParams(0, dp(142), width / scale < 360 ? .72f : 1f));
        }
        summary.addView(hero, spaced(0, 14));

        boolean stack = width / scale < 295;
        LinearLayout quick = stack ? ui.column() : ui.row();
        Button sign = ui.button("全部签到", "doneAll", true);
        sign.setOnClickListener(v -> activity.startBatch(true));
        Button refresh = ui.button("刷新余额", "refresh", false);
        refresh.setOnClickListener(v -> activity.startBatch(false));
        quick.addView(sign, stack ? spaced(0, 8) : weight());
        if (!stack) quick.addView(new View(activity), new LayoutParams(dp(10), 1));
        quick.addView(refresh, stack ? spaced(0, 0) : weight());
        summary.addView(quick, spaced(0, 12));

        LinearLayout heading = ui.row();
        heading.addView(ui.text("我的站点", 18, ui.ink, true), new LayoutParams(WRAP_CONTENT, WRAP_CONTENT));
        heading.addView(ui.text("  " + sites.size(), 14, ui.muted, false), weight());
        Button add = ui.button("添加站点", "add", false);
        add.setBackground(ui.ripple(Color.TRANSPARENT, 24));
        add.setPadding(dp(8), 0, dp(4), 0);
        add.setTextColor(ui.primary);
        add.setOnClickListener(v -> activity.editSite(null));
        heading.addView(add);
        summary.addView(heading, spaced(0, 4));
    }

    private void renderBalances() {
        int loaded = 0;
        for (Snapshot item : sites) if (!item.balance.isEmpty()) loaded++;
        LinearLayout banner = ui.row();
        banner.setPadding(dp(18), dp(18), dp(18), dp(18));
        banner.setBackground(ui.shape(ui.tone, 24));
        ImageView wallet = new ImageView(activity);
        wallet.setImageDrawable(SqIcons.icon(activity, "wallet", ui.onTone, 30));
        banner.addView(wallet, new LayoutParams(dp(30), dp(30)));
        LinearLayout note = ui.column();
        note.setPadding(dp(14), 0, 0, 0);
        note.addView(ui.text(loaded + " / " + sites.size() + " 个站点有余额记录", 17, ui.onTone, true));
        note.addView(ui.text("各站点按原币种单独显示", 13, ui.onTone, false), spaced(3, 0));
        banner.addView(note, weight());
        summary.addView(banner, spaced(0, 14));
    }

    private void updateFilters() {
        filters.removeAllViews();
        for (int i = 0; i < FILTERS.length; i++) {
            int option = i, count = 0;
            for (Snapshot item : sites) if (item.matches(i)) count++;
            Button chip = ui.button(FILTERS[i] + " " + count, null, false);
            chip.setTextSize(13);
            chip.setSelected(i == filter);
            chip.setTextColor(i == filter ? ui.onTone : ui.muted);
            chip.setBackground(ui.ripple(i == filter ? ui.tone : ui.card, 16));
            chip.setPadding(dp(12), 0, dp(12), 0);
            chip.setOnClickListener(v -> {
                filter = option;
                updateFilters();
                renderRows();
            });
            LayoutParams params = new LayoutParams(WRAP_CONTENT, WRAP_CONTENT);
            params.setMarginEnd(dp(6));
            filters.addView(chip, params);
        }
    }

    private void renderRows() {
        rows.removeAllViews();
        String query = queries[page].trim().toLowerCase(Locale.ROOT);
        for (Snapshot item : sites) {
            ConfigStore.Site site = item.site;
            if (page == SITES && !item.matches(filter)) continue;
            if (!(site.name + " " + site.baseUrl).toLowerCase(Locale.ROOT).contains(query)) continue;
            if (rows.getChildCount() > 0) {
                View divider = new View(activity);
                divider.setBackgroundColor(ui.line);
                LayoutParams params = new LayoutParams(MATCH_PARENT, Math.max(1, dp(1)));
                params.setMargins(dp(66), 0, dp(14), 0);
                rows.addView(divider, params);
            }
            rows.addView(siteRow(item));
        }
        if (rows.getChildCount() == 0) {
            boolean empty = sites.isEmpty();
            TextView message = ui.text(empty ? "还没有站点" : "没有匹配的站点", 15, ui.muted, false);
            message.setGravity(Gravity.CENTER);
            message.setPadding(0, dp(26), 0, dp(14));
            rows.addView(message);
            Button action = ui.button(empty ? "添加站点" : "清除筛选", empty ? "add" : "close", false);
            action.setOnClickListener(v -> { if (empty) activity.editSite(null); else clearSearch(); });
            LayoutParams params = new LayoutParams(WRAP_CONTENT, WRAP_CONTENT);
            params.gravity = Gravity.CENTER_HORIZONTAL;
            params.bottomMargin = dp(22);
            rows.addView(action, params);
        }
    }

    private TextView singleLine(String text, int size, int color, boolean bold) {
        TextView value = ui.text(text, size, color, bold);
        value.setSingleLine(true);
        value.setEllipsize(TextUtils.TruncateAt.END);
        return value;
    }

    private View siteRow(Snapshot item) {
        ConfigStore.Site site = item.site;
        LinearLayout row = ui.row();
        row.setMinimumHeight(dp(72));
        row.setPadding(dp(14), dp(12), dp(14), dp(12));
        row.setBackground(ui.ripple(Color.TRANSPARENT, 0));
        row.setFocusable(true);
        row.setOnClickListener(v -> {
            if (!activity.busy()) SiteSheet.show(activity, store, site, item.status, hideBalances);
        });
        ImageView mark = new ImageView(activity);
        mark.setImageDrawable(SqIcons.mark(activity, site.id, ui.dark));
        row.addView(mark, new LayoutParams(dp(40), dp(40)));
        LinearLayout details = ui.column();
        details.setPadding(dp(12), 0, dp(6), 0);
        details.addView(singleLine(site.name, 16, ui.ink, true));
        if (page == TODAY) {
            details.addView(statusLabel(item.status), spaced(3, 0));
        } else if (page == SITES) {
            details.addView(singleLine(activity.safeUrl(site.baseUrl), 13, ui.muted, false), spaced(3, 0));
        } else {
            String time = item.balance.isEmpty() ? "暂无余额记录" : item.updated.isEmpty() ? "更新时间未知" : item.updated;
            details.addView(ui.text(time + (site.enabled ? "" : " · 已停用"), 12, ui.muted, false), spaced(3, 0));
        }
        if (!item.error.isEmpty()) {
            details.addView(ui.text("余额读取失败", 12, ui.danger, false), spaced(2, 0));
        }
        row.addView(details, weight());
        if (page == SITES) {
            row.addView(statusLabel(item.status));
        } else {
            String amount = item.balance.isEmpty() ? "—" : hideBalances ? "••••" : item.balance;
            TextView value = singleLine(amount, 16, item.balance.isEmpty() ? ui.muted : ui.ink, true);
            value.setMaxWidth(dp(Math.min(152, getResources().getConfiguration().screenWidthDp / 3)));
            row.addView(value);
        }
        if (page != TODAY) {
            ImageView arrow = new ImageView(activity);
            arrow.setImageDrawable(SqIcons.icon(activity, "chevron", ui.muted, 17));
            row.addView(arrow, new LayoutParams(dp(18), dp(18)));
        }
        return row;
    }

    private TextView statusLabel(TodayStatus status) {
        int color = switch (status) {
            case DONE -> ui.primary;
            case LOGIN, FAILED -> ui.danger;
            case DISABLED -> ui.muted;
            default -> ui.amber;
        };
        String icon = switch (status) {
            case DONE -> "checkCircle";
            case LOGIN, FAILED -> "error";
            case DISABLED -> "power";
            default -> "clock";
        };
        TextView state = ui.text(status.label, 13, color, false);
        ui.leading(state, icon, 15, 4);
        return state;
    }
}
