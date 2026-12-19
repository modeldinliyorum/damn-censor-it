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
                    stamps[index]=BitmapFactory.decodeStream(in,null,options);
                } catch(IOException ignored) { /* Keep the opaque base. */ }
            }
            return stamps[index];
        }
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
                float scale=Math.min(dst.width()/sticker.getWidth(), dst.height()/sticker.getHeight());
                float x=sticker.getWidth()*scale/2, y=sticker.getHeight()*scale/2;
                canvas.drawBitmap(sticker,null,new RectF(dst.centerX()-x,dst.centerY()-y,
                    dst.centerX()+x,dst.centerY()+y),paint);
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
