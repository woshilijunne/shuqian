package com.checkin.hub;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

public class MainActivity extends Activity {
    private static final int REQ_WEB = 100;
    private static final int REQ_EXPORT = 101;
    private static final int REQ_IMPORT = 102;
    private ConfigStore store;
    private LinearLayout listBox;
    private TextView tvLast;
    private TextView tvSummarySites;
    private TextView tvSummaryBalances;
    private TextView tvSummaryErrors;
    private String search = "";
    private int filter;
    private android.webkit.WebView hiddenWeb;   // 后台批量刷新用
    private java.util.List<ConfigStore.Site> batchSites;
    private int batchIdx;
    private boolean batchCheckin;
    private boolean batchRunning;
    private boolean destroyed;
    private final android.os.Handler bh = new android.os.Handler(android.os.Looper.getMainLooper());

    private static final int C = 0x17191D, CARD = 0x23262B, ACC = 0x4DC6A5;
    private static final int TXT = 0xF0F5F2, DIM = 0xA6B5AF, GREEN = 0x67D6A9, RED = 0xF07B70;
    private static final int AMBER = 0xEDB866, LINE = 0x33423F;
    private static final int cc(int a, int rgb) { return (a << 24) | (0x00FFFFFF & rgb); }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        store = new ConfigStore(this);
        store.migrate();
        if (savedInstanceState != null) {
            String pendingId = savedInstanceState.getString("pendingSiteId", "");
            for (ConfigStore.Site site : store.load()) if (site.id.equals(pendingId)) pendingSite = site;
        }

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(cc(255, C));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(cc(255, C));
        int pad = dp(18);
        root.setPadding(pad, pad, pad, dp(34));
        sv.addView(root, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(sv);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout heading = new LinearLayout(this);
        heading.setOrientation(LinearLayout.VERTICAL);
        heading.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView title = new TextView(this);
        title.setText("枢签");
        title.setTextSize(25);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        title.setTextColor(cc(255, TXT));
        heading.addView(title);
        TextView subtitle = new TextView(this);
        subtitle.setText("多站点余额与签到");
        subtitle.setTextSize(13);
        subtitle.setTextColor(cc(255, DIM));
        heading.addView(subtitle);
        header.addView(heading);
        Button btnAdd = btn("+ 添加站点", ACC);
        btnAdd.setTextColor(cc(255, C));
        btnAdd.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)));
        btnAdd.setOnClickListener(v -> editSite(null));
        header.addView(btnAdd);
        Button btnBackup = btn("备份", 0x2A3B37);
        LinearLayout.LayoutParams backupParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(44));
        backupParams.setMargins(dp(7), 0, 0, 0);
        btnBackup.setLayoutParams(backupParams);
        btnBackup.setOnClickListener(v -> showBackupMenu());
        header.addView(btnBackup);
        root.addView(header);

        LinearLayout summary = new LinearLayout(this);
        summary.setGravity(Gravity.CENTER_VERTICAL);
        summary.setPadding(dp(4), dp(13), dp(4), dp(13));
        LinearLayout.LayoutParams summaryParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        summaryParams.setMargins(0, dp(18), 0, dp(14));
        summary.setLayoutParams(summaryParams);
        tvSummarySites = summaryValue(summary, "站点", ACC, true);
        tvSummaryBalances = summaryValue(summary, "余额已读", GREEN, false);
        tvSummaryErrors = summaryValue(summary, "需处理", AMBER, false);
        root.addView(summary);

        tvLast = new TextView(this);
        tvLast.setText("登录各站后即可查余额、签到");
        tvLast.setTextSize(12);
        tvLast.setTextColor(cc(255, DIM));
        tvLast.setPadding(dp(2), 0, dp(2), dp(8));
        root.addView(tvLast);

        LinearLayout brow = new LinearLayout(this);
        brow.setOrientation(LinearLayout.HORIZONTAL);
        Button btnRefreshAll = btn("刷新余额", 0x2A3B37);
        LinearLayout.LayoutParams refreshParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        refreshParams.setMargins(0, 0, dp(4), dp(14));
        btnRefreshAll.setLayoutParams(refreshParams);
        btnRefreshAll.setOnClickListener(v -> startBatch(false));
        Button btnOverview = btn("余额总览", 0x2A3B37);
        LinearLayout.LayoutParams overviewParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        overviewParams.setMargins(dp(4), 0, dp(4), dp(14));
        btnOverview.setLayoutParams(overviewParams);
        btnOverview.setContentDescription("查看所有站点余额和更新时间");
        btnOverview.setOnClickListener(v -> showBalanceOverview());
        Button btnSignAll = btn("全部签到", ACC);
        LinearLayout.LayoutParams signParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        signParams.setMargins(dp(4), 0, 0, dp(14));
        btnSignAll.setTextColor(cc(255, C));
        btnSignAll.setLayoutParams(signParams);
        btnSignAll.setOnClickListener(v -> startBatch(true));
        brow.addView(btnRefreshAll);
        brow.addView(btnOverview);
        brow.addView(btnSignAll);
        root.addView(brow);

        EditText searchBox = field("搜索站点名称或网址", "");
        searchBox.setContentDescription("搜索站点");
        root.addView(searchBox);
        searchBox.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                search = s.toString().trim().toLowerCase(java.util.Locale.ROOT);
                render();
            }
            public void afterTextChanged(android.text.Editable s) {}
        });
        LinearLayout filterRow = new LinearLayout(this);
        filterRow.setGravity(Gravity.CENTER_VERTICAL);
        android.widget.RadioGroup filters = new android.widget.RadioGroup(this);
        filters.setOrientation(LinearLayout.HORIZONTAL);
        filters.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        String[] labels = {"全部", "已启用", "需处理"};
        for (int idx = 0; idx < labels.length; idx++) {
            android.widget.RadioButton option = new android.widget.RadioButton(this);
            option.setId(200 + idx);
            option.setText(labels[idx]);
            option.setTextSize(13);
            filters.addView(option, new LinearLayout.LayoutParams(0, dp(48), 1));
        }
        filters.check(200);
        filters.setOnCheckedChangeListener((group, id) -> { filter = id - 200; render(); });
        Button btnOrder = btn("排序", 0x2A3B37);
        btnOrder.setContentDescription("调整站点顺序");
        btnOrder.setTooltipText("调整站点顺序");
        LinearLayout.LayoutParams orderButtonParams = new LinearLayout.LayoutParams(dp(58), dp(44));
        orderButtonParams.setMargins(dp(4), 0, 0, 0);
        btnOrder.setLayoutParams(orderButtonParams);
        btnOrder.setOnClickListener(v -> {
            if (batchRunning) { toast("请等待批量任务完成"); return; }
            showSiteOrderDialog();
        });
        filterRow.addView(filters);
        filterRow.addView(btnOrder);
        root.addView(filterRow);

        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(listBox);

        ensureHiddenWeb();
        // 隐藏 WebView 必须拿到真实视口：1dp×1dp 会触发移动端媒体查询、把响应式布局压塌，
        // 依赖 IntersectionObserver 懒渲染的签到卡片也永远不出现（批量签到失败的隐形原因）。
        // 用一个 0×0 的容器把它裁掉：父容器不占版面，子 View 仍按 360×640 正常布局。
        android.widget.FrameLayout webHolder = new android.widget.FrameLayout(this);
        webHolder.setClipChildren(true);
        webHolder.setLayoutParams(new LinearLayout.LayoutParams(0, 0));
        webHolder.addView(hiddenWeb, new android.widget.FrameLayout.LayoutParams(dp(360), dp(640)));
        root.addView(webHolder);
        render();
    }

    @Override
    protected void onResume() { super.onResume(); render(); }

    private Button btn(String text, int color) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(13);
        b.setTextColor(cc(255, TXT));
        b.setBackground(background(color, 8, color));
        b.setAllCaps(false);
        b.setPadding(dp(8), 0, dp(8), 0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(dp(44));
        b.setStateListAnimator(null);
        return b;
    }

    private TextView summaryValue(LinearLayout parent, String label, int color, boolean first) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER);
        cell.setPadding(dp(4), 0, dp(4), 0);
        cell.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView value = new TextView(this);
        value.setText("0");
        value.setTextSize(20);
        value.setTypeface(null, android.graphics.Typeface.BOLD);
        value.setTextColor(cc(255, color));
        value.setGravity(Gravity.CENTER);
        cell.addView(value);
        TextView caption = new TextView(this);
        caption.setText(label);
        caption.setTextSize(11);
        caption.setTextColor(cc(255, DIM));
        caption.setGravity(Gravity.CENTER);
        cell.addView(caption);
        if (!first) {
            View divider = new View(this);
            divider.setBackgroundColor(cc(255, LINE));
            LinearLayout.LayoutParams dpv = new LinearLayout.LayoutParams(dp(1), dp(30));
            parent.addView(divider, dpv);
        }
        parent.addView(cell);
        return value;
    }

    private void render() {
        listBox.removeAllViews();
        List<ConfigStore.Site> sites = store.load();
        int balances = 0, errors = 0;
        for (ConfigStore.Site site : sites) {
            if (!store.getMeta(site.id, "bal").isEmpty()) balances++;
            String state = store.getMeta(site.id, "st");
            if (needsAttention(state) || !store.getMeta(site.id, "balErr").isEmpty()) errors++;
        }
        tvSummarySites.setText(String.valueOf(sites.size()));
        tvSummaryBalances.setText(String.valueOf(balances));
        tvSummaryErrors.setText(String.valueOf(errors));
        if (sites.isEmpty()) {
            TextView t = new TextView(this);
            t.setText("还没有站点\n点上方\"+ 添加站点\"开始");
            t.setTextColor(cc(255, DIM));
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(60), 0, dp(60));
            listBox.addView(t);
            return;
        }
        for (ConfigStore.Site s : sites) {
            if (filter == 1 && !s.enabled) continue;
            if (filter == 2 && !needsAttention(store.getMeta(s.id, "st"))
                    && store.getMeta(s.id, "balErr").isEmpty()) continue;
            if (!(s.name + " " + s.baseUrl).toLowerCase(java.util.Locale.ROOT).contains(search)) continue;
            listBox.addView(card(s));
        }
        if (listBox.getChildCount() == 0) {
            TextView empty = new TextView(this);
            empty.setText("没有符合条件的站点");
            empty.setTextColor(cc(255, DIM));
            empty.setPadding(0, dp(24), 0, dp(24));
            listBox.addView(empty);
        }
    }

    /** Compact, searchable snapshot of every saved site balance. */
    private void showBalanceOverview() {
        List<ConfigStore.Site> sites = store.load();
        int loaded = 0;
        for (ConfigStore.Site site : sites) {
            if (!store.getMeta(site.id, "bal").isEmpty()) loaded++;
        }

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(18), dp(6), dp(18), dp(4));
        TextView note = new TextView(this);
        note.setText(loaded + " / " + sites.size() + " 个站点已有余额 · 不同币种分别查看");
        note.setTextSize(12);
        note.setTextColor(cc(255, DIM));
        note.setPadding(dp(4), dp(2), dp(4), dp(10));
        content.addView(note);

        EditText query = field("搜索站点名称或网址", "");
        query.setContentDescription("搜索余额总览");
        query.setSingleLine(true);
        content.setFocusableInTouchMode(true);
        content.requestFocus();
        LinearLayout.LayoutParams queryParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        queryParams.setMargins(0, 0, 0, dp(8));
        content.addView(query, queryParams);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        LinearLayout rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(rows, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        int maxListHeight = Math.min(dp(560), Math.max(dp(240),
                getResources().getDisplayMetrics().heightPixels * 56 / 100));
        int listHeight = Math.max(dp(120), Math.min(maxListHeight, sites.size() * dp(82)));
        content.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, listHeight));

        Runnable updateRows = () -> {
            rows.removeAllViews();
            String term = query.getText().toString().trim().toLowerCase(java.util.Locale.ROOT);
            int shown = 0;
            for (ConfigStore.Site site : sites) {
                if (!(site.name + " " + site.baseUrl).toLowerCase(java.util.Locale.ROOT).contains(term)) continue;
                rows.addView(balanceOverviewRow(site));
                shown++;
            }
            if (shown == 0) {
                TextView empty = new TextView(this);
                empty.setText("没有符合条件的站点");
                empty.setTextSize(13);
                empty.setTextColor(cc(255, DIM));
                empty.setGravity(Gravity.CENTER);
                empty.setPadding(0, dp(28), 0, dp(28));
                rows.addView(empty);
            }
        };
        updateRows.run();
        query.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) { updateRows.run(); }
            public void afterTextChanged(android.text.Editable s) {}
        });

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("余额总览")
                .setView(content)
                .setNegativeButton("关闭", null)
                .setPositiveButton("刷新全部余额", (d, which) -> startBatch(false))
                .create();
        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(cc(255, ACC));
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(cc(255, DIM));
        });
        dialog.show();
    }

    /** Reorder the saved site list; its persisted order is also the home-screen display order. */
    private void showSiteOrderDialog() {
        List<ConfigStore.Site> ordered = store.load();
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(18), dp(6), dp(18), dp(4));

        TextView note = new TextView(this);
        note.setText("点 ↑ 或 ↓ 调整顺序，首页会按此顺序显示");
        note.setTextSize(12);
        note.setTextColor(cc(255, DIM));
        note.setPadding(dp(4), dp(2), dp(4), dp(10));
        content.addView(note);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        LinearLayout rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(rows, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        populateSiteOrderRows(rows, ordered);
        int maxHeight = Math.min(dp(520), Math.max(dp(200),
                getResources().getDisplayMetrics().heightPixels * 58 / 100));
        int listHeight = Math.max(dp(96), Math.min(maxHeight, ordered.size() * dp(70)));
        content.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, listHeight));

        new AlertDialog.Builder(this)
                .setTitle("调整站点顺序")
                .setView(content)
                .setPositiveButton("完成", null)
                .show();
    }

    private void populateSiteOrderRows(LinearLayout rows, List<ConfigStore.Site> ordered) {
        rows.removeAllViews();
        if (ordered.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("还没有站点");
            empty.setTextSize(13);
            empty.setTextColor(cc(255, DIM));
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, dp(28), 0, dp(28));
            rows.addView(empty);
            return;
        }
        for (int i = 0; i < ordered.size(); i++) {
            final int position = i;
            ConfigStore.Site site = ordered.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(10), dp(7), dp(6), dp(7));
            row.setBackground(background(CARD, 12, LINE));
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rowParams.setMargins(0, 0, 0, dp(7));
            row.setLayoutParams(rowParams);

            TextView number = new TextView(this);
            number.setText(position < 9 ? "0" + (position + 1) : String.valueOf(position + 1));
            number.setTextSize(12);
            number.setTypeface(null, android.graphics.Typeface.BOLD);
            number.setTextColor(cc(255, ACC));
            LinearLayout.LayoutParams numberParams = new LinearLayout.LayoutParams(dp(30),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            row.addView(number, numberParams);

            LinearLayout details = new LinearLayout(this);
            details.setOrientation(LinearLayout.VERTICAL);
            details.setLayoutParams(new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            TextView name = new TextView(this);
            name.setText(site.name);
            name.setTextSize(14);
            name.setTypeface(null, android.graphics.Typeface.BOLD);
            name.setTextColor(cc(255, TXT));
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            details.addView(name);
            TextView host = new TextView(this);
            host.setText(safeUrl(site.baseUrl));
            host.setTextSize(10);
            host.setTextColor(cc(255, DIM));
            host.setSingleLine(true);
            host.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
            details.addView(host);
            row.addView(details);

            Button up = btn("↑", 0x2A3B37);
            up.setContentDescription("上移站点 " + site.name);
            up.setTooltipText("上移");
            up.setEnabled(position > 0);
            up.setAlpha(position > 0 ? 1f : 0.42f);
            LinearLayout.LayoutParams arrowParams = new LinearLayout.LayoutParams(dp(42), dp(44));
            arrowParams.setMargins(dp(4), 0, 0, 0);
            up.setLayoutParams(arrowParams);
            up.setOnClickListener(v -> moveSiteOrder(ordered, position, -1, rows));
            row.addView(up);

            Button down = btn("↓", 0x2A3B37);
            down.setContentDescription("下移站点 " + site.name);
            down.setTooltipText("下移");
            down.setEnabled(position < ordered.size() - 1);
            down.setAlpha(position < ordered.size() - 1 ? 1f : 0.42f);
            LinearLayout.LayoutParams downParams = new LinearLayout.LayoutParams(dp(42), dp(44));
            downParams.setMargins(dp(4), 0, 0, 0);
            down.setLayoutParams(downParams);
            down.setOnClickListener(v -> moveSiteOrder(ordered, position, 1, rows));
            row.addView(down);
            rows.addView(row);
        }
    }

    private void moveSiteOrder(List<ConfigStore.Site> ordered, int position, int offset, LinearLayout rows) {
        int target = position + offset;
        if (target < 0 || target >= ordered.size()) return;
        java.util.Collections.swap(ordered, position, target);
        store.save(ordered);
        render();
        populateSiteOrderRows(rows, ordered);
    }

    private View balanceOverviewRow(ConfigStore.Site site) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(14), dp(11), dp(14), dp(10));
        row.setBackground(background(CARD, 12, LINE));
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowParams.setMargins(0, 0, 0, dp(8));
        row.setLayoutParams(rowParams);

        LinearLayout heading = new LinearLayout(this);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = new TextView(this);
        name.setText(site.name + (site.enabled ? "" : " · 已停用"));
        name.setTextSize(14);
        name.setTypeface(null, android.graphics.Typeface.BOLD);
        name.setTextColor(cc(255, TXT));
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        name.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        heading.addView(name);

        String balance = store.getMeta(site.id, "bal");
        TextView value = new TextView(this);
        value.setText(balance.isEmpty() ? "—" : balance);
        value.setTextSize(19);
        value.setTypeface(null, android.graphics.Typeface.BOLD);
        value.setTextColor(cc(255, balance.isEmpty() ? DIM : GREEN));
        value.setSingleLine(true);
        value.setEllipsize(android.text.TextUtils.TruncateAt.END);
        value.setMaxWidth(dp(145));
        heading.addView(value);
        row.addView(heading);

        TextView url = new TextView(this);
        url.setText(safeUrl(site.baseUrl));
        url.setTextSize(11);
        url.setTextColor(cc(255, DIM));
        url.setSingleLine(true);
        url.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        url.setPadding(0, dp(2), 0, dp(3));
        row.addView(url);

        String updated = store.getMeta(site.id, "balTime");
        String error = store.getMeta(site.id, "balErr");
        TextView meta = new TextView(this);
        meta.setText(!error.isEmpty() ? "读取失败 · " + error
                : !updated.isEmpty() ? "更新于 " + updated : "尚未读取余额");
        meta.setTextSize(11);
        meta.setTextColor(cc(255, error.isEmpty() ? DIM : RED));
        meta.setMaxLines(2);
        meta.setEllipsize(android.text.TextUtils.TruncateAt.END);
        row.addView(meta);
        return row;
    }

    private View card(ConfigStore.Site s) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(background(CARD, 14, LINE));
        c.setPadding(dp(16), dp(15), dp(16), dp(12));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.setMargins(0, 0, 0, dp(12));
        c.setLayoutParams(cp);

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = new TextView(this);
        name.setText((s.enabled ? "" : "[停用] ") + s.name);
        name.setTextSize(16);
        name.setTypeface(null, android.graphics.Typeface.BOLD);
        name.setTextColor(cc(255, TXT));
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        name.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        top.addView(name);
        String ss = store.getMeta(s.id, "st");
        TextView status = new TextView(this);
        String resultTime = store.getMeta(s.id, "stTime");
        String displayState = ss.replace("今日已签到", "已签到").replace("已点击", "已提交，待站点确认");
        status.setText(ss.isEmpty() ? (s.enabled ? "待操作" : "已停用")
                : displayState + (resultTime.isEmpty() ? "\n旧版状态 · 日期未知" : "\n" + resultTime));
        status.setTextSize(10);
        status.setTextColor(cc(255, statusColor(ss)));
        status.setMaxWidth(dp(170));
        status.setPadding(dp(9), dp(5), dp(9), dp(5));
        status.setBackground(background(statusFill(ss), 6, 0));
        android.widget.ImageButton menu = new android.widget.ImageButton(this);
        int moreIcon = getResources().getIdentifier("ic_menu_moreoverflow_material", "drawable", "android");
        menu.setImageResource(moreIcon == 0 ? android.R.drawable.ic_menu_manage : moreIcon);
        menu.setColorFilter(cc(255, DIM));
        menu.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        menu.setContentDescription(s.name + "更多操作");
        menu.setTooltipText("站点操作");
        top.addView(menu, new LinearLayout.LayoutParams(dp(48), dp(48)));
        menu.setOnClickListener(v -> {
            android.widget.PopupMenu popup = new android.widget.PopupMenu(this, menu);
            popup.getMenu().add("学习接口（录制）");
            popup.getMenu().add("编辑站点");
            popup.getMenu().add(s.enabled ? "停用站点" : "启用站点");
            popup.getMenu().add("删除站点");
            popup.setOnMenuItemClickListener(item -> {
                if (batchRunning) { toast("请等待批量任务完成"); return true; }
                String action = item.getTitle().toString();
                if (action.equals("学习接口（录制）")) startLearn(s);
                else if (action.equals("编辑站点")) editSite(s);
                else if (action.equals("删除站点")) confirmDelete(s);
                else {
                    List<ConfigStore.Site> all = store.load();
                    for (ConfigStore.Site site : all) if (site.id.equals(s.id)) site.enabled = !site.enabled;
                    store.save(all); render();
                }
                return true;
            });
            popup.show();
        });
        c.addView(top);

        TextView url = new TextView(this);
        url.setText(safeUrl(s.baseUrl));
        url.setTextSize(11);
        url.setTextColor(cc(255, DIM));
        url.setSingleLine(true);
        url.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        url.setPadding(0, dp(3), 0, dp(10));
        c.addView(url);

        // 学习成果：显示真实接口，用户一眼能确认学对了没
        String learnedLine = learnedSummary(s);
        if (!learnedLine.isEmpty()) {
            TextView lv = new TextView(this);
            lv.setText(learnedLine);
            lv.setTextSize(10);
            lv.setTextColor(cc(255, ACC));
            lv.setPadding(0, 0, 0, dp(9));
            lv.setTag("learned_" + s.id);
            c.addView(lv);
        }

        LinearLayout balanceRow = new LinearLayout(this);
        balanceRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView balanceLabel = new TextView(this);
        balanceLabel.setText("账户余额");
        balanceLabel.setTextSize(12);
        balanceLabel.setTextColor(cc(255, DIM));
        balanceRow.addView(balanceLabel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView bal = new TextView(this);
        String sb = store.getMeta(s.id, "bal");
        bal.setText(sb.isEmpty() ? "—" : sb);
        bal.setTextSize(23);
        bal.setTypeface(null, android.graphics.Typeface.BOLD);
        bal.setTextColor(cc(255, GREEN));
        bal.setTag("bal_" + s.id);
        balanceRow.addView(bal);
        c.addView(balanceRow);
        String updated = store.getMeta(s.id, "balTime");
        TextView time = new TextView(this);
        time.setText(!sb.isEmpty() && !updated.isEmpty() ? "余额更新于 " + updated : "上次读取的余额");
        time.setTextSize(11);
        time.setTextColor(cc(255, DIM));
        time.setPadding(0, dp(5), 0, dp(8));
        time.setVisibility(sb.isEmpty() ? View.GONE : View.VISIBLE);
        time.setTag("balTime_" + s.id);
        c.addView(time);
        // 余额读取失败单独提示，不再占用签到状态位
        String balErr = store.getMeta(s.id, "balErr");
        TextView balErrView = new TextView(this);
        balErrView.setText(balErr);
        balErrView.setTextSize(11);
        balErrView.setTextColor(cc(255, RED));
        balErrView.setPadding(0, 0, 0, dp(6));
        balErrView.setVisibility(balErr.isEmpty() ? View.GONE : View.VISIBLE);
        balErrView.setTag("balErr_" + s.id);
        c.addView(balErrView);
        c.addView(status);
        status.setTag("st_" + s.id);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(12), 0, 0);
        Button bLogin = btn("登录", 0x2A3B37);
        Button bSign = btn("签到", 0x236E5B);
        Button bBal = btn("查余额", 0x2A3B37);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        p.setMargins(0, 0, dp(6), 0);
        bLogin.setLayoutParams(p);
        bSign.setLayoutParams(p);
        bBal.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.addView(bLogin);
        row.addView(bSign);
        row.addView(bBal);
        c.addView(row);

        bLogin.setOnClickListener(v -> openWeb(s, "login"));
        bSign.setOnClickListener(v -> openWeb(s, "checkin"));
        bBal.setOnClickListener(v -> openWeb(s, "balance"));
        return c;
    }

    private ConfigStore.Site pendingSite;

    private void openWeb(ConfigStore.Site s, String mode) {
        if (batchRunning) { toast("请等待批量任务完成"); return; }
        pendingSite = s;
        String url;
        if (mode.equals("checkin")) url = s.checkinUrl == null || s.checkinUrl.isEmpty() ? s.consoleUrl : s.checkinUrl;
        else if (mode.equals("balance")) url = s.consoleUrl == null || s.consoleUrl.isEmpty() ? s.baseUrl : s.consoleUrl;
        else url = s.baseUrl;
        android.content.Intent i = new android.content.Intent(this, WebActivity.class);
        i.putExtra("name", s.name);
        i.putExtra("url", url);
        i.putExtra("mode", mode);
        i.putExtra("checkinApi", s.checkinPath());
        i.putExtra("checkinSpec", s.checkinSpec == null ? "" : s.checkinSpec);
        i.putExtra("balanceSpec", s.balanceSpec == null ? "" : s.balanceSpec);
        startActivityForResult(i, REQ_WEB);
    }

    /** 学习模式：打开站点页，用户手动操作一次，我们录制真实接口 */
    private void startLearn(ConfigStore.Site s) {
        if (batchRunning) { toast("请等待批量任务完成"); return; }
        pendingSite = s;
        String url = s.checkinUrl == null || s.checkinUrl.isEmpty()
                ? (s.consoleUrl == null || s.consoleUrl.isEmpty() ? s.baseUrl : s.consoleUrl)
                : s.checkinUrl;
        android.content.Intent i = new android.content.Intent(this, WebActivity.class);
        i.putExtra("name", s.name);
        i.putExtra("url", url);
        i.putExtra("mode", "learn");
        startActivityForResult(i, REQ_WEB);
    }

    @Override
    protected void onActivityResult(int req, int res, android.content.Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) {
            if (req == REQ_WEB && res == RESULT_OK && pendingSite != null) handleWebResult(data);
            return;
        }
        if (req == REQ_EXPORT) {
            writeBackup(data.getData());
            return;
        }
        if (req == REQ_IMPORT) {
            readBackup(data.getData());
            return;
        }
        if (req == REQ_WEB && pendingSite != null) {
            handleWebResult(data);
        }
    }

    private void handleWebResult(android.content.Intent data) {
        if (data == null || pendingSite == null) return;
            String result = data.getStringExtra("result");
            String mode = data.getStringExtra("mode");
            if (result == null) return;
            if ("learn".equals(mode)) { applyLearn(result); return; }
            String balText = null, statusText = null, balErrText = null;
            try {
                org.json.JSONObject o = new org.json.JSONObject(result);
                if ("balance".equals(mode)) {
                    String b = o.optString("bal", "null");
                    if (!b.isEmpty() && !"null".equals(b) && !"undefined".equals(b)) {
                        balText = b.startsWith("$") || b.startsWith("¥") ? b : ("$" + b);
                    } else {
                        // 余额失败不再写进签到状态位，避免把「签到：已签到」顶掉
                        balErrText = "未读到余额（可能未登录或页面结构不同）";
                    }
                } else if ("checkin".equals(mode)) {
                    String r = o.optString("res", "");
                    if ("已点击".equals(r)) statusText = "签到：已提交，待站点确认";
                    else if ("已签到".equals(r)) statusText = "签到：今日已签到";
                    else if (r.contains("未找到")) statusText = "签到：未找到签到功能";
                    else statusText = "签到：" + (r.isEmpty() ? o.optString("txt", "") : r);
                }
            } catch (Exception e) {
                statusText = "结果：" + result;
            }
            final String b = balText, st = statusText, be = balErrText;
            // 持久化余额/状态，重开应用仍可见
            String balanceTime = b == null ? null : now();
            if (b != null) { store.setMeta(pendingSite.id, "bal", b); store.setMeta(pendingSite.id, "balTime", balanceTime); }
            if (b != null || be != null) store.setMeta(pendingSite.id, "balErr", be == null ? "" : be);
            if (st != null) store.setMeta(pendingSite.id, "st", st);
            mainPost(() -> {
                View cardV = findCardByTag(pendingSite.id);
                if (cardV != null) {
                    if (b != null) {
                        TextView bal = cardV.findViewWithTag("bal_" + pendingSite.id);
                        if (bal != null) bal.setText(b);
                        TextView balanceTimeView = cardV.findViewWithTag("balTime_" + pendingSite.id);
                        if (balanceTimeView != null) {
                            balanceTimeView.setText("余额更新于 " + balanceTime);
                            balanceTimeView.setVisibility(View.VISIBLE);
                        }
                    }
                    TextView balErrView = cardV.findViewWithTag("balErr_" + pendingSite.id);
                    if (balErrView != null) {
                        balErrView.setText(be == null ? "" : be);
                        balErrView.setVisibility(be == null || be.isEmpty() ? View.GONE : View.VISIBLE);
                    }
                    TextView status = cardV.findViewWithTag("st_" + pendingSite.id);
                    if (status != null && st != null) {
                        status.setText(st);
                        status.setTextColor(cc(255, statusColor(st)));
                    }
                }
                render();
                if (st != null) toast(st);
                else if (be != null) toast(be);
            });
    }

    /**
     * 学习结果落库：把录到的签到/余额接口写进站点配置。
     * 之后签到走 apiCallEx（按学到的 method/path/鉴权头），余额探测链也优先用学到的接口，
     * 两者都不再依赖页面文案匹配。
     */
    private void applyLearn(String raw) {
        int recorded = 0;
        org.json.JSONObject ci = null, ba = null;
        try {
            org.json.JSONObject o = new org.json.JSONObject(raw);
            recorded = o.optInt("n", 0);
            ci = o.optJSONObject("checkin");
            ba = o.optJSONObject("balance");
        } catch (Exception e) {
            toast("学习结果解析失败");
            return;
        }
        if (ci == null && ba == null) {
            toast(recorded == 0
                    ? "没录到任何请求：确认页面已加载后再操作一次"
                    : "录到 " + recorded + " 个请求，但没识别出签到/余额接口");
            return;
        }
        List<ConfigStore.Site> sites = store.load();
        ConfigStore.Site target = null;
        for (ConfigStore.Site s : sites) if (s.id != null && s.id.equals(pendingSite.id)) { target = s; break; }
        if (target == null) return;

        StringBuilder msg = new StringBuilder();
        if (ci != null) {
            target.checkinSpec = ci.toString();
            String p = ci.optString("p", "");
            if (target.checkinApi == null || target.checkinApi.isEmpty()) target.checkinApi = p;
            msg.append("签到  ").append(ci.optString("m", "POST")).append(" ").append(p)
               .append(authSummary(ci));
        }
        if (ba != null) {
            target.balanceSpec = ba.toString();
            if (msg.length() > 0) msg.append("\n");
            msg.append("余额  ").append(ba.optString("m", "GET")).append(" ").append(ba.optString("p", ""))
               .append(authSummary(ba));
        }
        if (ci == null) msg.append("\n（本次没录到签到接口，签到仍按页面文案走）");
        if (ba == null) msg.append("\n（本次没录到余额接口，余额仍按探测链走）");
        store.save(sites);
        render();
        new AlertDialog.Builder(this)
            .setTitle("已学会该站接口")
            .setMessage(msg.toString()
                + "\n\n之后「签到」「查余额」直接用这两个接口，不再依赖页面文案和按钮文字。")
            .setPositiveButton("好", null)
            .show();
    }

    /** 把学到的鉴权头写成一句人话，方便确认学对了 */
    private String authSummary(org.json.JSONObject spec) {
        org.json.JSONArray hdr = spec.optJSONArray("hdr");
        if (hdr == null || hdr.length() == 0) return "（无自定义头）";
        StringBuilder sb = new StringBuilder("  头: ");
        for (int i = 0; i < hdr.length(); i++) {
            org.json.JSONObject h = hdr.optJSONObject(i);
            if (h == null) continue;
            if (i > 0) sb.append(", ");
            String kind = h.optString("k", "");
            sb.append(h.optString("n", ""));
            if ("bearer".equals(kind)) sb.append("(Bearer←").append(h.optString("s", "自动")).append(")");
            else if ("uid".equals(kind)) sb.append("(用户ID)");
            else if ("store".equals(kind)) sb.append("(←").append(h.optString("s", "")).append(")");
        }
        return sb.toString();
    }

    private void showBackupMenu() {
        new AlertDialog.Builder(this)
            .setTitle("站点备份（不含登录状态）")
            .setItems(new String[]{"导出 JSON 备份", "从 JSON 备份恢复"}, (dialog, which) -> {
                if (which == 0) {
                    String stamp = new java.text.SimpleDateFormat("yyyyMMdd-HHmm",
                            java.util.Locale.getDefault()).format(new java.util.Date());
                    android.content.Intent intent = new android.content.Intent(android.content.Intent.ACTION_CREATE_DOCUMENT);
                    intent.addCategory(android.content.Intent.CATEGORY_OPENABLE);
                    intent.setType("application/json");
                    intent.putExtra(android.content.Intent.EXTRA_TITLE, "shuqian-backup-" + stamp + ".json");
                    startActivityForResult(intent, REQ_EXPORT);
                } else {
                    android.content.Intent intent = new android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT);
                    intent.addCategory(android.content.Intent.CATEGORY_OPENABLE);
                    intent.setType("application/json");
                    startActivityForResult(intent, REQ_IMPORT);
                }
            })
            .setNegativeButton("取消", null)
            .show();
    }

    private org.json.JSONObject buildBackup() throws org.json.JSONException {
        org.json.JSONObject backup = new org.json.JSONObject();
        org.json.JSONArray sites = new org.json.JSONArray();
        org.json.JSONObject metadata = new org.json.JSONObject();
        for (ConfigStore.Site site : store.load()) {
            org.json.JSONObject saved = site.toJson();
            saved.remove("apiKey");
            sites.put(saved);
            org.json.JSONObject item = new org.json.JSONObject();
            item.put("balance", store.getMeta(site.id, "bal"));
            item.put("status", store.getMeta(site.id, "st"));
            item.put("balanceTime", store.getMeta(site.id, "balTime"));
            item.put("statusTime", store.getMeta(site.id, "stTime"));
            metadata.put(site.id, item);
        }
        backup.put("format", "shuqian-backup");
        backup.put("version", 1);
        backup.put("exportedAt", now());
        backup.put("sites", sites);
        backup.put("metadata", metadata);
        return backup;
    }

    private void writeBackup(android.net.Uri uri) {
        try (java.io.OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
            if (out == null) throw new java.io.IOException("无法创建备份文件");
            out.write(buildBackup().toString(2).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            toast("备份已导出");
        } catch (Exception e) {
            toast("导出失败：" + e.getMessage());
        }
    }

    private void readBackup(android.net.Uri uri) {
        try (java.io.InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) throw new java.io.IOException("无法读取备份文件");
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int count;
            while ((count = in.read(buffer)) != -1) {
                if (bytes.size() + count > 1024 * 1024) throw new java.io.IOException("备份文件超过 1 MB");
                bytes.write(buffer, 0, count);
            }
            org.json.JSONObject backup = new org.json.JSONObject(
                    bytes.toString(java.nio.charset.StandardCharsets.UTF_8.name()));
            if (!"shuqian-backup".equals(backup.optString("format")) || backup.optInt("version") != 1) {
                throw new org.json.JSONException("不支持的备份格式");
            }
            org.json.JSONArray array = backup.getJSONArray("sites");
            if (array.length() > 100) throw new org.json.JSONException("站点数量超出限制");
            java.util.ArrayList<ConfigStore.Site> restored = new java.util.ArrayList<>();
            java.util.HashSet<String> ids = new java.util.HashSet<>();
            for (int i = 0; i < array.length(); i++) {
                ConfigStore.Site site = ConfigStore.Site.fromJson(array.getJSONObject(i));
                if (site.id.trim().isEmpty() || site.name.trim().isEmpty()
                        || !validUrl(site.baseUrl) || !validUrl(site.consoleUrl) || !validUrl(site.checkinUrl)
                        || !validCheckinApi(site.checkinApi == null ? "" : site.checkinApi)
                        || !ids.add(site.id)) {
                    throw new org.json.JSONException("站点配置无效或 ID 重复");
                }
                restored.add(site);
            }
            org.json.JSONObject metadata = backup.optJSONObject("metadata");
            if (metadata == null) metadata = new org.json.JSONObject();
            showRestoreConfirmation(restored, metadata);
        } catch (Exception e) {
            toast("备份读取失败：" + e.getMessage());
        }
    }

    private void showRestoreConfirmation(List<ConfigStore.Site> sites, org.json.JSONObject metadata) {
        new AlertDialog.Builder(this)
            .setTitle("恢复备份？")
            .setMessage("将用备份中的 " + sites.size() + " 个站点替换当前站点列表，并恢复其中保存的余额和状态。")
            .setPositiveButton("恢复", (dialog, which) -> {
                if (batchRunning) { toast("请等待批量任务完成后恢复"); return; }
                store.save(sites);
                for (ConfigStore.Site site : sites) {
                    org.json.JSONObject item = metadata.optJSONObject(site.id);
                    if (item != null) {
                        store.setMeta(site.id, "bal", item.optString("balance", ""));
                        store.setMeta(site.id, "st", item.optString("status", ""));
                        store.setMeta(site.id, "balTime", item.optString("balanceTime", ""));
                        store.setMeta(site.id, "stTime", item.optString("statusTime", ""));
                    } else {
                        store.setMeta(site.id, "bal", "");
                        store.setMeta(site.id, "st", "");
                        store.setMeta(site.id, "balTime", "");
                        store.setMeta(site.id, "stTime", "");
                    }
                }
                render();
                toast("备份已恢复");
            })
            .setNegativeButton("取消", null)
            .show();
    }

    private void mainPost(Runnable r) { runOnUiThread(r); }

    private View findCardByTag(String id) {
        for (int i = 0; i < listBox.getChildCount(); i++) {
            View v = listBox.getChildAt(i);
            if (v.findViewWithTag("bal_" + id) != null) return v;
        }
        return null;
    }

    private void editSite(ConfigStore.Site existing) {
        if (batchRunning) { toast("请等待批量任务完成"); return; }
        LinearLayout f = new LinearLayout(this);
        f.setOrientation(LinearLayout.VERTICAL);
        f.setPadding(dp(20), dp(10), dp(20), dp(10));
        EditText eName = field("站点名称", existing == null ? "" : existing.name);
        EditText eUrl = field("Base URL (https://xxx.com)", existing == null ? "" : existing.baseUrl);
        EditText eConsole = field("余额页 URL", existing == null ? "" : existing.consoleUrl);
        EditText eCheckin = field("签到页 URL", existing == null ? "" : existing.checkinUrl);
        EditText eCheckinApi = field("签到 API 路径（留空则按引擎默认，如 /api/user/checkin）",
                existing == null ? "" : existing.checkinApi);
        f.addView(eName); f.addView(eUrl); f.addView(eConsole); f.addView(eCheckin); f.addView(eCheckinApi);

        // 引擎类型：决定默认走哪套接口与鉴权方式
        TextView engineLabel = new TextView(this);
        engineLabel.setText("站点引擎");
        engineLabel.setTextSize(12);
        engineLabel.setTextColor(cc(255, DIM));
        engineLabel.setPadding(0, dp(10), 0, 0);
        f.addView(engineLabel);
        android.widget.Spinner engineSpinner = new android.widget.Spinner(this);
        android.widget.ArrayAdapter<String> engineAdapter = new android.widget.ArrayAdapter<>(this,
                android.R.layout.simple_spinner_dropdown_item, ConfigStore.ENGINE_LABELS);
        engineSpinner.setAdapter(engineAdapter);
        int engineIdx = 0;
        if (existing != null) {
            for (int i = 0; i < ConfigStore.ENGINES.length; i++) {
                if (ConfigStore.ENGINES[i].equals(existing.engine)) { engineIdx = i; break; }
            }
        }
        engineSpinner.setSelection(engineIdx);
        engineSpinner.setContentDescription("站点引擎");
        f.addView(engineSpinner);

        // 切引擎时给出该家族的默认端点，省得用户去猜；只在输入框为空时自动填，不覆盖手填
        engineSpinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> parent, android.view.View view, int position, long id) {
                String eng = ConfigStore.ENGINES[Math.max(0, Math.min(position, ConfigStore.ENGINES.length - 1))];
                String def = ConfigStore.engineDefaultCheckinApi(eng);
                if (eCheckinApi.getText().toString().trim().isEmpty() && !def.isEmpty()) {
                    eCheckinApi.setText(def);
                }
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) {}
        });

        android.widget.CheckBox enabled = new android.widget.CheckBox(this);
        enabled.setText("参与批量刷新和签到");
        enabled.setTextColor(cc(255, TXT));
        enabled.setChecked(existing == null || existing.enabled);
        f.addView(enabled);

        AlertDialog editor = new AlertDialog.Builder(this)
            .setTitle(existing == null ? "添加站点" : "编辑站点")
            .setView(new ScrollView(this) {{ addView(f); }})
            .setPositiveButton("保存", null)
            .setNegativeButton("取消", null).create();
        editor.setOnShowListener(dialog -> editor.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String name = eName.getText().toString().trim();
                String burl = eUrl.getText().toString().trim();
                String con = eConsole.getText().toString().trim();
                String chk = eCheckin.getText().toString().trim();
                String chkApi = eCheckinApi.getText().toString().trim();
                if (name.isEmpty() || burl.isEmpty()) { toast("名称和 URL 必填"); return; }
                if (!validUrl(burl) || (!con.isEmpty() && !validUrl(con)) || (!chk.isEmpty() && !validUrl(chk))) {
                    toast("请填写有效的 HTTP 或 HTTPS 地址");
                    return;
                }
                if (!validCheckinApi(chkApi)) {
                    toast("签到 API 需填写同站点的 /api/ 路径");
                    return;
                }
                if (con.isEmpty()) con = burl.endsWith("/") ? burl + "console" : burl + "/console";
                if (chk.isEmpty()) chk = con;
                String engine = ConfigStore.ENGINES[Math.max(0,
                        Math.min(engineSpinner.getSelectedItemPosition(), ConfigStore.ENGINES.length - 1))];
                List<ConfigStore.Site> sites = store.load();
                if (existing == null) {
                    ConfigStore.Site added = new ConfigStore.Site(ConfigStore.newId(), name, burl, con, chk, "", true);
                    added.enabled = enabled.isChecked();
                    added.checkinApi = chkApi;
                    added.engine = engine;
                    sites.add(added);
                } else {
                    ConfigStore.Site target = null;
                    for (ConfigStore.Site s : sites) if (s.id != null && s.id.equals(existing.id)) { target = s; break; }
                    if (target == null) target = existing;
                    target.name = name; target.baseUrl = burl; target.consoleUrl = con; target.checkinUrl = chk;
                    target.enabled = enabled.isChecked();
                    target.checkinApi = chkApi;
                    target.engine = engine;
                }
                store.save(sites); render(); toast("已保存");
                editor.dismiss();
            }));
        editor.show();
    }

    private EditText field(String hint, String val) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(val);
        e.setTextSize(14);
        e.setTextColor(cc(255, TXT));
        e.setSingleLine(true);
        return e;
    }

    // ===== 隐藏 WebView 批量刷新/签到 =====
    private void ensureHiddenWeb() {
        if (hiddenWeb != null) return;
        hiddenWeb = new android.webkit.WebView(this);
        hiddenWeb.setAlpha(0f);
        hiddenWeb.setClickable(false);
        hiddenWeb.setFocusable(false);
        hiddenWeb.setWebViewClient(new android.webkit.WebViewClient());
        android.webkit.WebSettings ws = hiddenWeb.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setUserAgentString(ws.getUserAgentString() + " ShuQian/1.2");
        android.webkit.CookieManager.getInstance().setAcceptCookie(true);
        android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(hiddenWeb, true);
    }

    private void startBatch(boolean doCheckin) {
        if (batchRunning) {
            toast("批量任务正在进行");
            return;
        }
        batchSites = new java.util.ArrayList<>();
        for (ConfigStore.Site site : store.load()) {
            if (site.enabled) batchSites.add(site);
        }
        if (batchSites.isEmpty()) {
            toast("没有启用的站点");
            return;
        }
        batchRunning = true;
        batchIdx = 0;
        batchCheckin = doCheckin;
        ensureHiddenWeb();
        toast(doCheckin ? "开始一键签到…" : "开始刷新全部余额…");
        tvLast.setText((doCheckin ? "一键签到" : "刷新余额") + " 进行中… 0/" + batchSites.size());
        nextBatch();
    }

    private void nextBatch() {
        if (destroyed) return;
        if (batchSites == null || batchIdx >= batchSites.size()) {
            tvLast.setText("批量完成 " + now());
            batchRunning = false;
            batchSites = null;
            render();
            toast("批量完成");
            return;
        }
        final ConfigStore.Site s = batchSites.get(batchIdx);
        final String mode = batchCheckin ? "checkin" : "balance";
        String pageUrl = pageUrlOf(s, mode);
        tvLast.setText((batchCheckin ? "签到" : "读余额") + " " + (batchIdx + 1) + "/" + batchSites.size() + " · " + s.name);
        // 加载页面
        hiddenWeb.evaluateJavascript("window.__b=undefined", null);
        hiddenWeb.loadUrl(pageUrl);
        // 等页面渲染后注入（SPA 需要更久）
        bh.postDelayed(() -> runBatchJs(s, mode), 4500);
    }

    private String pageUrlOf(ConfigStore.Site s, String mode) {
        if ("checkin".equals(mode)) {
            return s.checkinUrl == null || s.checkinUrl.isEmpty() ? s.consoleUrl : s.checkinUrl;
        }
        return s.consoleUrl == null || s.consoleUrl.isEmpty() ? s.baseUrl : s.consoleUrl;
    }

    private int batchRetry = 0;
    private long batchProbeStart = 0;

    private void runBatchJs(ConfigStore.Site s, String mode) {
        if (destroyed || !batchRunning) return;
        if (mode.equals("balance")) {
            hiddenWeb.evaluateJavascript(CheckinScripts.readBalance("__b", s.balancePath(), s.balanceQuery()), null);
            bh.postDelayed(() -> readBatchJs(s, mode), 1500);
            return;
        }
        if (s.checkinSpec != null && !s.checkinSpec.isEmpty()) {
            // 学习过的站：按真实接口+鉴权头打，最可靠
            hiddenWeb.evaluateJavascript(CheckinScripts.apiCallEx("__b", s.checkinSpec, pageUrlOf(s, mode)), null);
            bh.postDelayed(() -> readBatchJs(s, mode), 1500);
        } else {
            // 学习结果 > 手工填的 checkinApi > 引擎默认端点
            String path = s.checkinPath();
            if (!path.isEmpty()) {
                hiddenWeb.evaluateJavascript(CheckinScripts.apiPost("__b", path, pageUrlOf(s, mode)), null);
                bh.postDelayed(() -> readBatchJs(s, mode), 1500);
            } else {
                startBatchProbe(s);
            }
        }
    }

    /** 签到入口可能还没渲染出来（SPA），先轮询探测再点击 */
    private void startBatchProbe(ConfigStore.Site s) {
        if (destroyed || !batchRunning) return;
        batchProbeStart = android.os.SystemClock.elapsedRealtime();
        hiddenWeb.evaluateJavascript("window.__bp=undefined", null);
        hiddenWeb.evaluateJavascript(CheckinScripts.domProbe("__bp"), null);
        bh.postDelayed(() -> pollBatchProbe(s), 800);
    }

    private void pollBatchProbe(ConfigStore.Site s) {
        if (destroyed || !batchRunning) return;
        hiddenWeb.evaluateJavascript("window.__bp||''", value -> {
            if (destroyed || !batchRunning) return;
            String v = decode(value);
            String probe = "";
            try { probe = new org.json.JSONObject(v == null ? "{}" : v).optString("probe", ""); } catch (Exception ignored) {}
            if ("signed".equals(probe)) {
                store.setMeta(s.id, "st", "签到：今日已签到");
                finishBatchSite();
            } else if ("ready".equals(probe)) {
                hiddenWeb.evaluateJavascript(CheckinScripts.domCheckin("__b"), null);
                bh.postDelayed(() -> readBatchJs(s, "checkin"), 1500);
            } else if (android.os.SystemClock.elapsedRealtime() - batchProbeStart < 15000) {
                hiddenWeb.evaluateJavascript(CheckinScripts.domProbe("__bp"), null);
                bh.postDelayed(() -> pollBatchProbe(s), 800);
            } else {
                store.setMeta(s.id, "st", "签到：未找到签到功能");
                finishBatchSite();
            }
        });
    }

    private void finishBatchSite() {
        batchRetry = 0;
        batchIdx++;
        bh.postDelayed(() -> nextBatch(), 500);
    }

    private String decode(String value) {
        String v = value == null ? "" : value;
        try {
            Object decoded = new org.json.JSONTokener(v).nextValue();
            if (decoded instanceof String) return (String) decoded;
        } catch (Exception ignored) {}
        return v;
    }

    private void readBatchJs(ConfigStore.Site s, String mode) {
        if (destroyed || !batchRunning) return;
        hiddenWeb.evaluateJavascript("window.__b||''", new android.webkit.ValueCallback<String>() {
            @Override
            public void onReceiveValue(String value) {
                if (destroyed || !batchRunning) return;
                String v = decode(value);
                boolean gotBal = v.contains("\"bal\":\"") && !v.contains("\"bal\":null")
                        && !v.contains("\"bal\":\"null\"") && !v.contains("\"bal\":\"undefined\"");
                boolean gotRes = v.contains("\"res\":");
                if (gotBal || gotRes) {
                    try {
                        org.json.JSONObject o = new org.json.JSONObject(v);
                        if (gotBal && "balance".equals(mode)) {
                            String b = o.optString("bal", "");
                            if (!b.isEmpty() && !"null".equals(b) && !"undefined".equals(b)) {
                                store.setMeta(s.id, "bal", b);
                                store.setMeta(s.id, "balTime", now());
                                store.setMeta(s.id, "balErr", "");
                            } else {
                                store.setMeta(s.id, "balErr", "未读到余额（可能未登录或页面结构不同）");
                            }
                        }
                        if (gotRes && "checkin".equals(mode)) {
                            String result = o.optString("res", "");
                            boolean httpAuthIssue = result.contains("HTTP 401") || result.contains("HTTP 403")
                                    || result.contains("HTTP 404") || result.contains("HTTP 405");
                            if (httpAuthIssue) {
                                // 配的 API 路径不对 → 回退 DOM 探测
                                startBatchProbe(s);
                                return;
                            }
                            if ("已点击".equals(result)) {
                                store.setMeta(s.id, "st", "签到：已提交，待站点确认");
                            } else if ("已签到".equals(result)) {
                                store.setMeta(s.id, "st", "签到：今日已签到");
                            } else if (result.contains("未找到")) {
                                store.setMeta(s.id, "st", "签到：未找到签到功能");
                            } else if (result.startsWith("失败：")) {
                                store.setMeta(s.id, "st", "签到" + result);
                            } else {
                                store.setMeta(s.id, "st", "签到：" + result);
                            }
                        }
                    } catch (Exception ignored) {}
                    batchIdx++; batchRetry = 0;
                    bh.postDelayed(() -> nextBatch(), 500);
                } else if ("checkin".equals(mode) && batchRetry < 8) {
                    batchRetry++;
                    bh.postDelayed(() -> readBatchJs(s, mode), 1500);
                } else if ("balance".equals(mode) && batchRetry < 2) {
                    batchRetry++;
                    bh.postDelayed(() -> runBatchJs(s, mode), 2000);
                } else {
                    if ("balance".equals(mode)) store.setMeta(s.id, "balErr", "未读到余额（可能未登录或页面结构不同）");
                    else store.setMeta(s.id, "st", "失败：未读取到结果");
                    batchRetry = 0; batchIdx++;
                    bh.postDelayed(() -> nextBatch(), 200);
                }
            }
        });
    }

    private String now() { return new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault()).format(new java.util.Date()); }

    private void confirmDelete(ConfigStore.Site s) {
        new AlertDialog.Builder(this)
            .setTitle("删除 " + s.name + "?")
            .setPositiveButton("删除", (d, w) -> {
                List<ConfigStore.Site> sites = store.load();
                sites.removeIf(x -> x.id.equals(s.id));
                store.save(sites); render(); toast("已删除");
            })
            .setNegativeButton("取消", null).show();
    }

    private boolean validUrl(String value) {
        android.net.Uri uri = android.net.Uri.parse(value);
        String scheme = uri.getScheme();
        return uri.getHost() != null && ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme));
    }

    /** 允许 /api/... 这类标准路径，也允许学习到的非 /api/ 前缀路径 */
    private boolean validCheckinApi(String value) {
        return value.isEmpty() || (value.startsWith("/") && !value.contains("//")
                && value.matches("/[A-Za-z0-9_/\\-.]+"));
    }

    private void toast(String m) { Toast.makeText(this, m, Toast.LENGTH_SHORT).show(); }
    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }
    private String safeUrl(String u) { return u == null ? "" : u.replace("https://", "").replace("http://", ""); }

    /** 卡片上的一行"接口"摘要；返回空串表示只能走页面文案 */
    private String learnedSummary(ConfigStore.Site s) {
        StringBuilder sb = new StringBuilder();
        String eng = ConfigStore.engineLabel(s.engine);
        if (s.checkinSpec != null && !s.checkinSpec.isEmpty()) {
            try {
                org.json.JSONObject o = new org.json.JSONObject(s.checkinSpec);
                sb.append("已学 ").append(o.optString("m", "POST")).append(" ").append(o.optString("p", ""));
            } catch (Exception ignored) {}
        } else if (s.checkinApi != null && !s.checkinApi.isEmpty()) {
            sb.append("接口 POST ").append(s.checkinApi);
        } else {
            String d = ConfigStore.engineDefaultCheckinApi(s.engine);
            if (!d.isEmpty()) sb.append("接口 POST ").append(d).append("（").append(eng).append("默认）");
        }
        if (s.balanceSpec != null && !s.balanceSpec.isEmpty()) {
            try {
                org.json.JSONObject o = new org.json.JSONObject(s.balanceSpec);
                if (sb.length() > 0) sb.append("  ·  ");
                sb.append("余额 ").append(o.optString("m", "GET")).append(" ").append(o.optString("p", ""));
            } catch (Exception ignored) {}
        }
        return sb.toString();
    }
    private int statusColor(String status) {
        if (status == null || status.isEmpty() || status.contains("确认") || status.contains("已点击")) return AMBER;
        if (status.contains("失败") || status.contains("未读") || status.contains("未找到")) return RED;
        return GREEN;
    }

    private int statusFill(String status) {
        if (status == null || status.isEmpty() || status.contains("确认") || status.contains("已点击")) return 0x493B2B;
        if (status.contains("失败") || status.contains("未读") || status.contains("未找到")) return 0x4B302D;
        return 0x254A3D;
    }

    private android.graphics.drawable.GradientDrawable background(int color, int radius, int stroke) {
        android.graphics.drawable.GradientDrawable drawable = new android.graphics.drawable.GradientDrawable();
        drawable.setColor(cc(255, color));
        drawable.setCornerRadius(dp(radius));
        if (stroke != 0) drawable.setStroke(dp(1), cc(255, stroke));
        return drawable;
    }

    private boolean needsAttention(String status) {
        return status.isEmpty() || status.contains("失败") || status.contains("未读")
                || status.contains("未找到") || status.contains("确认") || status.contains("已点击");
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        if (pendingSite != null) state.putString("pendingSiteId", pendingSite.id);
        super.onSaveInstanceState(state);
    }

    @Override protected void onDestroy() {
        destroyed = true;
        bh.removeCallbacksAndMessages(null);
        if (hiddenWeb != null) { hiddenWeb.stopLoading(); hiddenWeb.destroy(); hiddenWeb = null; }
        super.onDestroy();
    }
}
