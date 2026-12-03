package com.checkin.hub;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** 站点配置：JSON 存于预置常量 + SharedPreferences 覆盖 */
public class ConfigStore {
    private static final String PREF = "shuqian_config";
    private static final String KEY_SITES = "sites_v3";
    private final android.content.SharedPreferences prefs;

    public ConfigStore(android.content.Context ctx) {
        prefs = ctx.getSharedPreferences(PREF, android.content.Context.MODE_PRIVATE);
    }

    public static class Site {
        public String id;
        public String name;
        public String baseUrl;
        public String apiKey;
        public String consoleUrl;    // 余额页
        public String checkinUrl;    // 签到页
        public String checkinApi;    // 签到接口路径（可选）
        public String engine;        // 站点引擎：auto / oneapi / newapi / sub2api / custom
        public String checkinSpec;   // 学习到的签到接口定义（JSON）
        public String balanceSpec;   // 学习到的余额接口定义（JSON）
        public boolean enabled;
        public String note;

        public Site() {}
        public Site(String id, String name, String baseUrl, String consoleUrl, String checkinUrl, String checkinApi, boolean enabled) {
            this.id = id; this.name = name; this.baseUrl = baseUrl;
            this.consoleUrl = consoleUrl; this.checkinUrl = checkinUrl; this.checkinApi = checkinApi;
            this.enabled = enabled; this.apiKey = "";
            this.engine = "auto"; this.checkinSpec = ""; this.balanceSpec = "";
        }

        /** 签到接口路径：学习结果 > 手工填的 checkinApi > 引擎默认 > 空 */
        public String checkinPath() {
            String p = specPath(checkinSpec);
            if (!p.isEmpty()) return p;
            if (checkinApi != null && !checkinApi.isEmpty()) return checkinApi;
            return engineDefaultCheckinApi(engine);
        }

        /** 余额接口路径：学习结果 > 引擎默认 */
        public String balancePath() {
            String p = specPath(balanceSpec);
            if (!p.isEmpty()) return p;
            return engineDefaultBalanceApi(engine);
        }

        /** 学到的余额接口附带的查询串（如 ?timezone=Asia/Shanghai） */
        public String balanceQuery() { return specQuery(balanceSpec); }

        private static String specQuery(String spec) {
            if (spec == null || spec.isEmpty()) return "";
            try { return new JSONObject(spec).optString("q", ""); } catch (Exception e) { return ""; }
        }

        private static String specPath(String spec) {
            if (spec == null || spec.isEmpty()) return "";
            try { return new JSONObject(spec).optString("p", ""); } catch (Exception e) { return ""; }
        }

        public boolean learned() {
            return !(checkinSpec == null || checkinSpec.isEmpty())
                || !(balanceSpec == null || balanceSpec.isEmpty());
        }

        JSONObject toJson() {
            JSONObject o = new JSONObject();
            try {
                o.put("id", id); o.put("name", name); o.put("baseUrl", baseUrl);
                o.put("apiKey", apiKey == null ? "" : apiKey);
                o.put("consoleUrl", consoleUrl); o.put("checkinUrl", checkinUrl);
                o.put("checkinApi", checkinApi == null ? "" : checkinApi);
                o.put("engine", engine == null ? "auto" : engine);
                o.put("checkinSpec", checkinSpec == null ? "" : checkinSpec);
                o.put("balanceSpec", balanceSpec == null ? "" : balanceSpec);
                o.put("enabled", enabled); o.put("note", note == null ? "" : note);
            } catch (Exception e) {}
            return o;
        }
        static Site fromJson(JSONObject o) {
            Site s = new Site();
            s.id = o.optString("id", newId());
            s.name = o.optString("name", "站点");
            s.baseUrl = o.optString("baseUrl", o.optString("url", ""));
            s.apiKey = o.optString("apiKey", "");
            s.consoleUrl = o.optString("consoleUrl", s.baseUrl + "/console");
            s.checkinUrl = o.optString("checkinUrl", s.consoleUrl);
            s.checkinApi = o.optString("checkinApi", "");
            s.engine = o.optString("engine", "auto");
            s.checkinSpec = o.optString("checkinSpec", "");
            s.balanceSpec = o.optString("balanceSpec", "");
            s.enabled = o.optBoolean("enabled", true);
            s.note = o.optString("note", "");
            return s;
        }
    }

    public List<Site> load() {
        List<Site> list = new ArrayList<>();
        String raw = prefs.getString(KEY_SITES, "");
        if (raw.isEmpty()) {
            list = defaults();
            save(list);
            return list;
        }
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) list.add(Site.fromJson(arr.getJSONObject(i)));
        } catch (Exception e) {}
        return list;
    }

    public void save(List<Site> list) {
        JSONArray arr = new JSONArray();
        for (Site s : list) arr.put(s.toJson());
        prefs.edit().putString(KEY_SITES, arr.toString()).apply();
    }

    private static List<Site> defaults() {
        List<Site> l = new ArrayList<>();
        l.add(site("s_agentrouter","AgentRouter","https://agentrouter.org",
                "https://agentrouter.org/console","https://agentrouter.org/console","","oneapi"));
        l.add(site("s_docode","DoCode","https://docode.cc",
                "https://docode.cc/console","https://docode.cc/console","","newapi"));
        l.add(site("s_aitick","艾刻·AITick","https://aitick.top",
                "https://aitick.top/dashboard/overview","https://aitick.top/dashboard/overview","","oneapi"));
        // 星驰是 sub2api 系前端：签到接口 /api/v1/user/checkin，鉴权走 Bearer
        l.add(site("s_xingchi","星驰API公益站","https://xingchiapi.com",
                "https://xingchiapi.com/dashboard","https://xingchiapi.com/dashboard","/api/v1/user/checkin","sub2api"));
        l.add(site("s_lmr","乱码人","https://api.lmr-leavingnow.cn.mt",
                "https://api.lmr-leavingnow.cn.mt/profile","https://api.lmr-leavingnow.cn.mt/profile","","custom"));
        return l;
    }

    private static Site site(String id, String name, String base, String console, String checkin, String api, String engine) {
        Site s = new Site(id, name, base, console, checkin, api, true);
        s.engine = engine;
        return s;
    }

    public static final String[] ENGINES = {"auto", "oneapi", "newapi", "sub2api", "custom"};
    public static final String[] ENGINE_LABELS = {
        "自动识别", "经典 one-api", "New-API", "sub2api", "自研/其它"};

    public static String engineLabel(String engine) {
        for (int i = 0; i < ENGINES.length; i++) if (ENGINES[i].equals(engine)) return ENGINE_LABELS[i];
        return ENGINE_LABELS[0];
    }

    /**
     * 按引擎给出该家族的默认签到接口。返回空串表示"该家族没有可猜的固定端点，
     * 只能走 DOM 或学习模式"。
     * 顺序：学习结果 > 手工填的 checkinApi > 引擎默认。
     */
    public static String engineDefaultCheckinApi(String engine) {
        if ("oneapi".equals(engine) || "newapi".equals(engine)) return "/api/user/checkin";
        if ("sub2api".equals(engine)) return "/api/v1/user/checkin";
        return "";
    }

    /**
     * 按引擎给出默认余额接口。one-api 家族读 /api/user/self（quota 字段），
     * sub2api 读 /api/v1/user/profile。
     */
    public static String engineDefaultBalanceApi(String engine) {
        if ("oneapi".equals(engine) || "newapi".equals(engine)) return "/api/user/self";
        if ("sub2api".equals(engine)) return "/api/v1/user/profile";
        return "";
    }

    /**
     * 1.8.0 一次性迁移：老配置没有 engine 字段，按站点 id 补上已知引擎，
     * 让批量/单站走对应的默认接口；学习到的接口定义不受影响。
     */
    public void migrate() {
        if (prefs.getBoolean("mig_180", false)) {
            migrate171();
            return;
        }
        List<Site> sites = load();
        boolean dirty = false;
        for (Site s : sites) {
            if (s.engine == null || s.engine.isEmpty() || "auto".equals(s.engine)) {
                String guess = guessEngine(s.id);
                if (guess != null) { s.engine = guess; dirty = true; }
            }
        }
        if (dirty) save(sites);
        prefs.edit().putBoolean("mig_180", true).apply();
        migrate171();
    }

    private static String guessEngine(String id) {
        if ("s_xingchi".equals(id)) return "sub2api";
        if ("s_docode".equals(id)) return "newapi";
        if ("s_lmr".equals(id)) return "custom";
        if ("s_agentrouter".equals(id) || "s_aitick".equals(id)) return "oneapi";
        return null;
    }

    /**
     * 1.7.1 一次性数据迁移：
     * 1) 星驰补上签到接口（老装机配置里是空的，只能走 DOM）；
     * 2) 清掉历史版本塞进签到状态位的"余额已更新"（1.7.1 起余额状态不再占用该字段）。
     */
    private void migrate171() {
        if (prefs.getBoolean("mig_171", false)) return;
        List<Site> sites = load();
        boolean dirty = false;
        for (Site s : sites) {
            if ("s_xingchi".equals(s.id) && (s.checkinApi == null || s.checkinApi.isEmpty())) {
                s.checkinApi = "/api/v1/user/checkin";
                dirty = true;
            }
            String st = prefs.getString("meta_" + s.id + "_st", "");
            if (st.startsWith("余额已更新")) {
                prefs.edit().remove("meta_" + s.id + "_st").remove("meta_" + s.id + "_stTime").apply();
            }
        }
        if (dirty) save(sites);
        prefs.edit().putBoolean("mig_171", true).apply();
    }

    public static String newId() { return "s" + System.currentTimeMillis(); }

    /** 存每个站点的余额/状态等快照 */
    public void setMeta(String siteId, String key, String val) {
        android.content.SharedPreferences.Editor editor = prefs.edit().putString("meta_" + siteId + "_" + key, val);
        if ("st".equals(key)) editor.putString("meta_" + siteId + "_stTime",
                new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault()).format(new java.util.Date()));
        editor.apply();
    }
    public String getMeta(String siteId, String key) {
        return prefs.getString("meta_" + siteId + "_" + key, "");
    }
}
