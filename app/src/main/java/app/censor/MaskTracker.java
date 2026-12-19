package app.censor;

import android.graphics.RectF;
import java.util.ArrayList;
import java.util.List;

/** Track the context outside each mask. A projection may contain the mask itself. */
final class MaskTracker {
    private final int w,h;
    private final ArrayList<Track> tracks=new ArrayList<>();
    private static final int SAMPLES=96;
    private static final long HOLD_MS=650;
    private boolean pending;

    MaskTracker(int width,int height) { w=width; h=height; }
    boolean needsReview() { return pending; }

    List<Mask> update(List<Mask> found,int[] pixels,long now,boolean windowChanged,boolean cut) {
        if(windowChanged) tracks.clear();
        pending=false;
        boolean[] used=new boolean[found.size()];
        List<Mask> result=new ArrayList<>();
        for(int n=tracks.size()-1;n>=0;n--){
            Track t=tracks.get(n);
            t.search(pixels);
            RectF predicted=new RectF(t.box);
            boolean anchored=t.error<29 || (t.error<42 && t.error<t.origin*.65f);
            if(anchored) predicted.offset(t.dx/(float)w,t.dy/(float)h);
            int closest=-1;
            float best=1.05f;
            for(int i=0;i<found.size();i++){
                Mask m=found.get(i);
                if(used[i] || t.region!=m.region) continue;
                RectF b=m.rect;
                float x=(predicted.centerX()-b.centerX())/Math.max(.01f,predicted.width());
                float y=(predicted.centerY()-b.centerY())/Math.max(.01f,predicted.height());
                float cost=x*x+y*y;
                if(cost<best){closest=i;best=cost;}
            }
            if(closest>=0){
                used[closest]=true;
                RectF fresh=found.get(closest).rect;
                // Damp jitter only for small displacements. Never shrink away from a fresh detection.
                if(best<.035f && !cut) {
                    fresh=new RectF(fresh);
                    fresh.union(predicted.left*.65f+fresh.left*.35f,
                        predicted.top*.65f+fresh.top*.35f,
                        predicted.right*.65f+fresh.right*.35f,
                        predicted.bottom*.65f+fresh.bottom*.35f);
                }
                t.box.set(fresh);
                t.capture(pixels);
                t.verified=now;
            } else if(anchored && (!cut || t.error<14)) {
                if(!predicted.intersect(0,0,1,1)){tracks.remove(n);continue;}
                t.box.set(predicted);
                t.verified=now;
                // Preserve the original reference through occlusion to avoid cumulative drift.
            } else if(cut || now-t.verified>=HOLD_MS) {
                tracks.remove(n);continue;
            } else pending=true;
            result.add(t.mask());
        }
        for(int i=0;i<found.size();i++) if(!used[i]){
            Track t=new Track(found.get(i),now);
            t.capture(pixels);
            tracks.add(t);
            result.add(t.mask());
        }
        return result;
    }

    private final class Track {
        final int region,style;
        final RectF box;
        final int[] xs=new int[SAMPLES],ys=new int[SAMPLES],colors=new int[SAMPLES];
        int count,dx,dy;
        float error,origin;
        long verified;

        Track(Mask m,long now){
            region=m.region; style=m.style; box=new RectF(m.rect); verified=now;
        }
        Mask mask(){return new Mask(region,new RectF(box),style);}
        void capture(int[] pixels){
            count=0;
            float bw=box.width()*w,bh=box.height()*h;
            for(int ring=0;ring<2;ring++) {
                float rx=bw*(.57f+.15f*ring)+2,ry=bh*(.57f+.15f*ring)+2;
                for(int i=0;i<12;i++){
                    float u=(i+.5f)/6-1;
                    sample(-rx,ry*u,pixels); sample(rx,ry*u,pixels);
                    sample(rx*u,-ry,pixels); sample(rx*u,ry,pixels);
                }
            }
        }
        void sample(float x,float y,int[] pixels) {
            int ax=Math.round(box.centerX()*w),ay=Math.round(box.centerY()*h);
            int ix=Math.round(x),iy=Math.round(y);
            if(ax+ix<0 || ay+iy<0 || ax+ix>=w || ay+iy>=h) return;
            xs[count]=ix;ys[count]=iy;colors[count++]=pixels[(ay+iy)*w+ax+ix];
        }
        void search(int[] p){
            dx=dy=0;error=256;
            if(count<8) return;
            test(0,0,p);
            origin=error;
            if(origin<5) return;
            // Large vertical scrolls and smaller two-axis subject motion.
            for(int y=-Math.min(h/2,240);y<=Math.min(h/2,240);y+=4) test(0,y,p);
            for(int y=-40;y<=40;y+=8)
                for(int x=-40;x<=40;x+=8) test(x,y,p);
            int x0=dx,y0=dy;
            for(int y=y0-4;y<=y0+4;y++)
                for(int x=x0-4;x<=x0+4;x++) test(x,y,p);
            if(origin-error<3){dx=dy=0;error=origin;}
        }
        void test(int ox,int oy,int[] p){
            int cx=Math.round(box.centerX()*w)+ox,cy=Math.round(box.centerY()*h)+oy;
            int score=0,valid=0;
            for(int i=0;i<count;i++){
                int x=cx+xs[i], y=cy+ys[i];
                if(x<0 || y<0 || x>=w || y>=h) continue;
                int a=colors[i],b=p[y*w+x];
                score+=Math.min(300,Math.abs((a&255)-(b&255))+
                    Math.abs(((a>>8)&255)-((b>>8)&255))+
                    Math.abs(((a>>16)&255)-((b>>16)&255)));
                valid++;
                if(score>=error*3*count) return;
            }
            if(valid<count*.65f)return;
            float cost=score/(3f*valid)+.018f*(Math.abs(ox)+Math.abs(oy));
            if(cost<error){error=cost;dx=ox;dy=oy;}
        }
    }
}
