package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import io.github.tki_sor.veilmatics.server.*;
import java.util.Arrays;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.util.LightCoordsUtil;

/// One native shaped scene for research and JEI. Only the observed tray,
/// real slope and moving stock change states across rendered frames.
public final class LatheCutaway {
    private final LathePlans.Plan plan;
    private BenchRenderer.Models models;
    public LatheCutaway(boolean left,boolean longBed){plan=LathePlans.corner(left,longBed?6:3);}
    ResearchScene.Layout layout(){return new ResearchScene.Layout(-28,36,plan.bedLength()+6.75f,3.4f,4,.1f);}
    float keyframe(){return 49;}
    public void submit(GuiGraphicsExtractor g,ScreenRectangle area,float yaw,float tick,boolean open){
        if(models==null||!models.current())models=new BenchRenderer.Models();
        var l=layout();float y=l.yaw()+yaw;var cached=models;
        g.submitPictureInPictureRenderState(new BenchRenderer.View(area,y,l.pitch(),l.fit(area.width(),area.height(),y,l.pitch()),
                c->draw(cached.on(c),tick,open)));
    }
    void draw(BenchRenderer.Canvas c,float ticks,boolean open){
        var feed=plan.feed();int job=plan.job();
        int load=plan.blanks();int cut=CenterLathe.cut(job);
        float time=open?ticks%(105+cut/100f+28):46;
        int[] pieceStages=new int[load];Arrays.fill(pieceStages,-1);
        if(time<105){
            for(int i=0;i<load;i++){
                float age=time-i*18;
                if(age<0)continue;
                int stage=age<9?0:age<16?1:age<30?2:age<39?3:age<48?4:5+(int)((age-48)/7);
                pieceStages[i]=Math.min(open?7-i:3,stage);
            }
        }
        double cx=(plan.bedLength()-5)*.5,cy=.95,cz=plan.left()?-1.0:1.0;
        for(var cell:plan.cells().entrySet()){
            var pos=cell.getKey();var s=cell.getValue();int i=feed.indexOf(pos);
            if(i>=0){
                int rod=-1;for(int n=0;n<pieceStages.length;n++)if(pieceStages[n]==i){rod=n;break;}
                s=s.setValue(BarFeedCradle.STOCK,rod<0?0:1);
                if(s.is(BAR_FEED_SLIDE.get()))s=s.setValue(BarDropSlide.DEPLOYED,open);
                if(s.is(BAR_TURN_RACK.get())){
                    float clock=rod<0?0:time-rod*18-16;
                    s=s.setValue(BarTurnRack.INDEX,clock<6?0:clock<12?1:2).setValue(BarTurnRack.TURN_LEFT,rod>=0&&plan.left());
                }
            }
            c.block(s,cx-pos.getX(),pos.getY()-cy,cz-pos.getZ(),1);
        }
        if(!open){var p=plan.clearance();c.block(BAY_PANEL.get().defaultBlockState(),cx-p.getX(),p.getY()-cy,cz-p.getZ(),1);}
        if(open&&time>=105&&time<105+cut/100f){
            var s=new VesselRenderer.State();s.centerJob=job;s.stockLength=plan.bedLength();s.facing=plan.axis();
            s.workPaid=Math.round((time-105)*100);s.lightCoords=LightCoordsUtil.FULL_BRIGHT;
            var p=c.pose();p.pushPose();p.translate(cx-plan.chuck().getX(),plan.chuck().getY()-cy,cz-plan.chuck().getZ());
            p.rotateDegrees(Axis.YP,180);p.translate(-.5,-.5,-.5);PortalCar.turnShaft(s,p,c.out());p.popPose();
        }
    }
}
