package app.censor;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.view.*;
import android.widget.*;

import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Image coordinates remain normalized across preview, rotation and export. */
public final class EditorActivity extends Activity {
    private static final int BG = 0xff111315, WHITE = 0xfff5f5ee, LIME = 0xffd7ff52,
            MUTED = 0xffa8aba4;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ArrayDeque<List<Mask>> history = new ArrayDeque<>();
    private List<Mask> masks = new ArrayList<>();
    private int selected = -1, style;
    private boolean busy = true, drawing, dirty;
    private boolean editing, detectionFailed, retried;
    private TextView edit, retry;
    private LinearLayout tools, styles;
    private Settings settings;
    private Uri input;
    private MaskPainter painter;
    private Stage stage;
    private Bitmap photo;
    private TextView message, save, undo, add, remove, next;
    private TextView[] choices;
    private ProgressBar progress;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        input = getIntent().getData();
        if (input == null) { finish(); return; }
        settings = new Settings(this);
        if (settings.count() == 0) {
            toast("Select a region before choosing a photo.");
            finish();
            return;
        }
        for (int i=0; i<settings.enabled.length; i++) {
            if (settings.enabled[i]) { style = settings.styles[i]; break; }
        }
        painter = new MaskPainter(this);
        if (android.os.Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        LinearLayout page = row();
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(BG);
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            page.setOnApplyWindowInsetsListener((v, i) -> {
                Insets in = i.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                v.setPadding(in.left, in.top, in.right, in.bottom);
                return i;
            });
        }
        LinearLayout top = row();
        top.setPadding(dp(10), dp(5), dp(10), dp(5));
        top.addView(button("Back", v -> onBackPressed()));
        TextView title = label("Photo", 17, WHITE);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        top.addView(title, weight());
        save = button("Save copy", v -> export());
        tint(save, true);
        top.addView(save);
        page.addView(top);
        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(Color.BLACK);
        stage = new Stage();
        frame.addView(stage);
        progress = new ProgressBar(this);
        frame.addView(progress, new FrameLayout.LayoutParams(dp(40),dp(40),Gravity.CENTER));
        page.addView(frame, new LinearLayout.LayoutParams(-1, 0, 1));
        message = label("Opening photo…", 13, MUTED);
        message.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        message.setPadding(dp(8),dp(6),dp(8),dp(6));
        page.addView(message);
        LinearLayout actions = row();
        edit = button("Edit masks", v -> {
            editing = !editing;
            selected = -1;
            drawing = false;
            refresh();
        });
        retry = button("Retry scan", v -> {
            if (busy || !masks.isEmpty()) return;
            busy = true;
            retried = true;
            message.setText("Scanning with higher sensitivity…");
            refresh();
            worker.execute(() -> load(null));
        });
        actions.addView(retry,weight());
        actions.addView(edit,weight());
        page.addView(actions);
        tools = row();
        add = button("＋ Draw", v -> {
            drawing = !drawing;
            if (drawing) selected = -1;
            refresh();
        });
        next = button("Mask", v -> {
            selected = (selected + 1) % masks.size();
            drawing = false;
            refresh();
        });
        next.setContentDescription("Select next mask");
        undo = button("Undo", v -> {
            masks = history.pop();
            selected = masks.size() - 1;
            drawing = false;
            dirty = true;
            refresh();
        });
        remove = button("Delete", v -> {
            remember(copy());
            masks.remove(selected);
            selected = Math.min(selected, masks.size()-1);
            drawing = false;
            refresh();
        });
        for (TextView t : new TextView[]{add, next, undo, remove}) tools.addView(t,weight());
        page.addView(tools);
        styles = row();
        styles.setPadding(dp(6),dp(2),dp(6),dp(8));
        choices = new TextView[4];
        String[] names = {"BETA","LOSER","SHHH","Blur"};
        for (int i = 0; i < 4; i++) {
            int index = i;
            choices[i] = button(names[i], v -> {
                if (selected >= 0 && masks.get(selected).style != index) {
                    remember(copy());
                    masks.get(selected).style = index;
                }
                style = index;
                refresh();
            });
            styles.addView(choices[i], weight());
        }
        page.addView(styles);
        setContentView(page);
        refresh();
        worker.execute(() -> load(state));
    }

    private LinearLayout.LayoutParams weight() {
        return new LinearLayout.LayoutParams(0,-2,1);
    }
    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER);
        return r;
    }
    private int dp(int n) { return Math.round(getResources().getDisplayMetrics().density*n); }
    private TextView label(String s, int size, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setGravity(Gravity.CENTER);
        t.setTextColor(color);
        return t;
    }
    private TextView button(String s, View.OnClickListener action) {
        TextView t = label(s,14,WHITE);
        t.setMinHeight(dp(48));
        t.setPadding(dp(6),dp(4),dp(6),dp(4));
        t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        t.setForeground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x44888888),null,
                new android.graphics.drawable.ColorDrawable(WHITE)));
        t.setFocusable(true);
        t.setOnClickListener(v -> {
            if (stage == null || stage.before == null) action.onClick(v);
        });
        return t;
    }
    private void tint(TextView t, boolean active) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(active ? LIME : BG);
        bg.setCornerRadius(dp(14));
        t.setBackground(bg);
        t.setSelected(active);
        t.setTextColor(active ? BG : WHITE);
    }
    private void enable(View v, boolean on) {
        v.setEnabled(on && !busy);
        v.setAlpha(v.isEnabled() ? 1f : .36f);
    }
    private void refresh() {
        if (selected >= 0) style = masks.get(selected).style;
        enable(save,!masks.isEmpty());
        tools.setVisibility(editing ? View.VISIBLE : View.GONE);
        styles.setVisibility(editing ? View.VISIBLE : View.GONE);
        edit.setText(editing ? "Done" : "Edit masks");
        enable(edit,true);
        retry.setVisibility(!busy && !editing && masks.isEmpty() && (!retried || detectionFailed)
                ? View.VISIBLE : View.GONE);
        tint(retry,true);
        enable(undo,!history.isEmpty());
        enable(remove,selected >= 0);
        enable(next,!masks.isEmpty());
        enable(add,true);
        tint(add,drawing);
        next.setText((selected < 0 ? "–" : Integer.toString(selected+1)) + " / " + masks.size());
        for (int i = 0; i < choices.length; i++) {
            tint(choices[i],style == i);
            enable(choices[i],true);
        }
        progress.setVisibility(busy ? View.VISIBLE : View.GONE);
        if (!busy) {
            if (!editing) {
                if (!masks.isEmpty()) message.setText(masks.size() +
                        (masks.size()==1 ? " mask applied." : " masks applied.") + " Review before saving.");
                else if (detectionFailed) message.setText("Scan failed. Retry or edit masks manually.");
                else if (retried) message.setText("No matches at higher sensitivity. Edit masks or try another photo.");
                else if (dirty) message.setText("All masks removed. Retry or edit masks.");
                else message.setText("No selected regions found. Retry with higher sensitivity.");
            } else if (drawing) message.setText("Draw mode · Drag across the photo to add a mask.");
            else if (masks.isEmpty()) message.setText("Tap Draw to add a mask.");
            else if (selected < 0) message.setText("Select a mask or tap Draw to add one.");
            else message.setText("Drag to move. Drag a corner to resize.");
        }
        stage.invalidate();
    }
    private List<Mask> copy() {
        List<Mask> result = new ArrayList<>();
        for (Mask m : masks) result.add(new Mask(m.region,new RectF(m.rect),m.style));
        return result;
    }
    private void remember(List<Mask> before) {
        dirty = true;
        if (history.size() >= 40) history.removeLast();
        history.push(before);
    }

    @Override public void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (photo == null) return;
        float[] values = new float[masks.size()*6];
        int k=0;
        for (Mask m : masks) {
            values[k++]=m.region; values[k++]=m.style;
            values[k++]=m.rect.left; values[k++]=m.rect.top;
            values[k++]=m.rect.right; values[k++]=m.rect.bottom;
        }
        state.putFloatArray("areas",values);
        state.putBoolean("dirty",dirty);
        state.putBoolean("retried",retried);
        state.putBoolean("failed",detectionFailed);
    }
    // ImageDecoder applies EXIF orientation before displaying or exporting.
    private Bitmap decode(boolean full, boolean[] reduced) throws IOException {
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(), input),
                (decoder, info, src) -> {
                    decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                    decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB));
                    decoder.setMutableRequired(full);
                    int w = info.getSize().getWidth(), h = info.getSize().getHeight();
                    long budget = full ? Math.min(24000000L,Runtime.getRuntime().maxMemory()/12) : 3000000L;
                    double scale = Math.min(Math.sqrt(budget / ((double)w*h)),
                            (full ? 8192d : 2048d)/Math.max(w,h));
                    if (scale < 1) {
                        reduced[0] = true;
                        decoder.setTargetSize(Math.max(1,(int)(w*scale)),Math.max(1,(int)(h*scale)));
                    }
                });
    }
    private void load(Bundle state) {
        try {
            Bitmap image = photo == null ? decode(false,new boolean[1]) : photo;
            List<Mask> result = new ArrayList<>();
            float[] values = state == null ? null : state.getFloatArray("areas");
            boolean failed = state != null && state.getBoolean("failed");
            if (values != null) {
                for (int k=0;k<values.length;k+=6) result.add(new Mask((int)values[k],
                        new RectF(values[k+2],values[k+3],values[k+4],values[k+5]),(int)values[k+1]));
            } else {
                boolean detect = false;
                for (boolean enabled : settings.enabled) detect |= enabled;
                if (detect) {
                    Settings scan = new Settings(this);
                    System.arraycopy(settings.enabled,0,scan.enabled,0,settings.enabled.length);
                    System.arraycopy(settings.styles,0,scan.styles,0,settings.styles.length);
                    scan.margin = settings.margin;
                    scan.confidence = retried ? Math.max(1,Math.min(30,settings.confidence*2/3))
                            : settings.confidence;
                    if (!retried) runOnUiThread(() -> message.setText("Scanning selected regions…"));
                    try {
                        Detector detector = new Detector(this,scan,true);
                        try { result.addAll(detector.detect(image)); }
                        finally { detector.close(); }
                    } catch (Exception | LinkageError | OutOfMemoryError e) { failed = true; }
                }
            }
            boolean warn = failed;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                photo = image;
                masks = result;
                dirty = state != null && state.getBoolean("dirty");
                if (state != null) retried = state.getBoolean("retried");
                detectionFailed = warn;
                editing = drawing = false;
                selected = -1;
                busy = false;
                refresh();
                if (warn) toast("Automatic detection failed. Retry or use Edit masks.");
            });
        } catch (Exception | OutOfMemoryError e) {
            runOnUiThread(() -> { toast("Unable to open this photo. Try another image."); finish(); });
        }
    }

    private void export() {
        if (busy || masks.isEmpty()) return;
        busy = true;
        selected = -1;
        refresh();
        message.setText("Saving a copy…");
        List<Mask> snapshot = copy();
        worker.execute(() -> {
            Bitmap output = null;
            String status;
            boolean success = false;
            try {
                boolean[] reduced = {false};
                output = decode(true,reduced);
                new MaskPainter(this).draw(new Canvas(output),output,
                        new RectF(0,0,output.getWidth(),output.getHeight()),snapshot,settings.blur);
                writeCopy(output);
                success = true;
                status = "Saved to Pictures / CENSOR IT." +
                        (reduced[0] ? " Resized to fit available memory." : "");
            } catch (Exception | OutOfMemoryError e) {
                status = "Could not save. Check available storage.";
            } finally {
                if (output != null) output.recycle();
            }
            String result = status;
            boolean saved = success;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                busy = false;
                if (saved) dirty = false;
                refresh();
                toast(result);
            });
        });
    }
    private void writeCopy(Bitmap output) throws IOException {
        ContentValues values = new ContentValues();
        values.put(MediaStore.Images.Media.DISPLAY_NAME, "CENSOR_"+System.currentTimeMillis()+".png");
        values.put(MediaStore.Images.Media.MIME_TYPE,"image/png");
        values.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES+"/CENSOR IT");
        values.put(MediaStore.Images.Media.IS_PENDING,1);
        ContentResolver resolver = getContentResolver();
        Uri dest = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values);
        if (dest == null) throw new IOException();
        boolean committed = false;
        try {
            try (OutputStream out = resolver.openOutputStream(dest)) {
                if (out == null || !output.compress(Bitmap.CompressFormat.PNG,100,out)) throw new IOException();
            }
            values.clear();
            values.put(MediaStore.Images.Media.IS_PENDING,0);
            if (resolver.update(dest,values,null,null) < 1) throw new IOException();
            committed = true;
        } finally {
            if (!committed) resolver.delete(dest,null,null);
        }
    }
    private void toast(String text) { Toast.makeText(this,text,Toast.LENGTH_LONG).show(); }
    @Override public void onBackPressed() {
        if (photo != null && busy) { toast("Please wait for processing to finish."); return; }
        if (editing) { editing = drawing = false; selected = -1; refresh(); return; }
        if (!dirty) { finish(); return; }
        new AlertDialog.Builder(this).setTitle("Discard changes?")
                .setMessage("You’ll lose any unsaved edits.")
                .setNegativeButton("Keep editing",null)
                .setPositiveButton("Discard",(d,which) -> finish()).show();
    }
    @Override public void onDestroy() {
        worker.shutdown();
        super.onDestroy();
    }

    private final class Stage extends View {
        private final RectF area = new RectF();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private List<Mask> before;
        private float startX, startY;
        private int corner = -1;
        private boolean creating;
        Stage() {
            super(EditorActivity.this);
            setContentDescription("Photo preview and masks");
            setClickable(true);
        }
        private RectF screen(RectF unit) {
            return new RectF(area.left+unit.left*area.width(),area.top+unit.top*area.height(),
                    area.left+unit.right*area.width(),area.top+unit.bottom*area.height());
        }
        private float x(RectF r, int n) { return (n&1)==0 ? r.left : r.right; }
        private float y(RectF r, int n) { return n<2 ? r.top : r.bottom; }
        @Override protected void onDraw(Canvas c) {
            if (photo == null || getWidth()==0 || getHeight()==0) return;
            float scale = Math.min((float)getWidth()/photo.getWidth(),(float)getHeight()/photo.getHeight());
            float dx = (getWidth()-photo.getWidth()*scale)/2, dy = (getHeight()-photo.getHeight()*scale)/2;
            area.set(dx,dy,getWidth()-dx,getHeight()-dy);
            c.drawBitmap(photo,null,area,paint);
            int checkpoint = c.save();
            c.clipRect(area);
            if (selected >= 0 && masks.get(selected).rect.isEmpty()) {
                List<Mask> visible = new ArrayList<>(masks);
                visible.remove(selected);
                painter.draw(c,photo,area,visible,settings.blur);
            } else {
                painter.draw(c,photo,area,masks,settings.blur);
            }
            c.restoreToCount(checkpoint);
            if (selected < 0) return;
            RectF r = screen(masks.get(selected).rect);
            paint.setColor(LIME);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(2));
            c.drawRect(r,paint);
            paint.setStyle(Paint.Style.FILL);
            for (int i=0;i<4;i++) c.drawCircle(x(r,i),y(r,i),dp(5),paint);
        }
        private float clamp(float a,float lo,float hi) { return Math.min(hi,Math.max(lo,a)); }
        private int hitCorner(float x,float y) {
            if (selected < 0) return -1;
            RectF r = screen(masks.get(selected).rect);
            int hit = -1;
            double best = Math.min(dp(22),Math.max(dp(7),Math.min(r.width(),r.height())*.48f));
            for (int i=0;i<4;i++) {
                double d = Math.hypot(x-x(r,i),y-y(r,i));
                if (d < best) { best = d; hit = i; }
            }
            return hit;
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            if (busy || !editing || area.isEmpty()) return false;
            float px = e.getX(), py = e.getY();
            float u = clamp((px-area.left)/area.width(),0,1);
            float v = clamp((py-area.top)/area.height(),0,1);
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    startX = u; startY = v;
                    creating = drawing;
                    corner = creating ? -1 : hitCorner(px,py);
                    if (corner < 0 && !area.contains(px,py)) return false;
                    if (creating) {
                        before = copy();
                        selected = masks.size();
                        masks.add(new Mask(-1,new RectF(u,v,u,v),style));
                    } else {
                        if (corner < 0) {
                            selected = -1;
                            for (int i=masks.size()-1;i>=0;i--) {
                                if (masks.get(i).rect.contains(u,v)) { selected=i; break; }
                            }
                        }
                        if (selected >= 0) before = copy();
                        refresh();
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    if (before != null) {
                        masks = before;
                        before = null;
                        if (creating) selected = -1;
                        refresh();
                    }
                    return true;
                case MotionEvent.ACTION_MOVE:
                case MotionEvent.ACTION_UP:
                    if (before == null) return true;
                    RectF r = masks.get(selected).rect;
                    if (creating) {
                        r.set(startX,startY,u,v);
                        r.sort();
                    } else {
                        RectF from = before.get(selected).rect;
                        if (corner >= 0) {
                            r.set(x(from,3-corner),y(from,3-corner),u,v);
                            r.sort();
                        } else {
                            r.set(from);
                            r.offset(clamp(u-startX,-from.left,1-from.right),
                                    clamp(v-startY,-from.top,1-from.bottom));
                        }
                    }
                    if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                        if ((creating || corner >= 0) &&
                                (r.width()*area.width()<dp(5) || r.height()*area.height()<dp(5))) {
                            masks = before;
                            if (creating) selected = -1;
                        } else if (creating || !r.equals(before.get(selected).rect)) {
                            remember(before);
                            drawing = false;
                        }
                        before = null;
                        refresh();
                        performClick();
                    } else invalidate();
                    return true;
                default: return true;
            }
        }
        @Override public boolean performClick() { super.performClick(); return true; }
    }
}
