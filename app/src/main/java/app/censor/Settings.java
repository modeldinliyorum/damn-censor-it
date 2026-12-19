package app.censor;

import android.content.Context;
import android.content.SharedPreferences;

final class Settings {
    static final String[] REGIONS = {"Face","Head","Torso","Arms","Legs","Feet",
        "Female waist","Female chest","Female hips","Thighs"};
    static final String[] STYLES = {"BETA","LOSER","SHHH","Blur"};
    final boolean[] enabled = new boolean[REGIONS.length];
    final int[] styles = new int[REGIONS.length];
    final SharedPreferences prefs;
    int mode, blur, margin, confidence;
    Settings(Context context) {
        prefs = context.getSharedPreferences("prefs",0);
        migrateRegions(prefs);
        mode = prefs.getInt("mode",0);
        blur = prefs.getInt("blur",15);
        margin = prefs.getInt("margin",8);
        confidence = prefs.getInt("confidence",50);
        for(int i=0;i<enabled.length;i++) {
            enabled[i] = prefs.getBoolean("enabled"+i,false);
            styles[i] = prefs.getInt("style"+i,3);
        }
    }
    // Apply as one transaction before any editor or live session reads its selections.
    private static synchronized void migrateRegions(SharedPreferences p) {
        if (p.getInt("regionVersion", 1) >= 2) return;
        p.edit()
            .putBoolean("enabled8", p.getBoolean("enabled9", false))
            .putInt("style8", p.getInt("style9", 3))
            .putBoolean("enabled9", p.getBoolean("enabled10", false))
            .putInt("style9", p.getInt("style10", 3))
            .remove("enabled10").remove("style10")
            .putInt("regionVersion", 2).apply();
    }

    int count() {
        int n=0;
        for(boolean value:enabled) if(value) n++;
        return n;
    }
    void save() {
        SharedPreferences.Editor e = prefs.edit().putInt("mode",mode).putInt("blur",blur)
            .putInt("margin",margin).putInt("confidence",confidence);
        for(int i=0;i<enabled.length;i++)
            e.putBoolean("enabled"+i,enabled[i]).putInt("style"+i,styles[i]);
        e.apply();
    }
}
