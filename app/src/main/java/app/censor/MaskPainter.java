package app.censor;

import android.content.Context;
import android.graphics.*;
import java.io.*;
import java.util.List;

final class MaskPainter {
    private static final String[] FILES={"betagreen.png","loserred.png","shhhblue.png"};
    private static final Bitmap[] stamps=new Bitmap[3];
    private final Context context;
    private final Paint paint=new Paint(Paint.FILTER_BITMAP_FLAG);
    private Bitmap scratch;
    private int[] a=new int[0],b=new int[0];

    MaskPainter(Context c) { context=c.getApplicationContext(); }

    Bitmap stamp(int index) {
        synchronized(stamps) {
            if(stamps[index]==null) {
                try(InputStream in=context.getAssets().open(FILES[index])) {
                    BitmapFactory.Options options=new BitmapFactory.Options();
                    options.inSampleSize=2;
                    Bitmap raw=BitmapFactory.decodeStream(in,null,options);
                    if(raw!=null) stamps[index]=frameOnly(raw);
                } catch(IOException ignored) { /* Keep the opaque base. */ }
            }
            return stamps[index];
        }
    }

    // Locate the solid neon rim, ignoring the black padding and diffuse outer glow.
    private static Bitmap frameOnly(Bitmap raw) {
        int l=0,t=0,r=raw.getWidth()-1,b=raw.getHeight()-1;
        int x=r/2,y=b/2;
        while(l<x && !rim(raw.getPixel(l,y))) l++;
        while(r>x && !rim(raw.getPixel(r,y))) r--;
        while(t<y && !rim(raw.getPixel(x,t))) t++;
        while(b>y && !rim(raw.getPixel(x,b))) b--;
        if(r-l<x || b-t<y) return raw;
        return Bitmap.createBitmap(raw,l+1,t+1,r-l-1,b-t-1);
    }

    private static boolean rim(int pixel) {
        return Math.max(Color.red(pixel),Math.max(Color.green(pixel),Color.blue(pixel)))>=175;
    }

    private void drawSticker(Canvas canvas,Bitmap sticker,RectF dst){
        // Fit the lettering independently of the rim so tall/wide masks have no outer bars.
        int w=sticker.getWidth(), h=sticker.getHeight();
        int dx=Math.round(w*.055f),dy=Math.round(h*.06f);
        float stroke=Math.min(dst.width(),dst.height())*.055f;
        float l=dst.left,t=dst.top,r=dst.right,b=dst.bottom;
        canvas.drawBitmap(sticker,new Rect(0,0,w,dy),new RectF(l,t,r,t+stroke),paint);
        canvas.drawBitmap(sticker,new Rect(0,h-dy,w,h),new RectF(l,b-stroke,r,b),paint);
        canvas.drawBitmap(sticker,new Rect(0,dy,dx,h-dy),new RectF(l,t+stroke*.8f,l+stroke,b-stroke*.8f),paint);
        canvas.drawBitmap(sticker,new Rect(w-dx,dy,w,h-dy),new RectF(r-stroke,t+stroke*.8f,r,b-stroke*.8f),paint);
        Rect word=new Rect(dx,h/4,w-dx,h*3/4);
        float scale=Math.min((dst.width()-2*stroke)/word.width(),(dst.height()-2*stroke)/word.height());
        float x=word.width()*scale*.5f, y=word.height()*scale*.5f;
        canvas.drawBitmap(sticker,word,new RectF(dst.centerX()-x,dst.centerY()-y,
                    dst.centerX()+x,dst.centerY()+y),paint);
    }

    void draw(Canvas canvas, Bitmap source, RectF destination, List<Mask> masks, int blur) {
        for(Mask mask:masks) {
            RectF r=new RectF(mask.rect);
            if(!r.intersect(0,0,1,1) || r.isEmpty()) continue;
            RectF dst=new RectF(destination.left+r.left*destination.width(),
                destination.top+r.top*destination.height(),destination.left+r.right*destination.width(),
                destination.top+r.bottom*destination.height());
            if(mask.style==3) {
                int w=source.getWidth(), h=source.getHeight();
                soften(canvas,source,new Rect((int)(r.left*w),(int)(r.top*h),
                    (int)Math.ceil(r.right*w),(int)Math.ceil(r.bottom*h)),dst,blur);
            } else {
                paint.setColor(Color.BLACK);
                canvas.drawRect(dst,paint);
                Bitmap sticker=stamp(mask.style);
                if(sticker==null) continue;
                drawSticker(canvas,sticker,dst);
            }
        }
    }

    void blur(Canvas c, Bitmap src, RectF dst, int strength) {
        soften(c,src,new Rect(0,0,src.getWidth(),src.getHeight()),dst,strength);
    }

    // Limit CPU work, then convolve on each axis with a five-tap Gaussian approximation.
    private void soften(Canvas c, Bitmap src, Rect crop, RectF dst, int strength) {
        if(crop.isEmpty()) return;
        int edge=Math.max(crop.width(),crop.height());
        float factor=Math.min(1f,(320f/(1+strength*.32f))/edge);
        int w=Math.max(1,Math.round(crop.width()*factor));
        int h=Math.max(1,Math.round(crop.height()*factor));
        if(scratch==null) scratch=Bitmap.createBitmap(320,320,Bitmap.Config.ARGB_8888);
        Rect out=new Rect(0,0,w,h);
        Canvas down=new Canvas(scratch);
        down.drawColor(Color.BLACK);
        down.drawBitmap(src,crop,out,paint);
        if(a.length<w*h) { a=new int[w*h]; b=new int[w*h]; }
        scratch.getPixels(a,0,w,0,0,w,h);
        int repeats=1+strength/10;
        for(int i=0;i<repeats;i++) {
            pass(a,b,w,h,1,w);
            pass(b,a,h,w,w,1);
        }
        scratch.setPixels(a,0,w,0,0,w,h);
        // Hardware display lists retain bitmap references until the frame is rendered.
        if(c.isHardwareAccelerated()) {
            Bitmap snapshot=Bitmap.createBitmap(scratch,0,0,w,h);
            c.drawBitmap(snapshot,null,dst,paint);
        } else c.drawBitmap(scratch,out,dst,paint);
    }

    private static void pass(int[] src,int[] dst,int n,int lines,int stride,int pitch) {
        for(int line=0;line<lines;line++) for(int i=0;i<n;i++) {
            int base=line*pitch, p=base+i*stride;
            int l=src[base+Math.max(0,i-2)*stride], m=src[base+Math.max(0,i-1)*stride];
            int r=src[base+Math.min(n-1,i+2)*stride], s=src[base+Math.min(n-1,i+1)*stride];
            int mid=src[p];
            int rb=((l&0xff00ff)+(r&0xff00ff)+4*((m&0xff00ff)+(s&0xff00ff))+6*(mid&0xff00ff))>>4;
            int g=((l&0xff00)+(r&0xff00)+4*((m&0xff00)+(s&0xff00))+6*(mid&0xff00))>>4;
            dst[p]=0xff000000|(rb&0xff00ff)|(g&0xff00);
        }
    }
}
