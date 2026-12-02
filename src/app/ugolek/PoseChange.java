package app.ugolek;

import android.graphics.Canvas;
import android.graphics.Paint;

/** Warp each painted pose toward the shared path of its head, chest and pelvis. */
final class PoseChange {
    private final float[] vertices = new float[2*21*25];
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private static final float[] SIT = {.48f,.21f,.47f,.48f,.25f,.73f};
    static float[] landmarks(String name) {
        switch(name) {
            case "walk_side": return new float[]{.79f,.29f,.63f,.52f,.37f,.56f};
            case "walk_front": return new float[]{.50f,.40f,.50f,.61f,.48f,.72f};
            case "sit_side": return new float[]{.69f,.20f,.65f,.45f,.31f,.72f};
            case "sleep_curl": return new float[]{.76f,.53f,.55f,.72f,.27f,.48f};
            case "stretch_up": return new float[]{.64f,.66f,.47f,.70f,.18f,.46f};
            case "play_back": return new float[]{.75f,.26f,.58f,.47f,.34f,.67f};
            case "in_box": return new float[]{.50f,.37f,.51f,.60f,.48f,.78f};
            case "drag_hang": return new float[]{.51f,.17f,.49f,.38f,.52f,.58f};
            case "hiss_arch": return new float[]{.81f,.46f,.66f,.57f,.32f,.43f};
            default: return SIT;
        }
    }
    void draw(Canvas c, SpriteRig.Sprite a, SpriteRig.Sprite b, float height, float t, float px, float py) {
        float u=t*t*(3-2*t);
        float oldHeight=height*a.scale/b.scale;
        float opacity=Math.max(0,Math.min(1,(u-.35f)/.30f));
        // The floor anchor stays fixed; the neck starts the movement ahead of the hips.
        layer(c,a,b,oldHeight,height,a.pivotX,a.pivotY,px,py,u,1-opacity);
        layer(c,b,a,height,oldHeight,px,py,a.pivotX,a.pivotY,1-u,opacity);
    }
    private void layer(Canvas c, SpriteRig.Sprite a, SpriteRig.Sprite b, float h, float nh,
                       float px,float py,float nx,float ny,float t,float alpha) {
        if(alpha<=0) return;
        float w=h*a.ratio(), nw=nh*b.ratio();
        int i=0;
        for(int r=0;r<=24;r++) for(int col=0;col<=20;col++){
            float x=col/20f,y=r/24f;
            float dx=0,dy=0,total=.025f;
            for(int j=0;j<6;j+=2){
                float ax=a.landmarks[j],ay=a.landmarks[j+1];
                float ex=x-ax,ey=y-ay;
                float weight=1/(.014f+ex*ex+ey*ey);
                weight*=weight;
                dx+=weight*((b.landmarks[j]-nx)*nw-(ax-px)*w);
                dy+=weight*((b.landmarks[j+1]-ny)*nh-(ay-py)*h);
                total+=weight;
            }
            float lock=Math.min(1,Math.max(0,(1-y)*6));
            vertices[i++]=(x-px)*w+dx/total*t*lock;
            vertices[i++]=(y-py)*h+dy/total*t*lock + h*.035f*4*t*(1-t)*lock;
        }
        paint.setAlpha(Math.round(255*alpha));
        c.drawBitmapMesh(a.bmp,20,24,vertices,0,null,0,paint);
    }
}
