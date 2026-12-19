package app.censor;

import android.content.Context;
import android.content.SharedPreferences;

final class Settings {
    static final String[] REGIONS = {"Yüz","Baş","Gövde","Kollar","Bacaklar","Ayaklar",
        "Bel · kadın","Göğüs · kadın","Göğüs · erkek","Kalça","Üst bacaklar"};
    static final String[] STYLES = {"BETA","LOSER","SHHH","Bulanık"};
    final boolean[] enabled = new boolean[REGIONS.length];
    final int[] styles = new int[REGIONS.length];
    final SharedPreferences prefs;
    int mode, blur, margin, confidence;
    Settings(Context context) {
        prefs = context.getSharedPreferences("prefs",0);
        mode = prefs.getInt("mode",0);
        blur = prefs.getInt("blur",15);
        margin = prefs.getInt("margin",8);
        confidence = prefs.getInt("confidence",50);
        for(int i=0;i<enabled.length;i++) {
            enabled[i] = prefs.getBoolean("enabled"+i,false);
            styles[i] = prefs.getInt("style"+i,3);
        }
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
