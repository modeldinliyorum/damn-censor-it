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
        assertArrayEquals(new boolean[11],s.enabled);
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
            assertEquals(Color.BLACK,b.getPixel(35,50));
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
    @Test public void mainScreenOpens() {
        assertNotNull(Robolectric.buildActivity(MainActivity.class).setup().get().getWindow());
    }
}
