package app.ugolek;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

/** One persistent prop in screen coordinates, with interruptible approach and departure. */
final class CatScene {
    private enum Step { FREE, APPROACH, SNIFF, TIP, ENTER, INSIDE, EXIT, LEAVE, AWAY, RETURN }
    private Step step=Step.FREE;
    private float elapsed,age,bx,by,fromX,fromY,side,wait,rotation;
    private int variant;
    private final Path flap=new Path();
    boolean active(){return step!=Step.FREE;}
    boolean crossing(){return step==Step.LEAVE || step==Step.AWAY || step==Step.RETURN;}
    boolean boxVisible(){return active()&&!crossing();}
    boolean hidden(){return step==Step.AWAY;}
    boolean behindRim(){return step==Step.INSIDE || (step==Step.ENTER && elapsed>.45f) || (step==Step.EXIT && elapsed<.18f);}
    float rim(CatBrain b){return by-.31f*unit(b);}
    private float unit(CatBrain b){return b.rig.baseHeightDp*b.dp*b.size;}
    private void stage(Step value){step=value;elapsed=0;}
    void stop(){stage(Step.FREE);rotation=0;}
    private static float clamp(float v,float l,float r){return l>r?(l+r)/2:Math.max(l,Math.min(r,v));}
    void box(CatBrain b){
        b.go(CatBrain.WALK);b.running=false;b.lastBox=b.time;
        float u=unit(b);
        side=b.x<(b.safeR+b.safeL)/2?1:-1;
        bx=clamp(b.x+side*u*1.6f,b.safeL+.6f*u,b.safeR-.6f*u);
        by=clamp(b.y+(b.rnd.nextFloat()-.5f)*u,b.safeT+1.2f*u,b.safeB-.18f*u);
        variant=(variant+1+b.rnd.nextInt(2))%3;
        age=0;rotation=0;wait=2+b.rnd.nextFloat()*3;
        stage(Step.APPROACH);
        b.target(bx-side*.72f*u,by);
    }
    void outside(CatBrain b){
        b.go(CatBrain.WALK);b.running=false;b.lastTrip=b.time;
        side=b.x<(b.safeR+b.safeL)/2?-1:1;
        float u=unit(b);
        bx=side<0?b.safeL-u:b.safeR+u;
        by=clamp(b.y,b.safeT+1.12f*u,b.safeB-.1f*u);
        wait=1.5f+b.rnd.nextFloat()*2;
        stage(Step.LEAVE);b.target(bx,by);
    }
    private static float smooth(float t){return t*t*(3-2*t);}
    private void jump(CatBrain b,Step s){fromX=b.x;fromY=b.y;stage(s);b.setSprite("walk_side");}
    void update(CatBrain b,float dt){
        elapsed+=dt;age+=dt;
        float u=unit(b);
        switch(step){
            case APPROACH:case LEAVE:case RETURN:
                b.walk(dt);
                if(b.moving && elapsed<13)return;
                b.moving=false;b.vx=b.vy=0;
                if(step==Step.APPROACH){stage(Step.SNIFF);b.setSprite("walk_side");b.facing=side;}
                else if(step==Step.LEAVE){stage(Step.AWAY);}
                else b.go(CatBrain.IDLE_SIT);
                break;
            case AWAY:
                if(elapsed>wait){
                    b.dirtySteps=b.allowPrints?16:0;stage(Step.RETURN);
                    b.target(clamp(bx-side*u*2.1f,b.safeL+.65f*u,b.safeR-.65f*u),by);
                }break;
            case SNIFF:
                float sniff=(float)Math.sin(Math.PI*elapsed*2.5);
                b.rot=side*(5+3*sniff);b.offX=side*u*.035f*(1+sniff);
                if(elapsed>1.55f){b.rot=0;if(variant==2)stage(Step.TIP);else jump(b,Step.ENTER);}
                break;
            case TIP:
                float tip=Math.min(1,elapsed/.65f);
                rotation=side*84*smooth(tip);b.offX=side*u*.09f*(float)Math.sin(Math.PI*tip);
                if(elapsed>1.6f)b.go(CatBrain.WALK);
                break;
            case ENTER:case EXIT:
                boolean entering=step==Step.ENTER;
                float t=Math.min(1,elapsed/(variant==0?.77f:1.0f));
                b.x=fromX+((entering?bx:bx-side*.70f*u)-fromX)*smooth(t);
                b.y=fromY+(by-fromY)*t;
                b.offY=-u*(variant==0?.55f:.34f)*(float)Math.sin(Math.PI*t);
                b.rot=side*(float)Math.sin(2*Math.PI*t)*10;
                if(t==1){
                    b.rot=0;if(entering){stage(Step.INSIDE);b.setSprite("sit_front");}
                    else b.go(CatBrain.IDLE_SIT);
                }break;
            case INSIDE:
                b.offY=u*(.34f+.075f*(float)Math.sin(elapsed*3));
                if(elapsed>wait)jump(b,Step.EXIT);
                break;
            default:break;
        }
    }
    void drawBox(Canvas c, Paint p,CatBrain b){
        if(!boxVisible())return;
        float u=unit(b),t=Math.min(1,age/.42f);
        c.save();c.translate(bx,by-(1-smooth(t))*.24f*u);
        c.scale(u*(.85f+.15f*t),u*(.85f+.15f*t));c.rotate(rotation,side*.36f,0);
        p.setColor(0xffbc8757);c.drawRect(-.38f,-.33f,.38f,0,p);
        p.setColor(0xff715039);c.drawOval(-.38f,-.385f,.38f,-.275f,p);
        p.setColor(0xffedbc83);c.drawRect(-.38f,-.31f,.38f,-.012f,p);
        p.setColor(0xffd9a574);c.drawRect(-.06f,-.31f,.06f,-.012f,p);
        for(int sign=-1;sign<=1;sign+=2){
            flap.reset();flap.moveTo(sign*.38f,-.32f);flap.lineTo(sign*.50f,-.29f);
            flap.lineTo(sign*.41f,-.40f);flap.lineTo(sign*.34f,-.38f);flap.close();
            p.setColor(0xffe3ad78);c.drawPath(flap,p);
        }
        c.restore();
    }
}
