package io.github.tki_sor.veilmatics.client;

import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.List;
import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import io.github.tki_sor.veilmatics.client.processscene.BenchStand;
import io.github.tki_sor.veilmatics.server.PressHallLayouts;
import io.github.tki_sor.veilmatics.server.PressHallPlan;
import io.github.tki_sor.veilmatics.server.PressHullSketch;
import io.github.tki_sor.veilmatics.server.VoxelPlant;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/// Legal editable examples derived through the real family survey. The
/// research and JEI cameras inspect the exact same production geometry, not
/// a hand-drawn outline or a second press model.
public final class PressHallExhibit {
    private record Placed(BlockPos pos,BlockState state){}
    private final AssemblyGeometry.Plan geometry;
    private final List<Placed> original,controls;
    private final List<PressHallPlan.Bay> dies;
    private final BlockPos origin;
    private final float x,y,z;
    public final int width,height,depth;
    private final BenchStand base;
    private final PortalPressExhibit portal;
    public static final int PORTAL_FIRST=3, OPTIONS=6, PORTAL_CROWN=OPTIONS;
    public PressHallExhibit(int style){
        if(style>=PORTAL_FIRST){
            portal=style==PORTAL_CROWN?new PortalPressExhibit(2,true,true):new PortalPressExhibit(style-PORTAL_FIRST);
            width=portal.width;height=portal.height;depth=portal.depth;
            x=y=z=0;geometry=null;original=controls=List.of();dies=List.of();origin=BlockPos.ZERO;base=null;
            return;
        }
        portal=null;
        var build=PressHallLayouts.build(BlockPos.ZERO,style);
        origin=build.control();
        var snapshot=VoxelPlant.preview(origin,p->build.body().getOrDefault(p,Blocks.AIR.defaultBlockState()));
        var size=snapshot.bounds();width=size.x();height=size.y();depth=size.z();
        x=(size.min().getX()+size.max().getX()+1)*.5f-origin.getX();
        y=(size.min().getY()+size.max().getY()+1)*.5f-origin.getY();
        z=(size.min().getZ()+size.max().getZ()+1)*.5f-origin.getZ();
        base=new BenchStand(width,depth,-.5*height);
        geometry=PressHullGeometry.build(PressHullSketch.decode(PressHullSketch.encode(origin,snapshot)));
        dies=PressHallPlan.read(snapshot).bays();
        var places=new ArrayList<Placed>();var open=new ArrayList<Placed>();
        for(var s:snapshot.parts().values()){
            var p=s.pos().subtract(origin);
            places.add(new Placed(p,s.state()));
            if(s.pos().equals(origin)||s.role().equals(PressHallPlan.BED))
                open.add(new Placed(p,VoxelPlant.projected(snapshot,s,s.state())));
        }
        original=List.copyOf(places);controls=List.copyOf(open);
    }
    public int stations(){return portal==null?dies.size():portal.stations();}
    public boolean sharedDrive(){return portal!=null;}
    public int work(boolean broad){
        if(portal!=null)return portal.work();
        return dies.stream().mapToInt(d->(broad?io.github.tki_sor.veilmatics.server.PressDieWork.CROWN:
            io.github.tki_sor.veilmatics.server.PressDieWork.FLAT).workJ(d.span())).min().orElse(0);
    }
    public void draw(BenchRenderer.Canvas c,AssemblyGeometry.Mode mode,float cycle,boolean broad){
        if(portal!=null){portal.draw(c,mode,cycle);return;}
        base.submit(c);
        var pose=c.pose();pose.pushPose();
        pose.rotateDegrees(Axis.YP,180);
        pose.translate(-x,-y,-z);
        if(mode!=AssemblyGeometry.Mode.RAW)c.assembly(geometry,mode);
        for(var s:mode==AssemblyGeometry.Mode.RAW?original:controls){
            // Canvas.block corrects its own handedness. Undo that correction
            // at this local part so its original world port faces the live side.
            var p=s.pos();pose.pushPose();pose.translate(p.getX()+.5,p.getY()+.5,p.getZ()+.5);
            pose.rotateDegrees(Axis.YP,180);
            c.block(s.state(),0,0,0,1);pose.popPose();
        }
        if(mode==AssemblyGeometry.Mode.FORMED||mode==AssemblyGeometry.Mode.SECTION)
            for(int i=0;i<dies.size();i++){
                var d=dies.get(i);var p=d.die().subtract(origin);
                pose.pushPose();pose.translate(p.getX(),p.getY(),p.getZ());
                PressHallMotion.illustrate(pose,c.out(),d.span(),(cycle+.17f*i)%1,broad);
                pose.popPose();
            }
        pose.popPose();
    }
}
