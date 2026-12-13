package tw.local.quickink;

import android.content.Context;
import android.graphics.*;
import android.view.*;
import java.io.*;

final class Paper extends View {
    final Library library;
    Library.Page page;
    Bitmap background, layer;
    int tool=Ink.BALL,color=0xff202b2a;
    float width=6;
    boolean penOnly;
    Runnable changed;
    private final Paint imagePaint=new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF area=new RectF();
    private Ink active;
    private int pointer=-1;
    private boolean penStroke, pinching,dirtyThumb;
    private float zoom=1, shiftX,shiftY,lastX,lastY,lastSpan;
    Paper(Context c,Library library){super(c);this.library=library;setContentDescription("手寫畫布");}
    void open(Library.Page next,Bitmap photo){
        active=null;pointer=-1;pinching=false;page=next;background=photo;zoom=1;shiftX=shiftY=0;
        layer=Bitmap.createBitmap(page.w,page.h,Bitmap.Config.ARGB_8888);
        dirtyThumb=photo!=null;
        rebuild();
    }
    void rebuild(){
        layer.eraseColor(0);Canvas c=new Canvas(layer);
        for(int i=0;i<page.pos;i++)page.strokes.get(i).draw(c);
        invalidate();if(changed!=null)changed.run();
    }
    void history(int delta){
        int pos=page.pos+delta;if(pos<0||pos>page.strokes.size())return;
        library.position(page,pos);page.pos=pos;dirtyThumb=true;rebuild();
    }
    private void layoutPaper(){
        float pad=getResources().getDisplayMetrics().density*7;
        float fit=Math.min((getWidth()-2*pad)/page.w,(getHeight()-2*pad)/page.h);
        float w=page.w*fit*zoom,h=page.h*fit*zoom;
        shiftX=clamp(shiftX,-Math.max(0,(w-getWidth())/2+pad),Math.max(0,(w-getWidth())/2+pad));
        shiftY=clamp(shiftY,-Math.max(0,(h-getHeight())/2+pad),Math.max(0,(h-getHeight())/2+pad));
        float x=(getWidth()-w)/2+shiftX,y=(getHeight()-h)/2+shiftY;area.set(x,y,x+w,y+h);
    }
    private static float clamp(float v,float lo,float hi){return Math.min(hi,Math.max(lo,v));}
    private void drawPage(Canvas c,boolean preview){
        c.drawColor(Color.WHITE);
        Rect full=new Rect(0,0,page.w,page.h);
        if(background!=null)c.drawBitmap(background,null,full,imagePaint);
        boolean erase=preview && active!=null && active.tool==Ink.ERASE;
        if(erase)c.saveLayer(0,0,page.w,page.h,null);
        c.drawBitmap(layer,null,full,imagePaint);
        if(preview && active!=null)active.draw(c);
        if(erase)c.restore();
    }
    @Override protected void onDraw(Canvas c){
        c.drawColor(0xffdedfd7);if(page==null)return;
        layoutPaper();c.save();c.clipRect(area);c.translate(area.left,area.top);c.scale(area.width()/page.w,area.height()/page.h);
        drawPage(c,true);c.restore();
    }
    private void sample(float x,float y,float pressure){
        active.add(clamp((x-area.left)*page.w/area.width(),0,page.w),clamp((y-area.top)*page.h/area.height(),0,page.h),penStroke?pressure:.55f);
    }
    private void finish(boolean commit){
        if(commit && active!=null){
            library.add(page,active);active.draw(new Canvas(layer));dirtyThumb=true;
            if(changed!=null)changed.run();
        }
        active=null;pointer=-1;invalidate();
    }
    private void gesture(MotionEvent e,boolean first){
        float x=(e.getX(0)+e.getX(1))/2, y=(e.getY(0)+e.getY(1))/2;
        float span=(float)Math.hypot(e.getX(1)-e.getX(0),e.getY(1)-e.getY(0));
        if(!first && lastSpan>0){
            float old=zoom;zoom=clamp(zoom*span/lastSpan,1,6);
            shiftX=x-getWidth()/2f-(lastX-getWidth()/2f-shiftX)*zoom/old;
            shiftY=y-getHeight()/2f-(lastY-getHeight()/2f-shiftY)*zoom/old;
            invalidate();
        }
        lastSpan=span;lastX=x;lastY=y;
    }
    @Override public boolean onTouchEvent(MotionEvent e){
        if(page==null)return true;
        int action=e.getActionMasked(),index=e.getActionIndex();
        if(action==MotionEvent.ACTION_CANCEL){finish(false);pinching=false;return true;}
        if(action==MotionEvent.ACTION_DOWN || action==MotionEvent.ACTION_POINTER_DOWN){
            int type=e.getToolType(index);boolean stylus=type==MotionEvent.TOOL_TYPE_STYLUS||type==MotionEvent.TOOL_TYPE_ERASER;
            if(!stylus && active!=null && penStroke)return true;
            if(!stylus && e.getPointerCount()>1){
                finish(false);pinching=true;gesture(e,true);return true;
            }
            if(!stylus && penOnly)return true;
            layoutPaper();if(!area.contains(e.getX(index),e.getY(index)))return true;
            pinching=false;penStroke=stylus;pointer=e.getPointerId(index);
            boolean eraser=type==MotionEvent.TOOL_TYPE_ERASER || (stylus && e.isButtonPressed(MotionEvent.BUTTON_STYLUS_PRIMARY));
            active=new Ink(eraser?Ink.ERASE:tool,color,width);
            sample(e.getX(index),e.getY(index),e.getPressure(index));invalidate();return true;
        }
        if(pinching){
            if(action==MotionEvent.ACTION_MOVE && e.getPointerCount()>=2)gesture(e,false);
            if(action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_POINTER_UP)pinching=false;
            return true;
        }
        int i=e.findPointerIndex(pointer);if(active==null || i<0)return true;
        if(action==MotionEvent.ACTION_MOVE){
            for(int j=0;j<e.getHistorySize();j++)sample(e.getHistoricalX(i,j),e.getHistoricalY(i,j),e.getHistoricalPressure(i,j));
            sample(e.getX(i),e.getY(i),e.getPressure(i));invalidate();
        }else if((action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_POINTER_UP) && i==index){
            sample(e.getX(i),e.getY(i),e.getPressure(i));
            finish(android.os.Build.VERSION.SDK_INT<33 || (e.getFlags()&MotionEvent.FLAG_CANCELED)==0);
        }
        return true;
    }
    Bitmap export(boolean trim){
        Rect bounds=new Rect(0,0,page.w,page.h);
        if(trim && background==null){
            int l=page.w,t=page.h,r=-1,b=-1;int[] row=new int[page.w];
            for(int y=0;y<page.h;y++){
                layer.getPixels(row,0,page.w,0,y,page.w,1);
                for(int x=0;x<page.w;x++)if((row[x]>>>24)!=0){
                    l=Math.min(l,x);r=Math.max(r,x);t=Math.min(t,y);b=y;
                }
            }
            if(r>=0)bounds.set(Math.max(0,l-28),Math.max(0,t-28),Math.min(page.w,r+29),Math.min(page.h,b+29));
        }
        Bitmap result=Bitmap.createBitmap(bounds.width(),bounds.height(),Bitmap.Config.ARGB_8888);
        Canvas c=new Canvas(result);c.translate(-bounds.left,-bounds.top);drawPage(c,false);return result;
    }
    void thumbnail(){
        if(!dirtyThumb || page==null)return;
        float s=140f/Math.max(page.w,page.h);
        Bitmap small=Bitmap.createBitmap(Math.max(1,Math.round(page.w*s)),Math.max(1,Math.round(page.h*s)),Bitmap.Config.ARGB_8888);
        Canvas c=new Canvas(small);c.scale(s,s);drawPage(c,false);
        try(OutputStream out=new FileOutputStream(library.thumb(page.id))){small.compress(Bitmap.CompressFormat.JPEG,85,out);dirtyThumb=false;}
        catch(IOException ignored){}finally{small.recycle();}
    }
}
