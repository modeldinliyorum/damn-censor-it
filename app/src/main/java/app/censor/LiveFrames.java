package app.censor;

import android.content.Context;
import android.graphics.*;
import android.media.Image;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.function.Consumer;

/** All state is confined to the capture worker. Never write a displayed bitmap again. */
final class LiveFrames {
    private final Settings settings;
    private final Detector detector;
    private final MaskPainter painter;
    private final int w, h;
    private final RectF bounds;
    private final Bitmap input, previous;
    private final Canvas inputCanvas, previousCanvas;
    private Bitmap overlay, guard;
    private ByteBuffer packed;
    private List<Mask> masks = java.util.Collections.emptyList();
    private final int[] pixels;
    private final MaskTracker tracker;
    private long window;
    private int scans;
    boolean needsReview(){ return tracker.needsReview() || (masks.isEmpty() && scans<8 &&
        (settings.enabled[0] || settings.enabled[1])); }

    private long lastChange;
    private boolean initialized;

    LiveFrames(Context context, Settings settings, Detector detector, int w, int h) {
        this.settings = settings;
        this.detector = detector;
        this.painter = new MaskPainter(context);
        this.w = w;
        this.h = h;
        tracker = new MaskTracker(w,h);
        pixels = new int[w*h];
        bounds = new RectF(0, 0, w, h);
        input = blank();
        previous = blank();
        inputCanvas = new Canvas(input);
        previousCanvas = new Canvas(previous);
    }
    private Bitmap blank() { return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); }

    void acceptFrame(Bitmap frame,Consumer<Bitmap> publish) throws Exception {
        inputCanvas.drawBitmap(frame,null,bounds,null);
        process(publish);
    }

    void read(Image image) {
        Image.Plane plane = image.getPlanes()[0];
        ByteBuffer raw = plane.getBuffer();
        int stride = plane.getRowStride();
        int bytes = 4 * w;
        if (plane.getPixelStride() != 4) throw new IllegalStateException();
        if (stride == bytes) {
            input.copyPixelsFromBuffer(raw);
            return;
        }
        // Last-row padding is not guaranteed to be mapped.
        if (packed == null) packed = ByteBuffer.allocateDirect(bytes * h);
        packed.clear();
        int offset = raw.position();
        for (int y = 0; y < h; y++) {
            int start = offset + y * stride;
            raw.limit(start + bytes).position(start);
            packed.put(raw);
        }
        packed.flip();
        input.copyPixelsFromBuffer(packed);
    }

    void process(Consumer<Bitmap> publish) throws Exception {
        long nextWindow = OverlayService.windowChanged();
        boolean first = !initialized || window != nextWindow;
        // A fullscreen projection can mirror our own short-lived transition cover.
        if (guard != null && difference(guard) < .015f) return;
        guard = null;
        if (!first && overlay != null) {
            for (Mask mask : masks) restoreOcclusion(mask.rect);
        }
        input.getPixels(pixels,0,w,0,0,w,h);
        float delta = first ? 1f : difference(previous);
        if(delta==0 && !needsReview()) return;
        if(delta>0) scans=0;
        scans++;
        long now=android.os.SystemClock.uptimeMillis();
        boolean cover = delta>0 && (first || now-lastChange>150) && (settings.mode == 1 && delta > .008f ||
                settings.mode == 2 && (delta > .24f || OverlayService.scrolling()));
        if (cover) {
            lastChange=now;
            guard = blank();
            painter.blur(new Canvas(guard), input, bounds, Math.max(20, settings.blur));
            publish.accept(guard);
        }
        window = nextWindow;
        initialized = true;
        previousCanvas.drawBitmap(input, 0, 0, null);
        List<Mask> detected=detector.detect(input);
        masks=tracker.update(detected,pixels,now,first,!first && delta>.65f);
        if(masks.isEmpty() && !cover && overlay==null) return;
        if (!masks.isEmpty()) {
            overlay = blank();
            painter.draw(new Canvas(overlay), input, bounds, masks, settings.blur);
            publish.accept(overlay);
        } else if (overlay != null || cover) {
            overlay = null;
            publish.accept(null);
        }
    }

    // Reuse the last clean patch only when the captured pixels look like the painted
    // mask AND the visible area immediately around it remains stable. Otherwise the
    // next detection must rediscover the subject rather than perpetuate a stale box.
    private void restoreOcclusion(RectF box) {
        Rect rect = new Rect(Math.max(0, (int) (box.left*w)), Math.max(0, (int) (box.top*h)),
                Math.min(w, (int) Math.ceil(box.right*w)), Math.min(h, (int) Math.ceil(box.bottom*h)));
        if (rect.isEmpty()) return;
        int inside = 0, matches = 0, outside = 0, changed = 0;
        int step = Math.max(3, Math.min(rect.width(), rect.height()) / 9);
        for (int y = Math.max(0, rect.top - 2*step); y < Math.min(h, rect.bottom + 2*step); y += step) {
            for (int x = Math.max(0, rect.left - 2*step); x < Math.min(w, rect.right + 2*step); x += step) {
                int drawn = overlay.getPixel(x,y);
                int pixel = input.getPixel(x,y);
                if (Color.alpha(drawn) > 240 && rect.contains(x,y)) {
                    inside++;
                    if (distance(pixel, drawn) < 78) matches++;
                } else if (Color.alpha(drawn) == 0) {
                    outside++;
                    if (distance(pixel, previous.getPixel(x,y)) > 90) changed++;
                }
            }
        }
        if (inside > 0 && matches > inside * .67f && changed <= outside * .06f) {
            inputCanvas.drawBitmap(previous, rect, rect, null);
        }
    }
    private float difference(Bitmap reference) {
        int changed = 0, total = 0;
        for (int y = 2; y < h; y += 9) {
            for (int x = 2; x < w; x += 9) {
                total++;
                if (distance(input.getPixel(x,y), reference.getPixel(x,y)) > 60) changed++;
            }
        }
        return changed / (float) Math.max(1, total);
    }
    private static int distance(int a, int b) {
        return Math.abs(Color.red(a)-Color.red(b)) + Math.abs(Color.green(a)-Color.green(b)) +
                Math.abs(Color.blue(a)-Color.blue(b));
    }
}
