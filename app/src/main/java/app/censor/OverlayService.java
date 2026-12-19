package app.censor;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;

/** The service has no window-content, gesture or screenshot capabilities. */
public final class OverlayService extends AccessibilityService {
    private static volatile OverlayService connected;
    private static volatile long lastScroll;
    private static volatile long lastWindow;
    private Layer layer;
    private String foreground;

    public static boolean ready() { return connected != null; }
    static long windowChanged() { return lastWindow; }
    static boolean scrolling() { return SystemClock.uptimeMillis() - lastScroll < 240; }

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        connected = this;
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (!LiveService.running() || LiveService.paused()) return;
        if (event.getEventType() == AccessibilityEvent.TYPE_VIEW_SCROLLED) {
            lastScroll = SystemClock.uptimeMillis();
        } else if(event.getPackageName()!=null) {
            String app=event.getPackageName().toString();
            if(!getPackageName().equals(app) && !app.equals(foreground)){
                if(foreground!=null) lastWindow=SystemClock.uptimeMillis();
                foreground=app;
            }
        }
    }

    @Override public void onInterrupt() { LiveService.stop(this); }

    @Override public boolean onUnbind(Intent intent) {
        disconnect();
        return super.onUnbind(intent);
    }

    @Override public void onDestroy() {
        disconnect();
        super.onDestroy();
    }

    private void disconnect() {
        if (connected == this) {
            connected = null;
            LiveService.stop(this);
        }
        removeLayer();
    }

    // All window operations run on the main looper.
    static boolean show(Bitmap frame, int screenWidth, int screenHeight) {
        OverlayService service = connected;
        if (service == null) return false;
        if (frame == null) {
            service.removeLayer();
            return true;
        }
        if (service.layer == null) {
            WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE |
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE |
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN |
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT);
            params.gravity = Gravity.TOP | Gravity.START;
            params.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            if (android.os.Build.VERSION.SDK_INT >= 30) params.setFitInsetsTypes(0);
            Layer candidate = service.new Layer();
            try {
                service.getSystemService(WindowManager.class).addView(candidate, params);
                service.layer = candidate;
            } catch (RuntimeException unavailable) {
                return false;
            }
        }
        service.layer.pixels = frame;
        service.layer.width = screenWidth;
        service.layer.height = screenHeight;
        service.layer.invalidate();
        return true;
    }

    static void clear() {
        if (connected != null) connected.removeLayer();
    }

    private void removeLayer() {
        if (layer == null) return;
        layer.pixels = null;
        try {
            getSystemService(WindowManager.class).removeViewImmediate(layer);
        } catch (IllegalArgumentException alreadyDetached) {
            // The system may already have removed the accessibility window.
        }
        layer = null;
    }

    private final class Layer extends View {
        Bitmap pixels;
        int width, height;
        final int[] origin = new int[2];
        final Rect dest = new Rect();
        final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);

        Layer() {
            super(OverlayService.this);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        }

        @Override protected void onDraw(Canvas canvas) {
            if (pixels == null) return;
            getLocationOnScreen(origin);
            dest.set(-origin[0], -origin[1], width - origin[0], height - origin[1]);
            canvas.drawBitmap(pixels, null, dest, paint);
        }
    }
}
