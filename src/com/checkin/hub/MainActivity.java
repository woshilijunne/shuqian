package com.checkin.hub;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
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
    SqUi ui;
    private Dashboard dashboard;
    private TextView tvLast;
    private android.webkit.WebView hiddenWeb;   // 后台批量刷新用
    private java.util.List<ConfigStore.Site> batchSites;
    private int batchIdx;
    private boolean batchCheckin;
    private boolean batchRunning;
    private boolean destroyed;
    private final android.os.Handler bh = new android.os.Handler(android.os.Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        store = new ConfigStore(this);
        store.migrate();
        if (savedInstanceState != null) {
            String pendingId = savedInstanceState.getString("pendingSiteId", "");
            for (ConfigStore.Site site : store.load()) if (site.id.equals(pendingId)) pendingSite = site;
        }

        ui = new SqUi(this);
        ui.applyBars(getWindow());
        LinearLayout root = ui.column();
        root.setBackgroundColor(ui.bg);
        tvLast = ui.text("", 13, ui.onTone, true);
        tvLast.setSingleLine(true);
        tvLast.setEllipsize(android.text.TextUtils.TruncateAt.END);
        tvLast.setPadding(dp(18), dp(8), dp(18), dp(8));
        tvLast.setBackgroundColor(ui.tone);
        tvLast.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        tvLast.setVisibility(View.GONE);
        dashboard = new Dashboard(this, store, tvLast, savedInstanceState);
        root.addView(dashboard, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);

        ensureHiddenWeb();
        // 隐藏 WebView 必须拿到真实视口：1dp×1dp 会触发移动端媒体查询、把响应式布局压塌，
        // 依赖 IntersectionObserver 懒渲染的签到卡片也永远不出现（批量签到失败的隐形原因）。
        // 用一个 0×0 的容器把它裁掉：父容器不占版面，子 View 仍按 360×640 正常布局。
        android.widget.FrameLayout webHolder = new android.widget.FrameLayout(this);
        webHolder.setClipChildren(true);
        webHolder.setLayoutParams(new LinearLayout.LayoutParams(0, 0));
        webHolder.addView(hiddenWeb, new android.widget.FrameLayout.LayoutParams(dp(360), dp(640)));
        webHolder.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        root.addView(webHolder);
    }

    @Override protected void onResume() {
        super.onResume();
        render();
        scheduleDateChange();
    }

    private final Runnable dateChange = () -> {
        render();
        scheduleDateChange();
    };

    private void scheduleDateChange() {
        java.util.Calendar next = java.util.Calendar.getInstance();
        next.add(java.util.Calendar.DATE, 1);
        next.set(java.util.Calendar.HOUR_OF_DAY, 0);
        next.set(java.util.Calendar.MINUTE, 0);
        next.set(java.util.Calendar.SECOND, 0);
        next.set(java.util.Calendar.MILLISECOND, 0);
        bh.postDelayed(dateChange, Math.max(1, next.getTimeInMillis() - System.currentTimeMillis()));
    }

    @Override protected void onPause() {
        bh.removeCallbacks(dateChange);
        super.onPause();
    }

    @Override public void onBackPressed() {
        if (!dashboard.back()) super.onBackPressed();
    }

    private void render() { dashboard.render(); }

    boolean busy() {
        if (batchRunning) toast("请等待批量任务完成");
        return batchRunning;
    }

    void showSettings() {
        if (!busy()) SettingsPage.show(this, store.load().size());
    }

    /** Reorder the saved site list; its persisted order is also the home-screen display order. */
    void showSiteOrderDialog() {
        if (busy()) return;
        List<ConfigStore.Site> ordered = store.load();
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(18), dp(6), dp(18), dp(4));

        TextView note = new TextView(this);
        note.setText("点 ↑ 或 ↓ 调整顺序，首页会按此顺序显示");
        note.setTextSize(12);
        note.setTextColor(ui.muted);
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
            empty.setTextColor(ui.muted);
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
            row.setBackground(ui.shape(ui.soft, 14));
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rowParams.setMargins(0, 0, 0, dp(7));
            row.setLayoutParams(rowParams);

            TextView number = new TextView(this);
            number.setText(position < 9 ? "0" + (position + 1) : String.valueOf(position + 1));
            number.setTextSize(12);
            number.setTypeface(null, android.graphics.Typeface.BOLD);
            number.setTextColor(ui.primary);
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
            name.setTextColor(ui.ink);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            details.addView(name);
            TextView host = new TextView(this);
            host.setText(safeUrl(site.baseUrl));
            host.setTextSize(10);
            host.setTextColor(ui.muted);
            host.setSingleLine(true);
            host.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
            details.addView(host);
            row.addView(details);

            ImageButton up = ui.iconButton("back", "上移站点 " + site.name);
            up.setRotation(90);
            up.setEnabled(position > 0);
            up.setAlpha(up.isEnabled() ? 1f : 0.35f);
            up.setOnClickListener(v -> moveSiteOrder(ordered, position, -1, rows));
            row.addView(up);
            ImageButton down = ui.iconButton("back", "下移站点 " + site.name);
            down.setRotation(-90);
            down.setEnabled(position < ordered.size() - 1);
            down.setAlpha(down.isEnabled() ? 1f : 0.35f);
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

    void toggleSite(ConfigStore.Site target) {
        if (busy()) return;
        List<ConfigStore.Site> sites = store.load();
        for (ConfigStore.Site site : sites) if (site.id.equals(target.id)) site.enabled = !site.enabled;
        store.save(sites);
        render();
    }

    private ConfigStore.Site pendingSite;

    void openWeb(ConfigStore.Site s, String mode) {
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
    void startLearn(ConfigStore.Site s) {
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
                    balText = b;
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
            if ("balance".equals(mode)) balErrText = "余额结果无法解析";
            else statusText = "结果：" + result;
        }
        if (balText != null) {
            store.setMeta(pendingSite.id, "bal", balText);
            store.setMeta(pendingSite.id, "balTime", now());
            store.setMeta(pendingSite.id, "balErr", "");
        }
        if (balErrText != null) store.setMeta(pendingSite.id, "balErr", balErrText);
        if (statusText != null) store.setMeta(pendingSite.id, "st", statusText);
        render();
        if (statusText != null) toast(statusText);
        else if (balErrText != null) toast(balErrText);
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

    void selectBackupFile(boolean export) {
        android.content.Intent intent = new android.content.Intent(export
                ? android.content.Intent.ACTION_CREATE_DOCUMENT : android.content.Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(android.content.Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        if (export) {
            String stamp = new java.text.SimpleDateFormat("yyyyMMdd-HHmm",
                    java.util.Locale.getDefault()).format(new java.util.Date());
            intent.putExtra(android.content.Intent.EXTRA_TITLE, "shuqian-backup-" + stamp + ".json");
        }
        startActivityForResult(intent, export ? REQ_EXPORT : REQ_IMPORT);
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
                    store.setMeta(site.id, "balErr", "");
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

    void editSite(ConfigStore.Site existing) {
        if (busy()) return;
        SiteEditor.show(this, store, existing, this::render);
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

    void startBatch(boolean doCheckin) {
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
        tvLast.setVisibility(View.VISIBLE);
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
            tvLast.setVisibility(View.GONE);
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
        render();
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
                    finishBatchSite();
                } else if ("checkin".equals(mode) && batchRetry < 8) {
                    batchRetry++;
                    bh.postDelayed(() -> readBatchJs(s, mode), 1500);
                } else if ("balance".equals(mode) && batchRetry < 2) {
                    batchRetry++;
                    bh.postDelayed(() -> runBatchJs(s, mode), 2000);
                } else {
                    if ("balance".equals(mode)) store.setMeta(s.id, "balErr", "未读到余额（可能未登录或页面结构不同）");
                    else store.setMeta(s.id, "st", "失败：未读取到结果");
                    finishBatchSite();
                }
            }
        });
    }

    private String now() { return new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.ROOT).format(new java.util.Date()); }

    void confirmDelete(ConfigStore.Site s) {
        new AlertDialog.Builder(this)
            .setTitle("删除 " + s.name + "?")
            .setPositiveButton("删除", (d, w) -> {
                List<ConfigStore.Site> sites = store.load();
                sites.removeIf(x -> x.id.equals(s.id));
                store.save(sites); render(); toast("已删除");
            })
            .setNegativeButton("取消", null).show();
    }

    boolean validUrl(String value) {
        android.net.Uri uri = android.net.Uri.parse(value);
        String scheme = uri.getScheme();
        return uri.getHost() != null && ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme));
    }

    /** 允许 /api/... 这类标准路径，也允许学习到的非 /api/ 前缀路径 */
    boolean validCheckinApi(String value) {
        return value.isEmpty() || (value.startsWith("/") && !value.contains("//")
                && value.matches("/[A-Za-z0-9_/\\-.]+"));
    }

    private void toast(String m) { Toast.makeText(this, m, Toast.LENGTH_SHORT).show(); }
    private int dp(int v) { return ui.dp(v); }
    String safeUrl(String u) { return u == null ? "" : u.replace("https://", "").replace("http://", ""); }

    /** 卡片上的一行"接口"摘要；返回空串表示只能走页面文案 */
    String learnedSummary(ConfigStore.Site s) {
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

    @Override protected void onSaveInstanceState(Bundle state) {
        dashboard.save(state);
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
