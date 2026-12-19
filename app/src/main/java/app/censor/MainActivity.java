package app.censor;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.*;
import android.media.projection.*;
import android.os.*;
import android.provider.MediaStore;
import android.view.*;
import android.widget.*;
import java.util.function.IntConsumer;

public final class MainActivity extends Activity {
    static final int BG=0xff111315, INK=0xfff5f5ee, DIM=0xffafb2ad, LIME=0xffd7ff52, LINE=0xff303435;
    static final int PHOTO=20, SHARE=21, NOTIFY=22;
    static final String[] MODES={"A   Smooth","B   Protective","C   Hybrid"};
    static final String[] EXPLAIN={
        "Masks follow detected regions without covering the rest of the screen.",
        "Blur the screen while analyzing changes.",
        "Blur during scrolling and major scene changes."};
    Settings cfg;
    MaskPainter painter;
    LinearLayout root, body, footer;
    ScrollView scroll;
    TextView[] tabs=new TextView[3];
    TextView count;
    int tab;
    boolean wasLive, wasPaused, awaitingAccessibility;
    final Handler handler=new Handler(Looper.getMainLooper());
    final Runnable refresh=new Runnable() {
        public void run() {
            if(wasLive!=LiveService.running() || wasPaused!=LiveService.paused()) render();
            handler.postDelayed(this,450);
        }
    };
    int dp(int v){return Math.round(v*getResources().getDisplayMetrics().density);}
    LinearLayout group(boolean horizontal){
        LinearLayout l=new LinearLayout(this);
        l.setOrientation(horizontal?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        if(horizontal) l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }
    TextView label(String text,int size,int color,boolean bold) {
        TextView v=new TextView(this);
        v.setText(text); v.setTextSize(size); v.setTextColor(color);
        v.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));
        v.setGravity(Gravity.CENTER_VERTICAL); v.setIncludeFontPadding(false);
        return v;
    }
    void pad(View v,int x,int y){v.setPadding(dp(x),dp(y),dp(x),dp(y));}
    void gap(LinearLayout l,int n){l.addView(new Space(this),-1,dp(n));}
    void line(LinearLayout l){View v=new View(this);v.setBackgroundColor(LINE);l.addView(v,-1,dp(1));}
    void fill(LinearLayout l,View v){l.addView(v,new LinearLayout.LayoutParams(0,-2,1));}
    void clickable(View v,View.OnClickListener click,int color,int radius) {
        GradientDrawable bg=new GradientDrawable();
        bg.setCornerRadius(dp(radius)); bg.setColor(color);
        GradientDrawable mask=new GradientDrawable();mask.setCornerRadius(dp(radius));mask.setColor(Color.WHITE);
        v.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x40888888),bg,mask));
        v.setFocusable(true);v.setOnClickListener(click);
    }
    TextView button(String title,boolean primary,View.OnClickListener click){
        TextView v=label(title,16,primary?BG:INK,true);v.setGravity(Gravity.CENTER);
        clickable(v,click,primary?LIME:LINE,12);pad(v,12,16);v.setMinHeight(dp(54));
        return v;
    }
    void note(String s){
        TextView v=label(s,14,DIM,false);v.setLineSpacing(dp(3),1);
        pad(v,0,9);body.addView(v);
    }
    void heading(String s){
        gap(body,20);body.addView(label(s,23,INK,true));gap(body,6);
    }
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        cfg=new Settings(this);
        painter=new MaskPainter(this);
        tab=state==null?(LiveService.running()?1:0):state.getInt("tab");
        if(Build.VERSION.SDK_INT>=30)getWindow().setDecorFitsSystemWindows(false);
        else getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|View.SYSTEM_UI_FLAG_LAYOUT_STABLE|View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        root=group(false);root.setBackgroundColor(BG);
        root.setOnApplyWindowInsetsListener((v,in)->{
            v.setPadding(dp(20)+in.getSystemWindowInsetLeft(),in.getSystemWindowInsetTop(),
                    dp(20)+in.getSystemWindowInsetRight(),in.getSystemWindowInsetBottom());
            return in;
        });
        LinearLayout header=group(true);
        TextView logo=label("DAMN, ",20,INK,true);
        header.addView(logo);
        TextView brand=label("CENSOR IT!",20,BG,true);
        brand.setBackgroundColor(LIME);pad(brand,5,1);brand.setRotation(-3);
        header.addView(brand);
        header.setPadding(0,dp(18),0,dp(14));
        root.addView(header);
        LinearLayout nav=group(true);
        String[] titles={"Photo","Live","Settings"};
        for(int i=0;i<3;i++){
            int index=i;
            TextView v=label(titles[i],16,DIM,true);
            tabs[i]=v;v.setGravity(Gravity.CENTER);
            clickable(v,x->{tab=index;render();scroll.scrollTo(0,0);},0,5);
            pad(v,0,14);fill(nav,v);
        }
        root.addView(nav);line(root);
        scroll=new ScrollView(this);body=group(false);
        scroll.addView(body);scroll.setVerticalScrollBarEnabled(false);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        footer=group(false);pad(footer,0,10);root.addView(footer);
        setContentView(root);render();
        if(!cfg.prefs.getBoolean("intro",false)){
            new AlertDialog.Builder(this).setTitle("Choose what to cover")
                .setMessage("Turn on the regions you want to hide. Pick a photo and the app will find and mask them automatically. Tap a style to change it.\n\nProcessing stays on your device. Only Live needs screen sharing and accessibility.")
                .setPositiveButton("Get started",(d,i)->cfg.prefs.edit().putBoolean("intro",true).apply()).show();
        }
    }
    @Override protected void onSaveInstanceState(Bundle b){b.putInt("tab",tab);super.onSaveInstanceState(b);}
    @Override protected void onResume(){
        super.onResume();render();handler.post(refresh);
        if(awaitingAccessibility){
            awaitingAccessibility=false;
            if(OverlayService.ready() && !LiveService.running()) requestShare();
        }
    }
    @Override protected void onPause(){handler.removeCallbacks(refresh);super.onPause();}
    private void render(){
        wasLive=LiveService.running();wasPaused=LiveService.paused();
        for(int i=0;i<3;i++){
            tabs[i].setTextColor(i==tab?LIME:DIM);
            tabs[i].setSelected(i==tab);
        }
        body.removeAllViews();footer.removeAllViews();
        if(wasLive && !wasPaused) note("Live is running. Pause and resume to apply changes.");
        if(tab==2){options();return;}
        if(tab==0) note("Choose regions once. Every photo you open is scanned and masked automatically.");
        if(tab==1) {
            heading(wasLive?(wasPaused?"Paused":"Running"):"Live masking");
            modeRow();
            note("The first frames may be visible. Secure windows are unsupported.");
        }
        LinearLayout title=group(true);
        fill(title,label("Regions",23,INK,true));
        count=label("",14,LIME,true);title.addView(count);
        pad(title,0,16);body.addView(title);
        line(body);
        for(int i=0;i<cfg.enabled.length;i++) region(i);
        note("Female waist, chest and hips use pose landmarks. These masks apply to everyone in view because the model does not classify gender.");
        gap(body,10);
        if(tab==0)footer.addView(button("Choose photo",true,v->pick()));
        else if(!wasLive) footer.addView(button("Start live masking",true,v->live()));
        else {
            LinearLayout row=group(true);
            fill(row,button(wasPaused?"Resume":"Pause",true,v->LiveService.toggle(this)));
            row.addView(new Space(this),dp(10),1);
            fill(row,button("Stop",false,v->LiveService.stop(this)));footer.addView(row);
        }
        updateCount();
    }
    private void updateCount(){
        count.setText(cfg.count()+" / "+cfg.enabled.length+" selected");
        if(tab==1 && !wasLive) {
            View v=footer.getChildAt(0);v.setAlpha(cfg.count()==0?.5f:1f);
        }
    }
    private void region(int i){
        LinearLayout row=group(true);
        CheckBox box=new CheckBox(this);box.setText(Settings.REGIONS[i]);
        box.setTextColor(INK);box.setTextSize(16);box.setChecked(cfg.enabled[i]);
        box.setMinHeight(dp(59));box.setPadding(dp(8),0,0,0);fill(row,box);
        TextView style=label(Settings.STYLES[cfg.styles[i]]+"  ›",14,cfg.enabled[i]?LIME:DIM,true);
        style.setMinHeight(dp(48));style.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        style.setContentDescription(Settings.REGIONS[i]+" style, "+Settings.STYLES[cfg.styles[i]]);
        clickable(style,v->styles(i),0,8);pad(style,8,0);row.addView(style);
        box.setOnCheckedChangeListener((b,on)->{
            cfg.enabled[i]=on;cfg.save();style.setTextColor(on?LIME:DIM);updateCount();
        });
        body.addView(row);line(body);
    }
    private void styles(int i){
        LinearLayout list=group(false);pad(list,16,10);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(i<0?"Style for all regions":Settings.REGIONS[i]).setView(list).create();
        for(int k=0;k<4;k++){
            int index=k;
            LinearLayout row=group(true);pad(row,4,6);
            ImageView preview=new ImageView(this);
            if(k<3)preview.setImageBitmap(painter.stamp(k));
            else {
                Bitmap b=Bitmap.createBitmap(64,64,Bitmap.Config.ARGB_8888);
                Canvas c=new Canvas(b);Paint p=new Paint();
                p.setShader(new RadialGradient(28,34,35,LIME,0xff202325,Shader.TileMode.CLAMP));
                c.drawPaint(p);preview.setImageBitmap(b);
            }
            row.addView(preview,dp(62),dp(62));
            TextView name=label(Settings.STYLES[k],16,i>=0&&cfg.styles[i]==k?LIME:INK,true);
            pad(name,14,0);row.addView(name);
            clickable(row,v->{
                if(i<0)java.util.Arrays.fill(cfg.styles,index);else cfg.styles[i]=index;
                cfg.save();dialog.dismiss();render();
            },0,8);
            list.addView(row);
        }
        dialog.show();
    }
    private void modeRow(){
        TextView name=button(MODES[cfg.mode]+"   ▾",false,v->{
            new AlertDialog.Builder(this).setTitle("Live behavior")
                .setSingleChoiceItems(MODES,cfg.mode,(d,i)->{cfg.mode=i;cfg.save();d.dismiss();render();}).show();
        });
        gap(body,6);body.addView(name);note(EXPLAIN[cfg.mode]);
    }
    private void options(){
        heading("Masks");
        gap(body,8);body.addView(button("Set style for all regions",false,v->styles(-1)));
        slider("Blur strength",1,30,cfg.blur,"",x->cfg.blur=x);
        slider("Extra coverage",0,30,cfg.margin,"%",x->cfg.margin=x);
        heading("Detection");
        slider("Confidence threshold",30,85,cfg.confidence,"%",x->cfg.confidence=x);
        note("A lower threshold may catch more regions but can also cause false detections.");
        heading("Live mode");modeRow();
        heading("Privacy");
        note("Images stay on your device. Live does not save screen recordings. Only copies you save from the editor appear in your gallery.");
        note("Damn, CENSOR IT!   /   "+getVersion()+"   ·   GPLv3");
        body.addView(button("Source code and licenses",false,v->{
            try{startActivity(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse("https://github.com/modeldinliyorum/damn-censor-it")));}
            catch(ActivityNotFoundException e){toast("No browser found.");}
        }));
        gap(body,24);
    }
    private String getVersion(){
        try{return getPackageManager().getPackageInfo(getPackageName(),0).versionName;}
        catch(PackageManager.NameNotFoundException e){return "";}
    }
    private void slider(String name,int min,int max,int current,String suffix,IntConsumer setter){
        gap(body,16);
        TextView title=label(name+"   "+current+suffix,16,INK,false);body.addView(title);
        SeekBar bar=new SeekBar(this);bar.setMin(min);bar.setMax(max);bar.setProgress(current);
        bar.setMinimumHeight(dp(48));bar.setContentDescription(name);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar b,int n,boolean user){
                setter.accept(n);title.setText(name+"   "+n+suffix);
                if(user)cfg.save();
            }
            public void onStartTrackingTouch(SeekBar b){}
            public void onStopTrackingTouch(SeekBar b){}
        });
        body.addView(bar);
    }
    void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    void pick(){
        if(cfg.count()==0){
            new AlertDialog.Builder(this).setTitle("Choose a region first")
                .setMessage("Enable the regions you want to hide. The app will find them in your photo automatically.")
                .setPositiveButton("Choose regions",(d,i)->scroll.smoothScrollTo(0,0))
                .show();
            return;
        }
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
        if(Build.VERSION.SDK_INT>=33)i=new Intent(MediaStore.ACTION_PICK_IMAGES).setType("image/*");
        try{startActivityForResult(i,PHOTO);}
        catch(ActivityNotFoundException ex){startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*"),PHOTO);}
    }
    void live(){
        if(cfg.count()==0){toast("Select at least one region first.");return;}
        if(!OverlayService.ready()){
            new AlertDialog.Builder(this).setTitle("Accessibility access")
                .setMessage("Damn, CENSOR IT! uses accessibility to draw masks over other apps and detect scrolling and window changes. Screen images are processed on this device and are never stored or sent.\n\nEnable Damn, CENSOR IT! in Accessibility, then return here.")
                .setNegativeButton("Cancel",null).setPositiveButton("Accept and open settings",(d,i)->{
                    try{awaitingAccessibility=true;startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS));}
                    catch(ActivityNotFoundException ex){awaitingAccessibility=false;toast("Open Accessibility settings.");}
                }).show();
        }else requestShare();
    }
    void requestShare(){
        if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED
            && !cfg.prefs.getBoolean("notified",false)){
            cfg.prefs.edit().putBoolean("notified",true).apply();
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},NOTIFY);
        }else share();
    }
    @Override public void onRequestPermissionsResult(int code,String[] names,int[] results){
        super.onRequestPermissionsResult(code,names,results);
        if(code==NOTIFY)share();
    }
    void share(){
        MediaProjectionManager m=getSystemService(MediaProjectionManager.class);
        try{
            Intent i=Build.VERSION.SDK_INT>=34?m.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay()):m.createScreenCaptureIntent();
            startActivityForResult(i,SHARE);
        }catch(RuntimeException e){toast("Screen sharing is unavailable on this device.");}
    }
    @Override protected void onActivityResult(int code,int result,Intent data){
        super.onActivityResult(code,result,data);
        if(result!=RESULT_OK||data==null)return;
        if(code==PHOTO && data.getData()!=null)
            startActivity(new Intent(this,EditorActivity.class).setData(data.getData()).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        if(code==SHARE && OverlayService.ready() && cfg.count()>0){
            try{LiveService.start(this,result,data);}
            catch(RuntimeException ex){toast("Could not start live masking.");}
        }
    }
}
