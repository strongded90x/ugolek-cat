package app.ugolek;
import android.graphics.Canvas;
import android.graphics.Paint;

final class Tracks {
    private final float[] x=new float[32],y=new float[32],angle=new float[32],birth=new float[32],scale=new float[32];
    private int cursor,count;
    private float newest=-20;
    void add(float px,float py,float radians,float now,float size){
        int i=cursor++%32;
        x[i]=px;y[i]=py;angle[i]=(float)Math.toDegrees(radians)+90;birth[i]=newest=now;scale[i]=size;
        count=Math.min(32,count+1);
    }
    boolean visible(float now){return now-newest<9;}
    void draw(Canvas c,Paint p,float now){
        for(int i=0;i<count;i++){
            float age=now-birth[i];
            if(age>=9)continue;
            p.setColor(0xff68412d);p.setAlpha((int)(190*Math.min(1,(9-age)/4)));
            c.save();c.translate(x[i],y[i]);c.rotate(angle[i]);c.scale(scale[i],scale[i]);
            c.drawOval(-3,-1,3,3,p);
            for(int j=0;j<4;j++){float a=(j-1.5f)*.52f;c.drawCircle(4*(float)Math.sin(a),-4*(float)Math.cos(a),1.25f,p);}
            c.restore();
        }
        p.setAlpha(255);
    }
}
