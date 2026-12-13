package tw.local.quickink;

import android.graphics.*;
import java.io.*;
import java.util.ArrayList;

final class Ink {
    static final int BALL=0, FOUNTAIN=1, PENCIL=2, MARKER=3, HIGHLIGHT=4, ARROW=5, OVAL=6, ERASE=7;
    static final String[] NAMES={"原子筆","鋼筆","鉛筆","麥克筆","螢光筆","箭頭","圈選","橡皮擦"};
    final int tool,color;
    final float width;
    final ArrayList<PointF> points=new ArrayList<>();
    final ArrayList<Float> pressure=new ArrayList<>();
    Ink(int tool,int color,float width){this.tool=tool;this.color=color;this.width=width;}
    void add(float x,float y,float p){
        if ((tool==ARROW || tool==OVAL) && points.size()==2){ points.remove(1); pressure.remove(1); }
        points.add(new PointF(x,y));pressure.add(Math.max(.05f,Math.min(1.5f,p)));
    }
    void draw(Canvas canvas){
        if(points.isEmpty()) return;
        Paint brush=new Paint(Paint.ANTI_ALIAS_FLAG);
        brush.setColor(color);brush.setStrokeJoin(Paint.Join.ROUND);brush.setStrokeCap(Paint.Cap.ROUND);
        float w=width;
        if(tool==ERASE){w=Math.max(18,width*3);brush.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));}
        if(tool==HIGHLIGHT){w*=3;brush.setAlpha(95);}
        if(tool==MARKER){w*=1.8f;brush.setStrokeCap(Paint.Cap.SQUARE);}
        if(tool==PENCIL){w*=.72f;brush.setAlpha(175);}
        brush.setStrokeWidth(w);
        PointF a=points.get(0), b=points.get(points.size()-1);
        if(points.size()==1 || (points.size()==2 && a.equals(b.x,b.y))){
            canvas.drawCircle(a.x,a.y,w/2,brush);return;
        }
        brush.setStyle(Paint.Style.STROKE);
        if(tool==OVAL){RectF oval=new RectF(a.x,a.y,b.x,b.y);oval.sort();canvas.drawOval(oval,brush);return;}
        if(tool==ARROW){
            double angle=Math.atan2(b.y-a.y,b.x-a.x);
            float h=Math.min((float)Math.hypot(b.x-a.x,b.y-a.y)*.55f,Math.max(25,w*4));
            Path path=new Path();path.moveTo(a.x,a.y);path.lineTo(b.x,b.y);
            for(int sign:new int[]{-1,1}){
                path.moveTo(b.x,b.y);path.lineTo(b.x-h*(float)Math.cos(angle+sign*.52), b.y-h*(float)Math.sin(angle+sign*.52));
            }
            canvas.drawPath(path,brush);return;
        }
        if(tool==FOUNTAIN){
            for(int i=1;i<points.size();i++){
                PointF prev=points.get(i-1), next=points.get(i);
                brush.setStrokeWidth(w*(.35f+1.4f*(pressure.get(i)+pressure.get(i-1))*.5f));
                canvas.drawLine(prev.x,prev.y,next.x,next.y,brush);
            }
            return;
        }
        Path path=new Path();path.moveTo(a.x,a.y);
        for(int i=1;i<points.size();i++)path.lineTo(points.get(i).x,points.get(i).y);
        canvas.drawPath(path,brush);
    }
    byte[] encode(){
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        try(DataOutputStream out=new DataOutputStream(bytes)){
            out.writeInt(tool);out.writeInt(color);out.writeFloat(width);
            for(int i=0;i<points.size();i++){
                PointF p=points.get(i);out.writeFloat(p.x);out.writeFloat(p.y);out.writeFloat(pressure.get(i));
            }
        }catch(IOException e){throw new IllegalStateException(e);}
        return bytes.toByteArray();
    }
    static Ink decode(byte[] bytes){
        try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(bytes))){
            Ink ink=new Ink(in.readInt(),in.readInt(),in.readFloat());
            while(in.available()>0)ink.add(in.readFloat(),in.readFloat(),in.readFloat());
            return ink;
        }catch(IOException e){throw new IllegalStateException(e);}
    }
}
