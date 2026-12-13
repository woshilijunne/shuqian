package com.checkin.hub;

import static com.checkin.hub.TodayStatus.*;

public final class TodayStatusTest {
    private static final String TODAY = "2026-12-13";
    private static final String NOW = TODAY + " 09:05";
    private static final String SIGNED = "签到：今日已签到";
    private static int checks;

    public static void main(String[] args) {
        expect(DISABLED, false, SIGNED, NOW, TODAY);
        expect(DISABLED, false, null, null, null);
        expect(DONE, true, SIGNED, TODAY + " 00:00", TODAY);
        expect(DONE, true, "签到：API成功: 领取奖励 401 积分", TODAY + " 23:59", TODAY);
        expect(DONE, true, "签到：API成功", "2024-02-29 09:05", "2024-02-29");
        expect(PENDING, true, SIGNED, "2026-02-29 09:05", "2026-02-29");
        for (String invalid : new String[]{null, "", TODAY, "2026-12-12 23:59", "2026-12-14 00:00",
                TODAY + " 9:05", TODAY + " 24:00", TODAY + " 09:60", NOW + "x", TODAY + "T09:05"}) {
            expect(PENDING, true, SIGNED, invalid, TODAY);
        }
        expect(PENDING, true, "签到失败：HTTP 401", "2026-12-12 23:59", TODAY);
        check(DONE, "签到：API成功: 签到成功", "签到：今日已签到：请明天再来", "签到：API成功: 401 积分已到账");
        check(LOGIN, "签到失败：HTTP 401 Unauthorized", "签到：失败：HTTP 401", "签到：未登录",
                "签到：失败：页面已跳转，请重新登录", "签到：API响应待确认: 登录状态已过期", "签到：失败：登录态失效");
        check(FAILED, "签到失败：HTTP 500", "签到：失败：HTTP 403", "签到：失败：HTTP 4010",
                "失败：未读取到结果", "签到：未找到签到功能", "签到：失败：今日已签到");
        check(UNCONFIRMED, "签到：请求未确认，请在站点检查结果", "签到：API响应待确认: 未签到成功", "签到：按钮不可用，待确认",
                "签到：已点击", "签到：已提交，待站点确认");
        check(PENDING, null, "", "签到：已签到", "签到：未签到成功", "签到：API成功率 50%", "今日已签到",
                "余额已更新", "余额读取失败：HTTP 401", "未读到余额（可能未登录或页面结构不同）");
        System.out.println("TodayStatus: " + checks + " checks passed");
    }

    private static void check(TodayStatus expected, String... results) {
        for (String result : results) expect(expected, true, result, NOW, TODAY);
    }

    private static void expect(TodayStatus expected, boolean enabled, String result, String time, String day) {
        TodayStatus actual = TodayStatus.of(enabled, result, time, day);
        if (actual != expected) throw new AssertionError(result + " @ " + time + ": expected " + expected + ", got " + actual);
        checks++;
    }
}
