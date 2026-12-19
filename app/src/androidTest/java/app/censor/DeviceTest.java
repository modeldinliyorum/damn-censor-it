package app.censor;

import android.content.Context;
import android.graphics.*;
import android.content.Intent;
import android.net.Uri;
import android.os.StrictMode;
import android.widget.*;
import android.view.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.*;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class DeviceTest {
    private final Context ctx = InstrumentationRegistry.getInstrumentation().getTargetContext();

    @Test public void switchTabsAndOpenPhoto() throws Exception {
        ctx.getSharedPreferences("prefs",0).edit().clear().putBoolean("intro",true).commit();
        try (ActivityScenario<MainActivity> screen = ActivityScenario.launch(MainActivity.class)) {
            screen.onActivity(a -> {
                assertEquals(0,a.cfg.count());
                assertEquals(0,a.cfg.mode);
                a.tabs[1].performClick();
                assertEquals(1,a.tab);
                a.tabs[2].performClick();
                assertEquals(2,a.tab);
            });
        }
        File test = new File(ctx.getCacheDir(),"test.png");
        Bitmap sample=Bitmap.createBitmap(240,320,Bitmap.Config.ARGB_8888);
        sample.eraseColor(Color.CYAN);
        try(OutputStream out=new FileOutputStream(test)) {
            assertTrue(sample.compress(Bitmap.CompressFormat.PNG,100,out));
        }
        Intent intent = new Intent(ctx,EditorActivity.class).setData(Uri.fromFile(test))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        StrictMode.VmPolicy old=StrictMode.getVmPolicy();
        StrictMode.setVmPolicy(new StrictMode.VmPolicy.Builder().build());
        try(ActivityScenario<EditorActivity> edit=ActivityScenario.launch(intent)) {
            boolean[] loaded={false};
            for(int i=0;i<60 && !loaded[0];i++){
                Thread.sleep(100);
                edit.onActivity(a->loaded[0]=ready(a.getWindow().getDecorView()));
            }
            assertTrue("The editor did not enable drawing",loaded[0]);
        } finally { StrictMode.setVmPolicy(old); test.delete(); }
    }
    private boolean ready(View v) {
        if(v instanceof TextView && ((TextView)v).getText().toString().contains("Çiz") && v.isEnabled()) return true;
        if(v instanceof ViewGroup){
            ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++)if(ready(group.getChildAt(i))) return true;
        }
        return false;
    }

    @Test public void runBothBundledModelsOffline() {
        Settings s = new Settings(ctx);
        java.util.Arrays.fill(s.enabled,true);
        Bitmap black = Bitmap.createBitmap(360,640,Bitmap.Config.ARGB_8888);
        black.eraseColor(Color.BLACK);
        for(boolean photo:new boolean[]{false,true}) {
            try(Detector detector=new Detector(ctx,s,photo)){
                assertTrue(detector.detect(black).isEmpty());
                assertFalse(black.isRecycled());
            }
        }
    }
}
