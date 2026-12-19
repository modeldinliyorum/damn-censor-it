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
    static final String[] MODES={"A   Akıcı","B   Korumacı","C   Hibrit"};
    static final String[] EXPLAIN={
        "Görüntü akmaya devam eder. Tespit edilen alanlar kapatılır.",
        "Değişim algılandığında analiz boyunca ekran geçici olarak bulanıklaşır.",
        "Kaydırmada ve büyük sahne değişimlerinde geçici bulanıklık kullanılır."};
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
        String[] titles={"Fotoğraf","Canlı","Ayarlar"};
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
            new AlertDialog.Builder(this).setTitle("Ne kapatılacak, sen seç")
                .setMessage("Başlangıçta tüm bölgeler kapalı. Bir bölgeyi açıp yanındaki etiketten stilini seç. Fotoğrafta elle de alan çizebilirsin.\n\nGörüntüler telefonda işlenir. Ekran paylaşımı ve erişilebilirlik yalnızca canlı mod için istenir.")
                .setPositiveButton("Başla",(d,i)->cfg.prefs.edit().putBoolean("intro",true).apply()).show();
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
        if(wasLive && !wasPaused) note("Canlı sansür açık. Değişiklikler duraklatıp devam ettiğinde uygulanır.");
        if(tab==2){options();return;}
        if(tab==1) {
            heading(wasLive?(wasPaused?"Duraklatıldı":"Yayında"):"Canlı sansür");
            modeRow();
            note("İlk kareler görünebilir. Güvenli ekranlar desteklenmez.");
        }
        LinearLayout title=group(true);
        fill(title,label("Bölgeler",23,INK,true));
        count=label("",14,LIME,true);title.addView(count);
        pad(title,0,16);body.addView(title);
        line(body);
        for(int i=0;i<cfg.enabled.length;i++) region(i);
        note("Bel ve göğüs maskeleri pozdan hesaplanır. Model cinsiyet ayırt etmez. İki göğüs stili birlikte seçilirse ilk stil kullanılır.");
        gap(body,10);
        if(tab==0)footer.addView(button("Fotoğraf seç",true,v->pick()));
        else if(!wasLive) footer.addView(button("Canlı sansürü başlat",true,v->live()));
        else {
            LinearLayout row=group(true);
            fill(row,button(wasPaused?"Devam et":"Duraklat",true,v->LiveService.toggle(this)));
            row.addView(new Space(this),dp(10),1);
            fill(row,button("Durdur",false,v->LiveService.stop(this)));footer.addView(row);
        }
        updateCount();
    }
    private void updateCount(){
        count.setText(cfg.count()+" / 11 seçili");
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
        style.setContentDescription(Settings.REGIONS[i]+" stili, "+Settings.STYLES[cfg.styles[i]]);
        clickable(style,v->styles(i),0,8);pad(style,8,0);row.addView(style);
        box.setOnCheckedChangeListener((b,on)->{
            cfg.enabled[i]=on;cfg.save();style.setTextColor(on?LIME:DIM);updateCount();
        });
        body.addView(row);line(body);
    }
    private void styles(int i){
        LinearLayout list=group(false);pad(list,16,10);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(i<0?"Tüm bölgelerin stili":Settings.REGIONS[i]).setView(list).create();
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
            new AlertDialog.Builder(this).setTitle("Canlı mod davranışı")
                .setSingleChoiceItems(MODES,cfg.mode,(d,i)->{cfg.mode=i;cfg.save();d.dismiss();render();}).show();
        });
        gap(body,6);body.addView(name);note(EXPLAIN[cfg.mode]);
    }
    private void options(){
        heading("Maske");
        gap(body,8);body.addView(button("Tüm bölgelere stil seç",false,v->styles(-1)));
        slider("Bulanıklık",1,30,cfg.blur,"",x->cfg.blur=x);
        slider("Kenar payı",0,30,cfg.margin,"%",x->cfg.margin=x);
        heading("Algılama");
        slider("Güven eşiği",30,85,cfg.confidence,"%",x->cfg.confidence=x);
        note("Eşiği azaltmak daha fazla bölge yakalayabilir ve yanlış tespitleri artırabilir.");
        heading("Canlı mod");modeRow();
        heading("Gizlilik");
        note("Görüntüler cihazda işlenir. Canlı mod ekranı kaydetmez. Yalnızca fotoğraf düzenleyicisinden kaydettiğin kopyalar galeriye eklenir.");
        note("Damn, CENSOR IT!   /   "+getVersion()+"   ·   GPLv3");
        body.addView(button("Kaynak kodu ve lisanslar",false,v->{
            try{startActivity(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse("https://github.com/modeldinliyorum/damn-censor-it")));}
            catch(ActivityNotFoundException e){toast("Tarayıcı bulunamadı.");}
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
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
        if(Build.VERSION.SDK_INT>=33)i=new Intent(MediaStore.ACTION_PICK_IMAGES).setType("image/*");
        try{startActivityForResult(i,PHOTO);}
        catch(ActivityNotFoundException ex){startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*"),PHOTO);}
    }
    void live(){
        if(cfg.count()==0){toast("Önce en az bir bölge seç.");return;}
        if(!OverlayService.ready()){
            new AlertDialog.Builder(this).setTitle("Erişilebilirlik izni")
                .setMessage("Damn, CENSOR IT! diğer uygulamaların üzerine maske çizmek ve kaydırma ile pencere değişimlerini algılamak için erişilebilirlik hizmetini kullanır. Ekran görüntüleri cihazda işlenir, kaydedilmez veya gönderilmez.\n\nAyarlar içinde Damn, CENSOR IT! hizmetini etkinleştirip geri dön.")
                .setNegativeButton("Vazgeç",null).setPositiveButton("Kabul et ve ayarları aç",(d,i)->{
                    try{awaitingAccessibility=true;startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS));}
                    catch(ActivityNotFoundException ex){awaitingAccessibility=false;toast("Erişilebilirlik ayarlarını aç.");}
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
        }catch(RuntimeException e){toast("Bu cihazda ekran paylaşımı açılamadı.");}
    }
    @Override protected void onActivityResult(int code,int result,Intent data){
        super.onActivityResult(code,result,data);
        if(result!=RESULT_OK||data==null)return;
        if(code==PHOTO && data.getData()!=null)
            startActivity(new Intent(this,EditorActivity.class).setData(data.getData()).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        if(code==SHARE && OverlayService.ready() && cfg.count()>0){
            try{LiveService.start(this,result,data);}
            catch(RuntimeException ex){toast("Canlı sansür başlatılamadı.");}
        }
    }
}
