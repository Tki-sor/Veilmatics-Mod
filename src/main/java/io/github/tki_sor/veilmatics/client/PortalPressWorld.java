package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.server.PressBayEntity;
import io.github.tki_sor.veilmatics.server.PortalPressCycle;
import io.github.tki_sor.veilmatics.server.PortalPressMotion;
import io.github.tki_sor.veilmatics.server.PortalPressFrameProfile;
import io.github.tki_sor.veilmatics.server.PortalPressArtProfile;
import io.github.tki_sor.veilmatics.server.PortalPressArtSample;
import io.github.tki_sor.veilmatics.server.PressFlywheelProfile;
import io.github.tki_sor.veilmatics.server.PortalPressPlan;
import io.github.tki_sor.veilmatics.server.PressCrossbarDrive;
import io.github.tki_sor.veilmatics.server.PressHallPlan;
import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import net.minecraft.util.LightCoordsUtil;
import org.jspecify.annotations.Nullable;
import io.github.tki_sor.veilmatics.server.PressDieWork;
import io.github.tki_sor.veilmatics.server.PressHallCabinet;
import io.github.tki_sor.veilmatics.server.PressPortalSketch;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import static io.github.tki_sor.veilmatics.client.PortalPressRamGeometry.*;

/// The C-shaped press draws the measured paid phase on one shared axle.
/// Each real die receives its own short box and tools; an empty span moves nothing there.
final class PortalPressWorld {
    private static final boolean GRAY=Boolean.getBoolean("veil.portal.press.gray");

    private static final WeakHashMap<PressPortalSketch.Shape,Cached[]> SHAPES=new WeakHashMap<>();
    private static final double DIE_MAT=.402;
    private record Stock(double x,double y,double z,int kind,int count,float fitY,boolean stamping){}

    private record Cached(Forms form,PortalPressDriveCrown.Plan axle,PressFlywheelProfile wheel,double baseY,
                          AssemblyGeometry.@Nullable Plan alternateLower,AssemblyGeometry.@Nullable Plan alternateUpper){}
    record Frame(BlockPos at,Direction forward,Cached ready,double slideY,double progress,
                 List<Stock> stocks,PressPortalSketch.Shape shape,PressPortalSketch.Motion motion,int cabinetSide,double cabinetX){}

    private static Cached cached(PressPortalSketch.Shape shape,int toolMask){
        var art=castStyle(shape);
        int index=(art==null?0:1+art.ordinal())*(1<<PortalPressPlan.MAX_DIES)+toolMask;
        var body=SHAPES.computeIfAbsent(shape,p->new Cached[(1+PortalPressArtProfile.Variant.values().length)<<PortalPressPlan.MAX_DIES]);
        if(body[index]==null){
            var fitted=survey(shape,toolMask);
            var right=shape.front().getClockWise();
            var axis=shape.crown().stream().map(p->(int)local(shape,p,right)).toList();
            var rear=shape.front().getOpposite();
            var back=shape.rear().stream().map(p->new PortalCPressGeometry.BackPiece(
                local(shape,p,right),p.getY()-shape.link().getY(),local(shape,p,rear))).toList();
            var axle=PortalPressDriveCrown.crown(axis,GRAY);
            if(art==null)body[index]=new Cached(PortalCPressGeometry.build(fitted,back,GRAY),
                axle,PressFlywheelProfile.STANDARD,0,null,null);
            else{
                // Each accepted die/ram pair contributes one local slide
                // and its own die. Extensions carry only a through shaft.
                // The castings use the real floor as their vertical origin.
                body[index]=new Cached(PortalPressArtGeometry.buildLine(shape,art,GRAY,toolMask),
                    axle,PortalPressArtSample.wheel(art),shape.floorY()-shape.link().getY(),null,null);
            }
        }
        return body[index];
    }

    private static PortalPressArtProfile.@Nullable Variant castStyle(PressPortalSketch.Shape shape){
        return PortalPressArtSample.isArtLine(shape)?PortalPressArtSample.variant():null;
    }

    /// Illustrative only; the Bench UI cannot buy work or reserve a real die.
    /// World and UI still use the same measured castings, local sliders and tooling.
    static void illustrate(PressPortalSketch.Shape shape,PressHallPlan.@Nullable Drive drive,float cycle,
                           BenchRenderer.Canvas c,AssemblyGeometry.Mode mode){
        illustrate(shape,drive,cycle,c,mode,null);
    }

    static void illustrate(PressPortalSketch.Shape shape,PressHallPlan.@Nullable Drive drive,float cycle,
                           BenchRenderer.Canvas c,AssemblyGeometry.Mode mode,@Nullable BlockPos loadedCrown){
        double progress=Math.clamp(cycle,0,1),displacement=PortalPressMotion.displacement(shape.span(),progress);
        boolean stamping=progress>=PortalPressCycle.CONTACT;
        int tools=0;
        var sample=new ArrayList<Stock>();
        for(int i=0;i<shape.seats().size();i++){
            var pos=shape.seats().get(i).die();
            boolean crown=pos.equals(loadedCrown);
            if(crown)tools|=1<<i;
            // The verified deep-die example retains the other physical
            // tool on this crosshead, but never loads it in the exhibit.
            if(mode==AssemblyGeometry.Mode.EXPLODED||loadedCrown!=null&&!crown)continue;
            int kind=(crown?3:1)+(stamping?1:0);
            int count=stamping?(crown?PressDieWork.CROWN:PressDieWork.FLAT).count():1;
            sample.add(new Stock(local(shape,pos,shape.front().getClockWise()),pos.getY()-shape.link().getY(),
                local(shape,pos,shape.front().getOpposite()),kind,count,
                fitBelowTool(kind,count,stamping,shape.slideBottom(displacement)-DIE_REACH-pos.getY()),stamping));
        }
        var motion=drive==null?null:new PressPortalSketch.Motion(shape.link(),
            new PortalPressCycle.Pose(0,0,0,0,0,0,PortalPressCycle.Phase.PARKED),
            0,tools,drive.port(),drive.shaftFace(),true,new PressCrossbarDrive.Rotor(0,0,0));
        var frame=new Frame(shape.link(),shape.front(),cached(shape,tools),
            shape.slideBottom(displacement)-shape.link().getY(),
            progress,List.copyOf(sample),shape,motion,0,0);
        draw(List.of(frame),c.pose(),c.out(),mode,true,Double.POSITIVE_INFINITY,LightCoordsUtil.FULL_BRIGHT);
    }

    static List<Frame> take(PressHallCabinet e,float partial){
        var l=e.getLevel();if(l==null||e.portalShell().isEmpty())return List.of();
        var result=new ArrayList<Frame>();double time=(double)l.getGameTime()+(WorkshopMotion.reduced()?0:partial);
        for(var metal:e.portalShell()){
            var m=e.portalMovement().stream().filter(p->p.link().equals(metal.link())).findFirst().orElse(null);
            int wide=m==null?0:m.wideToolMask();

            var body=cached(metal,wide);
            double progress=m==null?0:m.pose().progress(time);
            double down=m==null?0:m.pose().displacement(time,metal.span());
            var stock=new ArrayList<Stock>();
            for(int i=0;i<metal.seats().size();i++){
                var at=metal.seats().get(i).die();
                if(!l.hasChunkAt(at)||!(l.getBlockEntity(at) instanceof PressBayEntity die))continue;
                int type=die.stockKind(),count=die.visibleCount();
                if(type==0||count<=0)continue;
                // The bed's actual server inventory changes at paid bottom.
                // A predicted visual phase is never used to conjure a product.
                boolean inStroke=m!=null&&m.pose().token()>0&&m.billet(i);
                boolean stamping=inStroke&&(type&1)==0;
                float fitY=inStroke?fitBelowTool(type,count,stamping,metal.slideBottom(down)-DIE_REACH-at.getY()):1;
                stock.add(new Stock(local(metal,at,metal.front().getClockWise()),at.getY()-metal.link().getY(),
                    local(metal,at,metal.front().getOpposite()),type,count,fitY,stamping));
            }
            var mount=PortalPressArtSample.cabinetBase(metal,e.getBlockPos());
            result.add(new Frame(metal.link().subtract(e.getBlockPos()),metal.front(),body,
                metal.slideBottom(down)-metal.link().getY(),progress,List.copyOf(stock),metal,m,
                PortalPressArtSample.cabinetSide(metal,e.getBlockPos()),
                mount==null?0:local(metal,mount,metal.front().getClockWise())));
        }
        return List.copyOf(result);
    }
    /// Fit the real billet and its two formed crown pieces between the
    /// visible paid tool faces. Once the tool clears, use their ordinary size.
    static float fitBelowTool(int type,int count,boolean stamping,double tool){
        // Physical height of the four existing standalone stock models, in texels.
        double height=switch(type) {case 1->2.30;case 2->stamping?.92*.68:.92;case 3->2.05;default->1.58;};
        return (float)Math.clamp((tool-DIE_MAT-.001)/(height/16+Math.max(0,count-1)*.104),.03,1);
    }

    static PortalCPressGeometry.Survey survey(PressPortalSketch.Shape shape,int tools){
        var right=shape.front().getClockWise();var rear=shape.front().getOpposite();
        var dies=new ArrayList<Die>();
        for(int i=0;i<shape.seats().size();i++){
            var s=shape.seats().get(i);
            dies.add(new Die(local(shape,s.die(),right),local(shape,s.die(),rear),
                (tools&(1<<i))!=0?Tool.CROWN:Tool.FLAT));
        }
        var camCells=shape.seats().stream().map(s->s.ram().above()).toList();
        var journals=PortalPressFrameProfile.intermediate(shape.crown(),shape.link(),camCells).stream()
            .map(p->local(shape,p,right)).toList();
        return new PortalCPressGeometry.Survey(local(shape,shape.leftCrown(),right),local(shape,shape.rightCrown(),right),
            shape.floorY()-shape.link().getY(),0,0,dies,journals);
    }
    private static double local(PressPortalSketch.Shape shape,BlockPos pos,Direction along){
        return (pos.getX()-shape.link().getX())*along.getStepX()+(pos.getZ()-shape.link().getZ())*along.getStepZ();
    }

    static void draw(List<Frame> forms,PoseStack stack,SubmitNodeCollector out,AssemblyGeometry.Mode mode,
                     boolean detail,double ceiling,int light){
        for(var frame:forms){
            var base=frame.at();double top=ceiling-base.getY();
            stack.pushPose();stack.translate(base.getX()+.5,base.getY(),base.getZ()+.5);
            stack.rotateDegrees(Axis.YP,180-frame.forward().toYRot());

            var cast=frame.ready();
            var body=cast.form();
            stack.pushPose();stack.translate(0,cast.baseY(),0);
            for(var model:List.of(body.foundation(),body.crown(),body.guides()))
                MachineAssemblyView.world(stack,out,model,mode,detail,top-cast.baseY(),light);
            if(cast.alternateLower()==null)
                MachineAssemblyView.world(stack,out,body.lowerTools(),mode,detail,top-cast.baseY(),light);
            if(frame.cabinetSide()!=0){
                stack.pushPose(); stack.translate(frame.cabinetX(),0,0);
                MachineAssemblyView.world(stack,out,PortalPressArtGeometry.cabinetMount(frame.cabinetSide(),GRAY),
                    mode,detail,top-cast.baseY(),light);
                stack.popPose();
            }
            stack.popPose();
            if(cast.alternateLower()!=null)
                MachineAssemblyView.world(stack,out,cast.alternateLower(),mode,detail,top,light);
            stack.pushPose();stack.translate(0,frame.slideY(),0);
            MachineAssemblyView.world(stack,out,body.slider(),mode,detail,top-frame.slideY(),light);
            MachineAssemblyView.world(stack,out,cast.alternateUpper()==null?body.upperTools():cast.alternateUpper(),
                mode,detail,top-frame.slideY(),light);
            stack.popPose();
            for(var s:frame.stocks())if(s.y()+DIE_MAT<top){
                stack.pushPose();stack.translate(s.x()-.5,s.y()+DIE_MAT,s.z()-.5);
                stack.scale(1,s.fitY(),1);
                PressHallMotion.drawStock(stack,out,s.kind(),s.count(),light,s.stamping());
                stack.popPose();
            }
            power(frame,stack,out,mode,detail,top,light);
            driveCrown(frame,stack,out,mode,detail,top,light);
            stack.popPose();
        }
    }
    private static void driveCrown(Frame f,PoseStack p,SubmitNodeCollector out,AssemblyGeometry.Mode mode,
                                   boolean detail,double ceiling,int light){
        double angle=PortalPressMotion.angle(f.progress());
        PortalPressDriveCrown.shaft(p,out,f.ready().axle(),angle,mode,GRAY,detail,ceiling,light);
        var s=f.shape();var right=s.front().getClockWise();var back=s.front().getOpposite();
        for(var station:s.seats()){
            var die=station.die();
            p.pushPose();p.translate(local(s,die,right),0,local(s,die,back));
            CPressDriveGeometry.station(p,out,s.span(),die.getY()-s.link().getY(),
                f.ready().wheel(),f.progress(),mode,GRAY,detail,ceiling,light);
            p.popPose();
        }
    }
    private static void power(Frame f,PoseStack p,SubmitNodeCollector out,AssemblyGeometry.Mode mode,
                              boolean detail,double ceiling,int light){
        var d=f.motion();
        if(d==null||!d.shaft()||d.input()==null||d.face()==null)return;
        var s=f.shape();var right=s.front().getClockWise();var back=s.front().getOpposite();
        double xx=local(s,d.input(),right),zz=local(s,d.input(),back),y=d.input().getY()-s.link().getY()+.5;
        var wheel=f.ready().wheel();
        if(ceiling<y-wheel.radius())return;
        double dx=d.face().getStepX()*right.getStepX()+d.face().getStepZ()*right.getStepZ();
        double dz=d.face().getStepX()*back.getStepX()+d.face().getStepZ()*back.getStepZ();
        // Only a genuinely coaxial fitted end can carry the side wheel.
        // The local outside-facing axle is mirrored, not time-reversed.
        if(Math.abs(dx)!=1||dz!=0)return;
        p.pushPose();
        p.translate(xx+dx*wheel.outward(),y,zz);
        p.rotateDegrees(Axis.YP,dx<0?180:0);
        double angle=Math.toDegrees(PortalPressMotion.angle(f.progress()))*dx;
        CPressDriveGeometry.end(p,out,wheel,angle,mode,GRAY,detail,ceiling-y,light);
        p.popPose();
    }
}
