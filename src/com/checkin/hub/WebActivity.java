package com.checkin.hub;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 内嵌浏览器：登录 / 读余额 / 签到（探测轮询 + API 优先）/ 学习接口（录制） */
public class WebActivity extends Activity {
    private static final int PROBE_INTERVAL_MS = 800;
    private static final int PROBE_TIMEOUT_MS = 15000;
    private static final int API_POLL_MAX = 13;
    private static final int LEARN_TRIES_MAX = 8;

    private WebView web;
    private String name, url, mode, checkinApi, checkinSpec, balanceSpec;
    private final Handler h = new Handler(Looper.getMainLooper());
    private boolean finished;
    private boolean started;
    private boolean fellBackToDom;
    private long probeStart;
    private int apiPolls;
    private int balanceTries;
    private int learnTries;
    private TextView learnCount;
    private boolean learnPolling;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        name = getIntent().getStringExtra("name");
        url = getIntent().getStringExtra("url");
        mode = getIntent().getStringExtra("mode");
        checkinApi = getIntent().getStringExtra("checkinApi");
        checkinSpec = getIntent().getStringExtra("checkinSpec");
        balanceSpec = getIntent().getStringExtra("balanceSpec");
        if (name == null) name = "站点";
        if (mode == null) mode = "login";
        if (checkinApi == null) checkinApi = "";
        if (checkinSpec == null) checkinSpec = "";
        if (balanceSpec == null) balanceSpec = "";

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(23, 25, 29));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(android.view.Gravity.CENTER_VERTICAL);
        int inset = dp(14);
        bar.setPadding(inset, inset, inset, inset);
        bar.setBackgroundColor(Color.rgb(35, 38, 43));
        TextView hint = new TextView(this);
        String hintText = name + "\n";
        if (mode.equals("login")) hintText += "登录";
        else if (mode.equals("balance")) hintText += "读取余额中…";
        else if (mode.equals("learn")) hintText += "学习接口 · 录制中";
        else hintText += "签到中…";
        hint.setText(hintText);
        hint.setTextColor(Color.rgb(240, 245, 242));
        hint.setTextSize(14);
        hint.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        bar.addView(hint);

        if (mode.equals("learn")) {
            Button cancel = new Button(this);
            cancel.setText("取消");
            cancel.setAllCaps(false);
            cancel.setTextColor(Color.rgb(240, 245, 242));
            cancel.setBackgroundColor(Color.rgb(58, 62, 68));
            cancel.setOnClickListener(v -> finish());
            LinearLayout.LayoutParams cparams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cparams.setMargins(0, 0, dp(8), 0);
            bar.addView(cancel, cparams);

            Button save = new Button(this);
            save.setText("保存");
            save.setAllCaps(false);
            save.setTextColor(Color.rgb(16, 26, 25));
            save.setBackgroundColor(Color.rgb(77, 198, 165));
            save.setContentDescription("保存学习结果");
            save.setOnClickListener(v -> learnSave());
            bar.addView(save);
        } else {
            Button done = new Button(this);
            done.setText("完成");
            done.setAllCaps(false);
            done.setTextColor(Color.rgb(16, 26, 25));
            done.setBackgroundColor(Color.rgb(77, 198, 165));
            done.setOnClickListener(v -> finish());
            bar.addView(done);
        }
        root.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setJavaScriptCanOpenWindowsAutomatically(true);
        s.setUserAgentString(s.getUserAgentString() + " ShuQian/1.2");
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageStarted(WebView view, String u, android.graphics.Bitmap favicon) {
                // 尽早在文档创建时挂上录制钩子；拿不到会在 onPageFinished 再补一次
                if (mode.equals("learn")) view.evaluateJavascript(CheckinScripts.netHook("__sqHookAck"), null);
            }

            @Override
            public void onPageFinished(WebView view, String u) {
                if (mode.equals("learn")) {
                    // 幂等注入：window.__sqHook 已存在时直接 return
                    view.evaluateJavascript(CheckinScripts.netHook("__sqHookAck"), null);
                    startLearnPolling();
                    return;
                }
                if (!started && !finished) h.postDelayed(() -> attempt(), 2000);
            }
        });
        web.setWebChromeClient(new WebChromeClient());
        root.addView(web, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        if (mode.equals("learn")) root.addView(buildLearnBar());

        setContentView(root);
        web.loadUrl(url);

        // 兜底：即使 onPageFinished 没触发，也定时尝试
        if (!mode.equals("learn")) h.postDelayed(() -> attempt(), 3500);
    }

    /** 学习模式底部说明条 + 实时录制计数 */
    private LinearLayout buildLearnBar() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(12), dp(16), dp(14));
        box.setBackgroundColor(Color.rgb(31, 47, 43));

        TextView tip = new TextView(this);
        tip.setText("录制中：请在下面的页面里手动点一次「签到」按钮，\n"
                + "再点开余额页看一下余额，页面发出的请求我都在记。\n"
                + "点右上角「保存」，我把真实接口和鉴权方式记到该站点。\n"
                + "（只加载页面不算，要真的点一下按钮）");
        tip.setTextColor(Color.rgb(200, 220, 213));
        tip.setTextSize(12);
        tip.setLineSpacing(dp(3), 1f);
        box.addView(tip);

        learnCount = new TextView(this);
        learnCount.setText("已记录 0 个请求（点这行看原始请求）");
        learnCount.setTextColor(Color.rgb(77, 198, 165));
        learnCount.setTextSize(12);
        learnCount.setPadding(0, dp(7), 0, 0);
        learnCount.setTag("learnCount");
        // 点一下看录到的原始请求：排查"为什么没学到签到接口"时最有用
        learnCount.setOnClickListener(v -> showRawRequests());
        box.addView(learnCount);
        return box;
    }

    /** 展示录到的原始请求列表（方法/地址/状态），便于确认到底录到了什么 */
    private void showRawRequests() {
        if (finished || isFinishing()) return;
        web.evaluateJavascript(CheckinScripts.netDump("__sqDump"), null);
        h.postDelayed(() -> {
            if (finished || isFinishing()) return;
            web.evaluateJavascript("window.__sqDump||''", value -> {
                if (finished || isFinishing()) return;
                String v = unescape(value);
                StringBuilder sb = new StringBuilder();
                try {
                    org.json.JSONArray arr = new org.json.JSONArray(v == null ? "[]" : v);
                    for (int i = 0; i < arr.length(); i++) {
                        org.json.JSONObject o = arr.optJSONObject(i);
                        if (o == null) continue;
                        String u = o.optString("u", "");
                        String p = u;
                        int idx = u.indexOf("://");
                        if (idx >= 0) {
                            int slash = u.indexOf('/', idx + 3);
                            p = slash >= 0 ? u.substring(slash) : u;
                        }
                        if (p.length() > 70) p = p.substring(0, 70) + "…";
                        sb.append(o.optString("m", "?")).append(' ').append(p)
                          .append("  [").append(o.optInt("s", 0)).append("]\n");
                    }
                } catch (Exception e) {
                    sb.append("解析失败：").append(e.getMessage());
                }
                if (sb.length() == 0) sb.append("还没录到请求");
                new android.app.AlertDialog.Builder(this)
                    .setTitle("录到的请求")
                    .setMessage(sb.toString())
                    .setPositiveButton("好", null)
                    .show();
            });
        }, 350);
    }

    private void startLearnPolling() {
        if (learnPolling) return;
        learnPolling = true;
        h.postDelayed(this::pollLearnCount, 1200);
    }

    private void pollLearnCount() {
        if (finished || isFinishing()) return;
        web.evaluateJavascript(CheckinScripts.netCount("__sqCnt"), null);
        h.postDelayed(() -> {
            if (finished || isFinishing()) return;
            web.evaluateJavascript("window.__sqCnt||'0'", value -> {
                if (finished || isFinishing() || learnCount == null) return;
                String n = unescape(value);
                if (n == null || n.isEmpty()) n = "0";
                learnCount.setText("已记录 " + n + " 个请求（点这行看原始请求）");
            });
            pollLearnCount();
        }, 260);
    }

    /** 把录到的请求交给打分脚本，挑出签到/余额接口 */
    private void learnSave() {
        if (finished || isFinishing()) return;
        learnTries = 0;
        web.evaluateJavascript(CheckinScripts.learnSpec("__sqLearn"), null);
        h.postDelayed(this::readLearnSpec, 400);
    }

    private void readLearnSpec() {
        if (finished || isFinishing()) return;
        web.evaluateJavascript("window.__sqLearn||''", value -> {
            if (finished || isFinishing()) return;
            String v = unescape(value);
            if ((v == null || !v.contains("\"n\"")) && ++learnTries < LEARN_TRIES_MAX) {
                h.postDelayed(this::readLearnSpec, 400);
                return;
            }
            if (v == null || !v.contains("\"n\"")) {
                android.widget.Toast.makeText(this, "没取到录制结果，请重试", android.widget.Toast.LENGTH_SHORT).show();
                return;
            }
            finishWith(v);
        });
    }

    private void attempt() {
        if (finished || started || isFinishing()) return;
        if (mode.equals("login") || mode.equals("learn")) return;
        started = true;
        if (mode.equals("balance")) {
            web.evaluateJavascript(CheckinScripts.readBalance("__sqBal", balancePath(), balanceQuery()), null);
            h.postDelayed(this::pollBalance, 1500);
        } else if (mode.equals("checkin")) {
            if (!checkinSpec.isEmpty()) {
                // 学习过：直接按学到的接口 + 鉴权方式打
                web.evaluateJavascript(CheckinScripts.apiCallEx("__sqApiCheckin", checkinSpec, url), null);
                h.postDelayed(this::pollApiCheckin, 1500);
            } else if (!checkinApi.isEmpty()) {
                // 只有路径：先走 API；401/403/404/405 会自动回退到 DOM
                web.evaluateJavascript(CheckinScripts.apiPost("__sqApiCheckin", checkinApi, url), null);
                h.postDelayed(this::pollApiCheckin, 1500);
            } else {
                startProbe();
            }
        }
    }

    private String balancePath() {
        if (balanceSpec == null || balanceSpec.isEmpty()) return "";
        try { return new org.json.JSONObject(balanceSpec).optString("p", ""); } catch (Exception e) { return ""; }
    }

    /** 学到的余额接口附带的查询串（如 ?timezone=Asia/Shanghai） */
    private String balanceQuery() {
        if (balanceSpec == null || balanceSpec.isEmpty()) return "";
        try { return new org.json.JSONObject(balanceSpec).optString("q", ""); } catch (Exception e) { return ""; }
    }

    // ===== 签到：探测 → 点击 =====
    private void startProbe() {
        if (finished || isFinishing()) return;
        probeStart = SystemClock.elapsedRealtime();
        web.evaluateJavascript(CheckinScripts.domProbe("__sqProbe"), null);
        h.postDelayed(this::pollProbe, PROBE_INTERVAL_MS);
    }

    private void pollProbe() {
        if (finished || isFinishing()) return;
        web.evaluateJavascript("window.__sqProbe||''", value -> {
            if (finished || isFinishing()) return;
            String v = unescape(value);
            String probe = "";
            try { probe = new org.json.JSONObject(v == null ? "{}" : v).optString("probe", ""); } catch (Exception ignored) {}
            if ("signed".equals(probe)) {
                finishWith("{\"res\":\"已签到\"}");
            } else if ("ready".equals(probe)) {
                clickSign();
            } else if (SystemClock.elapsedRealtime() - probeStart < PROBE_TIMEOUT_MS) {
                web.evaluateJavascript(CheckinScripts.domProbe("__sqProbe"), null);
                h.postDelayed(this::pollProbe, PROBE_INTERVAL_MS);
            } else {
                finishWith("{\"res\":\"未找到签到功能\"}");
            }
        });
    }

    private void clickSign() {
        if (finished || isFinishing()) return;
        web.evaluateJavascript(CheckinScripts.domCheckin("__sqApiCheckin"), null);
        apiPolls = 0;
        h.postDelayed(this::pollApiCheckin, 1500);
    }

    // ===== 签到结果轮询（API 与 DOM 共用）=====
    private void pollApiCheckin() {
        if (finished || isFinishing()) return;
        web.evaluateJavascript("window.__sqApiCheckin||''", value -> {
            if (finished || isFinishing()) return;
            String result = unescape(value);
            if (result != null && result.contains("\"res\":")) {
                String res = "";
                try { res = new org.json.JSONObject(result).optString("res", ""); } catch (Exception ignored) {}
                // 配了 API 路径但接口不存在/未授权 → 自动回退到 DOM 点击
                if (!fellBackToDom && (res.contains("HTTP 401") || res.contains("HTTP 403")
                        || res.contains("HTTP 404") || res.contains("HTTP 405"))) {
                    fellBackToDom = true;
                    startProbe();
                    return;
                }
                finishWith(result);
            } else if (++apiPolls < API_POLL_MAX) {
                h.postDelayed(this::pollApiCheckin, 1000);
            } else {
                finishWith("{\"res\":\"请求未确认，请在站点检查结果\"}");
            }
        });
    }

    // ===== 余额 =====
    private void pollBalance() {
        if (finished || isFinishing()) return;
        web.evaluateJavascript("window.__sqBal||''", new android.webkit.ValueCallback<String>() {
            @Override
            public void onReceiveValue(String value) {
                if (finished || isFinishing()) return;
                String v = unescape(value);
                boolean hasBalance = false;
                try {
                    org.json.JSONObject parsed = new org.json.JSONObject(v == null ? "{}" : v);
                    String balance = parsed.optString("bal", "");
                    hasBalance = !balance.isEmpty() && !"null".equals(balance)
                            && !"undefined".equals(balance) && !balance.contains("NaN");
                } catch (Exception ignored) {}
                if (hasBalance || balanceTries >= 4) {
                    finishWith(v);
                } else {
                    balanceTries++;
                    h.postDelayed(() -> {
                        web.evaluateJavascript(CheckinScripts.readBalance("__sqBal", balancePath(), balanceQuery()), null);
                        h.postDelayed(WebActivity.this::pollBalance, 1500);
                    }, 1200);
                }
            }
        });
    }

    private void finishWith(String result) {
        if (finished || isFinishing()) return;
        finished = true;
        h.removeCallbacksAndMessages(null);
        android.content.Intent out = new android.content.Intent();
        out.putExtra("result", result == null ? "null" : result);
        out.putExtra("mode", mode);
        setResult(RESULT_OK, out);
        try {
            java.io.FileWriter fw = new java.io.FileWriter(new java.io.File(getFilesDir(), "last_result.txt"), false);
            fw.write("mode=" + mode + "\nname=" + name + "\nurl=" + url + "\nresult=" + result + "\n");
            fw.flush(); fw.close();
        } catch (Exception ignored) {}
        finish();
    }

    private String unescape(String v) {
        try {
            Object decoded = new org.json.JSONTokener(v == null ? "null" : v).nextValue();
            return decoded instanceof String ? (String) decoded : null;
        } catch (Exception e) { return null; }
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }

    @Override
    public void onBackPressed() { finish(); }

    @Override protected void onDestroy() {
        finished = true;
        h.removeCallbacksAndMessages(null);
        if (web != null) { web.stopLoading(); web.destroy(); web = null; }
        CookieManager.getInstance().flush();
        super.onDestroy();
    }
}
