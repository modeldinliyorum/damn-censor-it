package app.censor;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PointF;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.SystemClock;

import com.google.mediapipe.framework.image.BitmapImageBuilder;
import com.google.mediapipe.framework.image.MPImage;
import com.google.mediapipe.tasks.components.containers.Detection;
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark;
import com.google.mediapipe.tasks.core.BaseOptions;
import com.google.mediapipe.tasks.vision.core.RunningMode;
import com.google.mediapipe.tasks.vision.facedetector.FaceDetector;
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker;

import java.util.ArrayList;
import java.util.List;

/** Worker-thread confined. Coordinates stay in pixels until final clipping. */
final class Detector implements AutoCloseable {
    private final Settings settings;
    private final boolean photo;
    private final Paint filter = new Paint(Paint.FILTER_BITMAP_FLAG);
    private FaceDetector faces;
    private PoseLandmarker poses;
    private long timestamp;

    Detector(Context context, Settings settings) {
        this(context, settings, false);
    }

    Detector(Context context, Settings settings, boolean photo) {
        this.settings = settings;
        this.photo = photo;
        float confidence = settings.confidence / 100f;
        boolean needPose = false;
        for (int i = 1; i < settings.enabled.length; i++) needPose |= settings.enabled[i];
        try {
            if (on(0) || on(1)) {
                faces = FaceDetector.createFromOptions(context,
                    FaceDetector.FaceDetectorOptions.builder()
                        .setBaseOptions(BaseOptions.builder().setModelAssetPath("face.tflite").build())
                        .setRunningMode(RunningMode.IMAGE)
                        .setMinDetectionConfidence(confidence)
                        .build());
            }
            if (needPose) {
                poses = PoseLandmarker.createFromOptions(context,
                    PoseLandmarker.PoseLandmarkerOptions.builder()
                        .setBaseOptions(BaseOptions.builder().setModelAssetPath("pose.task").build())
                        .setRunningMode(photo ? RunningMode.IMAGE : RunningMode.VIDEO)
                        .setMinPoseDetectionConfidence(confidence)
                        .setMinPosePresenceConfidence(confidence)
                        .setNumPoses(photo ? 8 : 4)
                        .build());
            }
        } catch (RuntimeException | LinkageError e) {
            close();
            throw e;
        }
    }

    private boolean on(int i) { return settings.enabled[i]; }

    // MPImage owns its backing bitmap. Never transfer the editor or overlay's bitmap.
    private MPImage frame(Bitmap source, Rect crop, int maxEdge) {
        float scale = Math.min(1f, maxEdge / (float) Math.max(crop.width(), crop.height()));
        int w = Math.max(1, Math.round(crop.width() * scale));
        int h = Math.max(1, Math.round(crop.height() * scale));
        Bitmap copy = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        new Canvas(copy).drawBitmap(source, crop, new Rect(0, 0, w, h), filter);
        return new BitmapImageBuilder(copy).build();
    }

    List<Mask> detect(Bitmap input) {
        ArrayList<Mask> masks = new ArrayList<>();
        if (faces == null && poses == null) return masks;
        Rect whole = new Rect(0, 0, input.getWidth(), input.getHeight());
        MPImage image = frame(input, whole, poses != null ? 768 : 416);
        try {
            if (faces != null) findFaces(image, whole, whole, masks);
            if (poses != null) {
                timestamp = Math.max(timestamp + 1, SystemClock.uptimeMillis());
                var result = photo ? poses.detect(image) : poses.detectForVideo(image, timestamp);
                for (var person : result.landmarks()) {
                    if (person.size() >= 33) new Body(person, whole, masks).map();
                }
            }
        } finally {
            image.close();
        }

        // Overlapping tiles improve recall for small faces in large group photos.
        if (photo && faces != null && Math.max(whole.width(), whole.height()) >= 480) {
            int w = Math.round(whole.width() * .61f), h = Math.round(whole.height() * .61f);
            for (int x : new int[]{0, whole.width() - w}) {
                for (int y : new int[]{0, whole.height() - h}) {
                    Rect tile = new Rect(x, y, x + w, y + h);
                    MPImage detail = frame(input, tile, 416);
                    try {
                        findFaces(detail, tile, whole, masks);
                    } finally {
                        detail.close();
                    }
                }
            }
        }
        return masks;
    }

    private void findFaces(MPImage image, Rect crop, Rect whole, List<Mask> masks) {
        float sx = crop.width() / (float) image.getWidth();
        float sy = crop.height() / (float) image.getHeight();
        for (Detection face : faces.detect(image).detections()) {
            RectF b = face.boundingBox();
            float x = crop.left + b.centerX() * sx;
            float y = crop.top + b.centerY() * sy;
            boolean head = on(1);
            float rx = b.width() * sx * (head ? .77f : .56f);
            float ry = b.height() * sy;
            add(masks, whole, head ? 1 : 0, new RectF(x - rx, y - ry * (head ? 1.05f : .73f),
                                                    x + rx, y + ry * .61f));
        }
    }

    private void add(List<Mask> masks, Rect whole, int id, RectF box) {
        if (!on(id)) return;
        float margin = settings.margin / 100f;
        box.inset(-box.width() * margin, -box.height() * margin);
        if (!box.intersect(0, 0, whole.width(), whole.height())
                || box.width() < 2 || box.height() < 2) return;
        box.set(box.left / whole.width(), box.top / whole.height(),
                box.right / whole.width(), box.bottom / whole.height());
        if (id <= 1) {
            for (Mask m : masks) {
                if (m.region != id) continue;
                RectF a = m.rect;
                float w = Math.min(a.right, box.right) - Math.max(a.left, box.left);
                float h = Math.min(a.bottom, box.bottom) - Math.max(a.top, box.top);
                if (w > 0 && h > 0 && w * h > .55f *
                        Math.min(a.width() * a.height(), box.width() * box.height())) {
                    a.union(box);
                    return;
                }
            }
        }
        masks.add(new Mask(id, box, settings.styles[id]));
    }

    private static float distance(PointF a, PointF b) {
        return (float) Math.hypot(a.x - b.x, a.y - b.y);
    }

    private static PointF between(PointF a, PointF b, float f) {
        return new PointF(a.x + (b.x - a.x) * f, a.y + (b.y - a.y) * f);
    }

    private static RectF bounds(PointF a, PointF b, float pad) {
        return new RectF(Math.min(a.x,b.x) - pad, Math.min(a.y,b.y) - pad,
                         Math.max(a.x,b.x) + pad, Math.max(a.y,b.y) + pad);
    }

    private final class Body {
        private final PointF[] p = new PointF[33];
        private final boolean[] visible = new boolean[33];
        private final Rect whole;
        private final List<Mask> masks;
        private final PointF shoulders, hips;
        private final float breadth;

        Body(List<NormalizedLandmark> landmarks, Rect whole, List<Mask> masks) {
            this.whole = whole;
            this.masks = masks;
            float threshold = settings.confidence * .007f;
            for (int i = 0; i < p.length; i++) {
                var l = landmarks.get(i);
                p[i] = new PointF(l.x() * whole.width(), l.y() * whole.height());
                visible[i] = l.visibility().orElse(1f) >= threshold
                        && l.presence().orElse(1f) >= threshold;
            }
            shoulders = between(p[11], p[12], .5f);
            hips = between(p[23], p[24], .5f);
            // Torso length gives side views a non-zero thickness.
            breadth = Math.max(distance(p[11], p[12]),
                      Math.max(distance(p[23], p[24]), distance(shoulders, hips) * .59f));
        }

        void map() {
            if (!(breadth >= 4 && breadth < Math.max(whole.width(), whole.height()) * 2)) return;
            boolean upper = visible[11] || visible[12];
            boolean lower = visible[23] || visible[24];
            if (on(1) && upper) {
                PointF center = (visible[7] && visible[8]) ? between(p[7],p[8],.5f)
                        : visible[0] ? p[0] : between(shoulders, hips, -.34f);
                float radius = Math.max(breadth * .34f, distance(p[7], p[8]) * .86f);
                add(masks, whole, 1, bounds(center, center, radius));
            }
            if (upper || lower) band(2, -.03f, 1.02f, .11f);
            // These are anatomical candidates only. Pose landmarks have no sex label.
            if (lower) {
                band(6, .54f, .83f, .085f);
                band(9, .83f, 1.24f, .13f);
            }
            if (upper) band(on(7) ? 7 : 8, .06f, .47f, .08f);

            for (int s = 0; s < 2; s++) {
                limb(3, 11+s, 13+s, .145f);
                limb(3, 13+s, 15+s, .11f);
                limb(on(4) ? 4 : 10, 23+s, 25+s, .185f);
                limb(4, 25+s, 27+s, .135f);
                limb(5, 29+s, 31+s, .115f);
            }
        }

        void band(int id, float from, float to, float pad) {
            if (!on(id)) return;
            RectF box = bounds(between(p[11], p[23], from), between(p[12], p[24], from),
                               breadth * pad);
            box.union(bounds(between(p[11], p[23], to), between(p[12], p[24], to),
                             breadth * pad));
            // Expand across the torso even where shoulder joints project onto each other.
            float dx = hips.x - shoulders.x, dy = hips.y - shoulders.y;
            float length = Math.max(1, distance(shoulders, hips));
            float extraX = Math.max(0, (breadth * .86f * Math.abs(dy) / length - box.width()) / 2);
            float extraY = Math.max(0, (breadth * .86f * Math.abs(dx) / length - box.height()) / 2);
            box.inset(-extraX, -extraY);
            add(masks, whole, id, box);
        }

        void limb(int id, int a, int b, float pad) {
            if (on(id) && (visible[a] || visible[b])) {
                add(masks, whole, id, bounds(p[a], p[b], breadth * pad));
            }
        }
    }

    @Override public void close() {
        try {
            if (poses != null) poses.close();
        } finally {
            poses = null;
            if (faces != null) faces.close();
            faces = null;
        }
    }
}
