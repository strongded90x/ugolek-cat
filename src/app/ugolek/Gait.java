package app.ugolek;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;

/** A planted foot advances through stance by the same distance as the ground. */
final class Gait {
    static final float STRIDE = .29f;
    private static final float STANCE = .60f;
    private static final float[] OFFSET = {.50f,.73f,0,.23f};
    private static final float[] SIDE_FOOT = {246,227,246,246};
    private static final float[] FRONT_FOOT = {273,258,280,314};
    private static final float[] CENTER_SHIFT = {-18,-62,52,-2};
    private final Bitmap[] layers;
    private final boolean frontal;
    private final float[] vertices = new float[2 * 17 * 25];
    float phase;
    private final float[] lockX=new float[4], lockY=new float[4], adjustX=new float[4], adjustY=new float[4];
    private final boolean[] planted=new boolean[4];
    private static final float[] SIDE_X={177,316,65,229}, FRONT_X={33,84,75,59};
    float dirX=1,dirY;
    boolean rear;
    private static final float[] BACK_X={41,81,71,51}, BACK_Y={258,254,288,307};
    private static float ease(float t){return t*t*(3-2*t);}
    void reset(){java.util.Arrays.fill(planted,false);java.util.Arrays.fill(adjustX,0);java.util.Arrays.fill(adjustY,0);}
    void contacts(CatBrain b,float dt,float movedX,float movedY) {
        float distance=(float)Math.hypot(movedX,movedY);
        float side=b.flip<0?-1:1;
        if(distance>.001f){dirX=movedX/distance*side;dirY=movedY/distance;}
        for(int leg=0;leg<4;leg++){
            float p=(phase+OFFSET[leg])%1f;
            if(p>=STANCE){planted[leg]=false;continue;}
            float travel=(.5f*STANCE-p)*STRIDE;
            float fx=frontal?(rear?BACK_X:FRONT_X)[leg]/129f:(SIDE_X[leg]+CENTER_SHIFT[leg])/362f;
            // Center shift is expressed in source pixels, common scale h/273.
            float fy=frontal?(rear?BACK_Y:FRONT_FOOT)[leg]/327f:246/273f;
            float wx=b.x+side*((fx-b.sprite.pivotX)*b.w+b.h*travel*dirX);
            float wy=b.y+(fy-b.sprite.pivotY)*b.h+b.h*travel*dirY;
            if(!planted[leg]){
                lockX[leg]=wx;lockY[leg]=wy;planted[leg]=true;
                if(b.dirtySteps>0 && b.allowPrints){b.tracks.add(wx,wy,(float)Math.atan2(movedY,movedX),b.time,b.size*b.dp);b.dirtySteps--;}
            }
            adjustX[leg]=(lockX[leg]-wx)*side/b.h;
            adjustY[leg]=(lockY[leg]-wy)/b.h;
        }
    }

    Gait(Bitmap[] layers, boolean frontal) {
        this.layers = layers;
        this.frontal = frontal;
    }

    void draw(Canvas c, float w, float h, Paint paint) {
        for (int layer = 0; layer < 5; layer++) {
            boolean body = layer == 4;
            float p = body ? phase : (phase + OFFSET[layer]) % 1f;
            float transfer = Math.max(0f, (p - STANCE) / (1f - STANCE));
            float ease = transfer * transfer * (3 - 2 * transfer);
            float travel = (.5f * STANCE - p + ease) * STRIDE;
            float lift = (float)Math.sin(Math.PI * transfer);
            float rise = (float)Math.cos(4 * Math.PI * phase) * .007f;
            float seam = frontal ? 230f / 327 : 176f / 273;
            float foot = body ? 1 : frontal ? (rear?BACK_Y:FRONT_FOOT)[layer]/327 : SIDE_FOOT[layer]/273;
            int i = 0;
            for (int row = 0; row <= 24; row++) {
                float y = row / 24f;
                float leg = Math.min(1, Math.max(0, (y-seam)/(foot-seam)));
                float joint = 4 * leg * (1-leg);
                float dx = 0, dy = rise * (1-leg);
                if (!body) {
                    dx = frontal ? lift * joint * .018f * ((layer%2)*2-1)
                            : leg * (CENTER_SHIFT[layer]/273f)
                              + joint * lift * ((layer%2==0) ? .047f : -.027f);
                    dx += leg*(travel*dirX+adjustX[layer]*(1-ease));
                    dy += leg*(travel*dirY+adjustY[layer]*(1-ease));
                    dy += leg * (frontal ? 0 : (246-SIDE_FOOT[layer])/273f) - lift*lift*leg*.071f;
                }
                for (int col = 0; col <= 16; col++) {
                    float x = col / 16f;
                    float tail = body ? Math.max(0, 1-y/(frontal?.31f:.54f))
                            * (frontal ? 1 : Math.max(0,1-x/.42f)) : 0;
                    vertices[i++] = x*w + h*(dx + tail*.048f*(float)Math.sin(6.283*phase));
                    vertices[i++] = (y+dy)*h;
                }
            }
            c.drawBitmapMesh(layers[layer],16,24,vertices,0,null,0,paint);
        }
    }
}
