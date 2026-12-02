package app.ugolek;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;

/** Small local arcs for the painted extremities; offsets fall to zero at each patch edge. */
final class Gesture {
    private final float[] mesh = new float[17*25*2];
    private final String key;

    Gesture(String key) { this.key = key; }

    private static float patch(float x,float y,float cx,float cy,float rx,float ry) {
        float u=(x-cx)/rx,v=(y-cy)/ry;
        float t=Math.max(0,1-u*u-v*v);
        return t*t;
    }

    void draw(Canvas canvas, SpriteRig.Sprite sprite,float w,float h,Paint paint) {
        float seconds=(SystemClock.uptimeMillis()%60000L)*.001f;
        float slow=(float)Math.sin(seconds*Math.PI*2/4);
        float beat=(float)Math.sin(seconds*Math.PI*2);
        float lag=(float)Math.sin(seconds*Math.PI*2-.85);
        int i=0;
        for(int row=0;row<=24;row++) for(int col=0;col<=16;col++){
            float x=col/16f,y=row/24f,dx=0,dy=0;
            switch(key){
                case "sleep_curl":
                    dy=-.023f*slow*patch(x,y,.29f,.30f,.56f,.65f);
                    break;
                case "stretch_up":
                    dy=.043f*slow*patch(x,y,.64f,.69f,.47f,.35f);
                    dx=.024f*slow*patch(x,y,.72f,.66f,.42f,.38f);
                    dx+=.045f*lag*patch(x,y,.13f,.14f,.25f,.39f);
                    break;
                case "play_back":
                    dx=.064f*beat*patch(x,y,.19f,.31f,.18f,.33f)
                       -.043f*lag*patch(x,y,.51f,.17f,.17f,.23f);
                    dy=.05f*lag*patch(x,y,.30f,.58f,.26f,.26f)
                       -.064f*beat*patch(x,y,.62f,.56f,.23f,.27f);
                    break;
                case "drag_hang":
                    dx=.061f*lag*patch(x,y,.42f,.90f,.69f,.32f);
                    dy=.019f*beat*patch(x,y,.60f,.66f,.42f,.28f);
                    break;
                case "in_box":
                    dy=.032f*slow*patch(x,y,.48f,.36f,.42f,.32f);
                    dx=.024f*lag*patch(x,y,.82f,.16f,.20f,.32f);
                    break;
                case "hiss_arch":
                    dy=-.027f*lag*patch(x,y,.35f,.45f,.42f,.36f);
                    dx=.045f*beat*patch(x,y,.16f,.13f,.27f,.34f);
                    break;
                case "sit_side":
                    dy=.010f*slow*patch(x,y,.59f,.47f,.35f,.36f);
                    dx=.014f*slow*patch(x,y,.68f,.20f,.45f,.30f);
                    break;
            }
            mesh[i++]=(x+dx)*w;
            mesh[i++]=(y+dy)*h;
        }
        canvas.drawBitmapMesh(sprite.bmp,16,24,mesh,0,null,0,paint);
    }
}
