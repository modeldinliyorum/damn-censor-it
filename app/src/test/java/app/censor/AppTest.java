package app.censor;

import android.content.Context;
import android.graphics.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 32)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AppTest {
    private final Context ctx = RuntimeEnvironment.getApplication();
    @Before public void reset() {
        ctx.getSharedPreferences("prefs", 0).edit().clear().commit();
    }
    @Test public void initialChoiceAndModes() {
        Settings s = new Settings(ctx);
        assertEquals(0, s.mode);
        assertArrayEquals(new boolean[10],s.enabled);
        for(int m=2; m>=0; m--) {
            s.mode=m;
            s.enabled[6]=true;
            s.styles[6]=2;
            s.save();
            Settings stored = new Settings(ctx);
            assertEquals(m,stored.mode);
            assertTrue(stored.enabled[6]);
            assertFalse(stored.enabled[7]);
            assertEquals(2,stored.styles[6]);
        }
    }
    @Test public void allStampsCoverWideRegionsWithoutOverflow() {
        Bitmap b = Bitmap.createBitmap(300,100,Bitmap.Config.ARGB_8888);
        MaskPainter p = new MaskPainter(ctx);
        for(int i=0;i<3;i++) {
            b.eraseColor(Color.WHITE);
            p.draw(new Canvas(b), b, new RectF(0,0,300,100),
                   Collections.singletonList(new Mask(0,new RectF(.1f,.2f,.9f,.8f),i)),15);
            assertNotEquals(Color.BLACK,b.getPixel(31,50));
            assertNotEquals(Color.WHITE,b.getPixel(31,50));
            assertEquals(Color.BLACK,b.getPixel(52,50));
            assertEquals(Color.WHITE,b.getPixel(10,50));
        }
    }
    @Test public void blurMixesPixelsAndRespectsBounds() {
        Bitmap b = Bitmap.createBitmap(100,100,Bitmap.Config.ARGB_8888);
        for (int x=0;x<100;x++) for(int y=0;y<100;y++)
            b.setPixel(x,y,x%2==0?Color.BLACK:Color.WHITE);
        new MaskPainter(ctx).draw(new Canvas(b),b,new RectF(0,0,100,100),
            Collections.singletonList(new Mask(0,new RectF(.1f,.1f,.9f,.9f),3)),15);
        assertEquals(Color.BLACK,b.getPixel(0,0));
        assertTrue(Math.abs(Color.red(b.getPixel(50,50))-Color.red(b.getPixel(51,50)))<40);
    }
    @Test public void settingsUpgradeDoesNotReassignMaleChest() {
        ctx.getSharedPreferences("prefs",0).edit().putBoolean("enabled8",true)
            .putBoolean("enabled10",true).putInt("style10",1).commit();
        Settings s=new Settings(ctx);
        assertFalse(s.enabled[7]);
        assertFalse(s.enabled[8]);
        assertTrue(s.enabled[9]);
        assertEquals(1,new Settings(ctx).styles[9]);
    }
    @Test public void masksFollowMotionAndSurviveOcclusionUntilCut() {
        int w=120, h=160;
        int[] pixels=new int[w*h], moved=new int[w*h];
        Random rng=new Random(7);
        for(int i=0;i<pixels.length;i++) pixels[i]=Color.rgb(rng.nextInt(256),rng.nextInt(256),rng.nextInt(256));
        MaskTracker tracker=new MaskTracker(w,h);
        Mask face=new Mask(0,new RectF(.3f,.3f,.7f,.6f),0);
        tracker.update(Collections.singletonList(face),pixels,0,false,false);
        List<Mask> empty=Collections.emptyList();
        for(int i=0;i<20;i++)
            assertEquals(1,tracker.update(empty,pixels,1000L*i,false,false).size());
        System.arraycopy(pixels,0,moved,12*w,w*(h-12));
        List<Mask> next=tracker.update(empty,moved,21000L,false,false);
        assertEquals(1,next.size());
        assertEquals(.375f,next.get(0).rect.top,.01f);
        assertTrue(tracker.update(empty,new int[w*h],21100L,false,true).isEmpty());
    }
    @Test public void oneMissNeverDropsAnUnrelatedFace() {
        MaskTracker tracker=new MaskTracker(100,100);
        Mask a=new Mask(0,new RectF(.1f,.1f,.3f,.3f),0);
        Mask b=new Mask(0,new RectF(.6f,.6f,.8f,.8f),0);
        int[] pixels=new int[10000];
        tracker.update(Arrays.asList(a,b),pixels,0,false,false);
        Arrays.fill(pixels,Color.WHITE);
        assertEquals(2,tracker.update(Collections.singletonList(a),pixels,50,false,false).size());
        assertEquals(1,tracker.update(Collections.singletonList(a),pixels,1200,false,false).size());
    }
    @Test public void mainScreenOpens() {
        assertNotNull(Robolectric.buildActivity(MainActivity.class).setup().get().getWindow());
    }
}
