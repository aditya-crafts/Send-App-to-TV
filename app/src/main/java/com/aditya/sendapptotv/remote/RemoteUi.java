package com.aditya.sendapptotv.remote;

import android.graphics.*;
import android.graphics.drawable.*;

/** Flat matte keyboard surfaces and connection icons. */
final class RemoteUi {
    static final int BACKGROUND=0xff272925, FACE=0xff373a35, WELL=0xff20221f,
        PANEL=0xff31342f, EDGE=0xff5a6056, SHADOW=0xff161815,
        INK=0xfff6f5ec, MUTED=0xffc1c5b9, SELECT=0xff75e2ce,
        POWER=0xffffd068, ERROR=0xffffb1aa,
        CERAMIC=0xffe6e8df, CERAMIC_PRESS=0xffc8cfc3;
    static final int KEY=0, ACTION=1, FIELD=3, FLAT=5, DIALOG=6;
    /** Flat semantic surfaces; focus and press remain explicit. */
    static final class KeySurface extends Drawable {
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        final RectF r=new RectF();
        final float radius,unit;final int kind;
        boolean pressed,focused,enabled=true;
        KeySurface(float radius,float unit,int kind){this.radius=radius;this.unit=unit;this.kind=kind;}
        @Override public boolean isStateful(){return true;}
        @Override protected boolean onStateChange(int[] state){
            boolean press=false,focus=false,en=false;
            for(int s:state){if(s==android.R.attr.state_pressed)press=true;if(s==android.R.attr.state_focused)focus=true;if(s==android.R.attr.state_enabled)en=true;}
            boolean changed=press!=pressed||focus!=focused||en!=enabled;pressed=press;focused=focus;enabled=en;if(changed)invalidateSelf();return changed;
        }
        @Override public void draw(Canvas c){
            Rect b=getBounds();if(b.width()<=unit*2||b.height()<=unit*2)return;
            r.set(b.left+unit*.5f,b.top+unit*.5f,b.right-unit*.5f,b.bottom-unit*.5f);
            float rad=Math.min(radius,Math.min(r.width(),r.height())/2f);
            p.setStyle(Paint.Style.FILL);
            if(kind==FLAT){
                if(pressed||focused){
                    p.setColor(pressed?0xff444941:0xff353b34);
                    c.drawRoundRect(r,rad,rad,p);
                }
            }else{
                int color=FACE;
                if(kind==ACTION)color=pressed?0xff62c8b6:SELECT;
                else if(kind==FIELD)color=pressed?FACE:WELL;
                else if(kind==DIALOG)color=PANEL;
                else if(pressed)color=0xff484e44;
                p.setColor(color);c.drawRoundRect(r,rad,rad,p);
                if(kind==FIELD||kind==DIALOG){
                    p.setColor(focused?SELECT:EDGE);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(unit);
                    c.drawRoundRect(r,rad,rad,p);p.setStyle(Paint.Style.FILL);
                }
            }
            if(focused&&kind!=FIELD&&kind!=DIALOG){
                RectF f=new RectF(r);f.inset(unit*2,unit*2);
                p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(unit*1.7f);
                p.setColor(kind==ACTION?BACKGROUND:SELECT);
                c.drawRoundRect(f,Math.max(0,rad-unit*2),Math.max(0,rad-unit*2),p);p.setStyle(Paint.Style.FILL);
            }
        }
        @Override public void setAlpha(int a){p.setAlpha(a);invalidateSelf();}
        @Override public void setColorFilter(ColorFilter f){p.setColorFilter(f);invalidateSelf();}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
    static final class Icon extends Drawable {
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);final String kind;final int color,size;
        Icon(String kind,int color,int size){this.kind=kind;this.color=color;this.size=size;setBounds(0,0,size,size);}
        void line(Canvas c,float a,float b,float x,float y){c.drawLine(a,b,x,y,p);}
        void path(Canvas c,float... coords){Path t=new Path();t.moveTo(coords[0],coords[1]);for(int i=2;i<coords.length;i+=2)t.lineTo(coords[i],coords[i+1]);c.drawPath(t,p);}
        @Override public void draw(Canvas c){
            Rect b=getBounds();c.save();c.translate(b.left,b.top);c.scale(b.width()/24f,b.height()/24f);
            p.setColor(color);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.9f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
            switch(kind){
                case "tv": c.drawRoundRect(2.5f,4.5f,21.5f,17.5f,2.5f,2.5f,p);line(c,8,21,16,21);line(c,12,18,12,21);break;
                case "chevron":path(c,8,5,15,12,8,19);break;
                default: c.drawCircle(12,12,7,p);
            }c.restore();
        }
        @Override public void setAlpha(int a){p.setAlpha(a);}
        @Override public void setColorFilter(ColorFilter f){p.setColorFilter(f);}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
        @Override public int getIntrinsicWidth(){return size;}
        @Override public int getIntrinsicHeight(){return size;}
    }
}
