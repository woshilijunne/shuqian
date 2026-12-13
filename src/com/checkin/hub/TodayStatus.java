package com.checkin.hub;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.Locale;
import java.util.regex.Pattern;

enum TodayStatus {
    DONE("已签到"), PENDING("待签到"), LOGIN("需登录"),
    UNCONFIRMED("待确认"), FAILED("签到失败"), DISABLED("已停用");

    final String label;

    TodayStatus(String label) {
        this.label = label;
    }

    private static final DateTimeFormatter STATUS_TIME = DateTimeFormatter
            .ofPattern("uuuu-MM-dd HH:mm", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT);
    private static final Pattern LOGIN_REQUIRED = Pattern.compile(
            "未登录|请(?:先|重新)?登录|需(?:要)?登录|登录(?:状态|态|凭证)?(?:已)?(?:过期|失效)|会话(?:已)?过期"
            + "|(?:^|^签到：|失败[:：]|HTTP)\\s*401(?!\\d)|unauthorized|not logged in|login required", Pattern.CASE_INSENSITIVE);
    private static final Pattern SUCCESS = Pattern.compile("签到：(?:今日已签到|API成功)(?:[:：].*)?", Pattern.DOTALL);

    static TodayStatus of(boolean enabled, String result, String timestamp, String today) {
        if (!enabled) return DISABLED;
        if (result == null || timestamp == null || timestamp.length() != 16) return PENDING;
        try {
            if (!LocalDateTime.parse(timestamp, STATUS_TIME).toLocalDate().toString().equals(today)) return PENDING;
        } catch (DateTimeParseException invalidSnapshot) {
            return PENDING;
        }

        // Only interpret the check-in snapshot. Older backups may still put balance text here.
        String text = result.trim();
        if (text.startsWith("余额") || text.startsWith("未读到余额")) return PENDING;
        if (LOGIN_REQUIRED.matcher(text).find()) return LOGIN;
        if (text.startsWith("签到失败") || text.startsWith("签到：失败") || text.startsWith("失败：")
                || text.startsWith("签到：未找到")) return FAILED;
        if (SUCCESS.matcher(text).matches()) return DONE;
        if (text.startsWith("签到：API响应待确认") || text.startsWith("签到：请求未确认")
                || text.contains("待确认") || text.contains("待站点确认")
                || text.startsWith("签到：已点击") || text.startsWith("签到：已提交")) return UNCONFIRMED;
        return PENDING;
    }
}
