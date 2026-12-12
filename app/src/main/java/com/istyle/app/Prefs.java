package com.istyle.app;

import android.content.Context;
import android.content.SharedPreferences;

final class Prefs {
    private Prefs() {}

    static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("istyle", Context.MODE_PRIVATE);
    }

    static boolean emojiOn(Context c) { return sp(c).getBoolean("emoji_on", true); }

    static boolean cover(Context c) { return sp(c).getBoolean("cover", true); }

    /** Tamanho do emoji em porcentagem (80..130). */
    static int scale(Context c) { return sp(c).getInt("scale", 100); }

    /** Slug da fonte escolhida ("" = padrão do sistema). */
    static String font(Context c) { return sp(c).getString("font", ""); }
}
