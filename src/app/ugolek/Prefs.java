package app.ugolek;

import android.content.Context;
import android.content.SharedPreferences;

final class Prefs {
    static final String FILE = "ugolek";
    static final String NAME = "name", COAT = "coat", SIZE = "size", MISCHIEF = "mischief",
            SOUND = "sound", PRINTS = "prints", NOTES = "notes", GIFTS = "gifts",
            DEBUG = "debug_pivots", REV = "rig_rev";

    private Prefs() { }

    static SharedPreferences get(Context c) { return c.getSharedPreferences(FILE, Context.MODE_PRIVATE); }

    static String name(SharedPreferences p) {
        String n = p.getString(NAME, "Ночка");
        return n == null || n.trim().isEmpty() ? "Ночка" : n.trim();
    }

    static float size(SharedPreferences p) { return p.getInt(SIZE, 100) / 100f; }

    static float mischief(SharedPreferences p) { return p.getInt(MISCHIEF, 50) / 100f; }
}
