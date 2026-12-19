package app.censor;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.*;
import android.util.DisplayMetrics;
import android.view.Display;
import android.widget.Toast;

public final class LiveService extends Service {
    private static final String CHANNEL = "live";
    private static final String STOP = "stop", TOGGLE = "toggle";
    private static final int NOTIFICATION = 120;
    private static volatile LiveService current;
    private volatile boolean suspended;
    private volatile int generation;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Handler worker;
    private MediaProjection projection;
    private VirtualDisplay display;
    private ImageReader reader;
    private LiveFrames frames;
    private Detector detector;
    private int width, height;
    private boolean listening;

    public static boolean running() { return current != null; }
    public static boolean paused() {
        LiveService service = current;
        return service != null && service.suspended;
    }
    public static void start(Context context, int code, Intent data) {
        context.startForegroundService(new Intent(context, LiveService.class)
                .putExtra("code", code).putExtra("data", data));
    }
    public static void stop(Context context) {
        context.stopService(new Intent(context, LiveService.class));
    }
    public static void toggle(Context context) {
        LiveService service = current;
        if (service != null) service.main.post(service::toggleCapture);
    }

    private final BroadcastReceiver lockReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { stopSelf(); }
    };
    private final MediaProjection.Callback callback = new MediaProjection.Callback() {
        @Override public void onStop() { if (current == LiveService.this) stopSelf(); }
        @Override public void onCapturedContentResize(int w, int h) {
            if (current == LiveService.this && !suspended && (w != width || h != height)) {
                DisplayMetrics metrics = metrics();
                if (width != metrics.widthPixels || height != metrics.heightPixels) reconfigure();
            }
        }
    };

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int id) {
        if (intent == null || STOP.equals(intent.getAction())) {
            stopSelf();
        } else if (TOGGLE.equals(intent.getAction())) {
            if (current == this) toggleCapture(); else stopSelf();
        } else if (current == null) {
            try {
                NotificationManager notifications = getSystemService(NotificationManager.class);
                notifications.createNotificationChannel(new NotificationChannel(
                        CHANNEL, "Live masking", NotificationManager.IMPORTANCE_LOW));
                startForeground(NOTIFICATION, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
                if (!OverlayService.ready()) throw new IllegalStateException();
                Intent data = intent.getParcelableExtra("data");
                projection = getSystemService(MediaProjectionManager.class)
                        .getMediaProjection(intent.getIntExtra("code", 0), data);
                projection.registerCallback(callback, main);
                IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
                if (Build.VERSION.SDK_INT >= 33) registerReceiver(lockReceiver, filter, RECEIVER_NOT_EXPORTED);
                else registerReceiver(lockReceiver, filter);
                listening = true;
                HandlerThread thread = new HandlerThread("CensorFrames");
                thread.start();
                worker = new Handler(thread.getLooper());
                current = this;
                reconfigure();
            } catch (RuntimeException ex) {
                fail("Screen sharing could not start. Check permissions.");
            }
        }
        return START_NOT_STICKY;
    }

    private Notification notification() {
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("Damn, CENSOR IT!")
                .setContentText(suspended ? "Live masking paused" : "Live masking active")
                .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
                .addAction(action(TOGGLE, suspended ? "Resume" : "Pause"))
                .addAction(action(STOP, "Stop")).build();
    }
    private Notification.Action action(String action, String label) {
        PendingIntent intent = PendingIntent.getService(this, 0,
                new Intent(this, LiveService.class).setAction(action), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Action.Builder(null, label, intent).build();
    }
    private void fail(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        stopSelf();
    }
    private void toggleCapture() {
        if (current != this) return;
        suspended = !suspended;
        reconfigure();
        getSystemService(NotificationManager.class).notify(NOTIFICATION, notification());
    }
    @Override public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        if (current == this && !suspended) reconfigure();
    }

    private DisplayMetrics metrics() {
        DisplayMetrics metrics = new DisplayMetrics();
        getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(metrics);
        return metrics;
    }

    private void reconfigure() {
        int token = ++generation;
        OverlayService.clear();
        DisplayMetrics metrics = metrics();
        width = metrics.widthPixels;
        height = metrics.heightPixels;
        worker.post(() -> {
            if (token != generation) return;
            try {
                detach();
                // Invalidate temporal tracking on rotations and refresh settings on resume.
                closeDetector();
                if (suspended || generation != token) return;
                Settings settings = new Settings(this);
                detector = new Detector(this, settings);
                if (generation != token) return;
                float scale = Math.min(1f, 800f / Math.max(metrics.widthPixels, metrics.heightPixels));
                int w = Math.max(2, Math.round(metrics.widthPixels * scale));
                int h = Math.max(2, Math.round(metrics.heightPixels * scale));
                frames = new LiveFrames(this, settings, detector, w, h);
                reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 3);
                reader.setOnImageAvailableListener(r -> capture(r, token), worker);
                if (display == null) {
                    display = projection.createVirtualDisplay("Live masking", w, h, metrics.densityDpi,
                            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader.getSurface(), null, worker);
                    if (display == null) throw new IllegalStateException();
                } else {
                    // A projection token may create only one virtual display on Android 14+.
                    display.resize(w, h, metrics.densityDpi);
                    display.setSurface(reader.getSurface());
                }
            } catch (Exception | LinkageError ex) {
                error(token);
            }
        });
    }

    private void capture(ImageReader source, int token) {
        if (source != reader || token != generation) return;
        try {
            try (Image image = source.acquireLatestImage()) {
                if (image == null) return;
                frames.read(image);
            }
            processLatest(token);
        } catch (Exception | LinkageError ex) {
            error(token);
        }
    }

    private int reviewGeneration;
    private final Runnable review = () -> {
        if (frames == null || suspended || reviewGeneration != generation) return;
        try { processLatest(reviewGeneration); }
        catch (Exception | LinkageError e) { error(reviewGeneration); }
    };

    private void processLatest(int token) throws Exception {
        worker.removeCallbacks(review);
        frames.process(bitmap -> publish(bitmap, token));
        if(token==generation && frames.needsReview()){
            reviewGeneration=token;
            worker.postDelayed(review,110);
        }
    }

    private void publish(Bitmap bitmap, int token) {
        main.post(() -> {
            if (token != generation || current != this) return;
            if (!OverlayService.show(bitmap, width, height)) fail("Accessibility overlay unavailable.");
        });
    }
    private void error(int token) {
        main.post(() -> {
            if (token == generation) fail("Analysis stopped. Restart screen sharing.");
        });
    }

    private void detach() {
        worker.removeCallbacks(review);
        if (display != null) {
            try { display.setSurface(null); } catch (RuntimeException stopped) { /* revoked */ }
        }
        if (reader != null) {
            reader.setOnImageAvailableListener(null, null);
            reader.close();
            reader = null;
        }
        frames = null;
    }
    private void closeDetector() {
        if (detector != null) {
            detector.close();
            detector = null;
        }
    }
    @Override public void onDestroy() {
        ++generation;
        if (current == this) current = null;
        OverlayService.clear();
        if (listening) unregisterReceiver(lockReceiver);
        if (projection != null) {
            projection.unregisterCallback(callback);
            projection.stop();
        }
        if (worker != null) worker.post(() -> {
            detach();
            if (display != null) display.release();
            closeDetector();
            worker.getLooper().quitSafely();
        });
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }
}
