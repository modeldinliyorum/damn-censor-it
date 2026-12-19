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
        Settings settings=new Settings(ctx);
        settings.enabled[0]=true;
        settings.save();
        try(InputStream in=InstrumentationRegistry.getInstrumentation().getContext()
                .getAssets().open("portrait.jpg"); OutputStream out=new FileOutputStream(test)){
            byte[] buffer=new byte[8192];
            int count;
            while((count=in.read(buffer))!=-1) out.write(buffer,0,count);
        }
        Intent intent = new Intent(ctx,EditorActivity.class).setData(Uri.fromFile(test))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        StrictMode.VmPolicy old=StrictMode.getVmPolicy();
        StrictMode.setVmPolicy(new StrictMode.VmPolicy.Builder().build());
        try(ActivityScenario<EditorActivity> edit=ActivityScenario.launch(intent)) {
            boolean[] loaded={false};
            for(int i=0;i<250 && !loaded[0];i++){
                Thread.sleep(100);
                edit.onActivity(a->loaded[0]=ready(a.getWindow().getDecorView()));
            }
            assertTrue("The editor did not enable saving automatically",loaded[0]);
        } finally { StrictMode.setVmPolicy(old); test.delete(); }
    }
    private boolean ready(View v) {
        if(v instanceof TextView && ((TextView)v).getText().toString().equals("Save copy") && v.isEnabled()) return true;
        if(v instanceof ViewGroup){
            ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++)if(ready(group.getChildAt(i))) return true;
        }
        return false;
    }

    @Test public void projectedMasksDoNotBlinkOnTheirOwnFeedback() throws Exception {
        Settings s=new Settings(ctx);
        java.util.Arrays.fill(s.enabled,false);
        s.enabled[0]=true;
        Bitmap portrait;
        try(InputStream in=InstrumentationRegistry.getInstrumentation().getContext()
                .getAssets().open("portrait.jpg")){
            portrait=BitmapFactory.decodeStream(in);
        }
        int w=420,h=Math.round(w*portrait.getHeight()/(float)portrait.getWidth());
        Bitmap screen=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        Canvas c=new Canvas(screen);
        Rect area=new Rect(0,0,w,h);
        for(int style=0;style<4;style++){
            s.styles[0]=style;
            try(Detector detector=new Detector(ctx,s,false)){
                LiveFrames frames=new LiveFrames(ctx,s,detector,w,h);
                Bitmap[] top={null};
                for(int i=0;i<16;i++){
                    c.drawBitmap(portrait,null,area,null);
                    if(top[0]!=null) c.drawBitmap(top[0],0,0,null);
                    frames.acceptFrame(screen,b->top[0]=b);
                    assertNotNull("Missing overlay, style "+style+" frame "+i,top[0]);
                }
                screen.eraseColor(Color.BLACK);
                frames.acceptFrame(screen,b->top[0]=b);
                if(top[0]!=null) {
                    Thread.sleep(800);
                    frames.acceptFrame(screen,b->top[0]=b);
                }
                assertNull("Mask stayed after scene change",top[0]);
            }
        }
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
