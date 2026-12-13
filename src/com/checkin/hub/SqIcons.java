package com.checkin.hub;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.view.Gravity;

final class SqIcons {
    private SqIcons() {}

    static Drawable icon(Context context, String name, int color, int sizeDp) {
        String resource = switch (name) {
            case "doneAll" -> "done_all";
            case "checkCircle" -> "check_circle";
            case "visibilityOff" -> "visibility_off";
            default -> name;
        };
        Drawable symbol = vector(context, "sq_ic_" + resource);
        symbol.setTint(color);
        int size = Math.round(sizeDp * context.getResources().getDisplayMetrics().density);
        LayerDrawable icon = new LayerDrawable(new Drawable[]{symbol});
        icon.setLayerSize(0, size, size);
        icon.setLayerGravity(0, Gravity.CENTER);
        icon.setBounds(0, 0, size, size);
        return icon;
    }

    static Drawable mark(Context context, String siteId, boolean dark) {
        return switch (siteId == null ? "" : siteId) {
            case "s_agentrouter" -> badge(context, "agent", dark ? 0xFF214C41 : 0xFFCDF3E2, dark ? 0xFF98E6C7 : 0xFF11634F);
            case "s_docode" -> badge(context, "docode", dark ? 0xFF473666 : 0xFFEBE1FF, dark ? 0xFFD6BFFF : 0xFF6843AF);
            case "s_aitick" -> badge(context, "aitick", dark ? 0xFF5A3824 : 0xFFFFE4CC, dark ? 0xFFFFBA87 : 0xFFA94813);
            case "s_xingchi" -> badge(context, "xingchi", dark ? 0xFF25456B : 0xFFD8E9FF, dark ? 0xFFADCEFF : 0xFF245DB2);
            case "s_lmr" -> badge(context, "lmr", dark ? 0xFF304B50 : 0xFFD6E9EA, dark ? 0xFFB7DDE0 : 0xFF264C53);
            default -> badge(context, "globe", dark ? 0xFF343F49 : 0xFFE2E8EC, dark ? 0xFFC6D4DF : 0xFF425565);
        };
    }

    private static Drawable badge(Context context, String name, int surface, int ink) {
        Drawable symbol = vector(context, "sq_mark_" + name);
        symbol.setTint(ink);
        GradientDrawable background = new GradientDrawable();
        background.setColor(surface);
        background.setCornerRadius(13 * context.getResources().getDisplayMetrics().density);
        LayerDrawable badge = new LayerDrawable(new Drawable[]{background, symbol});
        badge.setBounds(0, 0, symbol.getIntrinsicWidth(), symbol.getIntrinsicHeight());
        return badge;
    }

    static Drawable lake(Context context) {
        return vector(context, "sq_lake");
    }

    // This project compiles Java before resource linking, so R is unavailable here.
    private static Drawable vector(Context context, String name) {
        int id = context.getResources().getIdentifier(name, "drawable", context.getPackageName());
        if (id == 0) id = context.getResources().getIdentifier("sq_ic_info", "drawable", context.getPackageName());
        return context.getDrawable(id).mutate();
    }
}
