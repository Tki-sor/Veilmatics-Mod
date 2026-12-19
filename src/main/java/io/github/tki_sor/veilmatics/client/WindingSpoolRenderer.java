package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.WindingCharge;
import io.github.tki_sor.veilmatics.server.WindingHeadBlock;
import io.github.tki_sor.veilmatics.simulation.MillTooling;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/// A painted-on coil cannot show a stopped job. Both five-tick half strokes
/// originate in server receipts. A parked order stays wound on its own arbor.
@EventBusSubscriber(modid=Veilmatics.MOD_ID,value=Dist.CLIENT)
public final class WindingSpoolRenderer implements BlockEntityRenderer<WindingCharge,WindingSpoolRenderer.View>{
    private static final int STEPS=24, COPPER=0xffac6947, WIRE=0xffd78d59, LIP=0xffe7b57c,
            STEEL=0xff72858a, RAIL=0xff344e57, GRAPHITE=0xff26363a;
    private static final double LO=MillTooling.START, HI=MillTooling.END;
    private static final AssemblyGeometry.Plan GUIDE=guide(), PUSHER=pusher(), FRAME=rail(false), SHORT_FRAME=rail(true), FINGER=finger(), TAIL=tail(), JAW=jaw(), INNER_LEAD=lead(.169),OUTER_LEAD=lead(.216);
    private static final AssemblyGeometry.Plan[] PACK=new AssemblyGeometry.Plan[STEPS+1], SILHOUETTE=new AssemblyGeometry.Plan[STEPS+1];
    static {for(int i=0;i<=STEPS;i++){PACK[i]=coil(i,true);SILHOUETTE[i]=coil(i,false);}}
    public static final class View extends BlockEntityRenderState{
        Direction toward=Direction.NORTH;float phase=-1,eject;boolean latched,feeding,shortRail;
    }
    @SubscribeEvent public static void register(RegisterEvent e){
        e.register(ClientRegistries.BLOCK_ENTITY_RENDERER,ContentRegistry.WINDING_CHARGE.getId(),
                ()->(BlockEntityRendererProvider<WindingCharge,View>)(context->new WindingSpoolRenderer()));
    }
    @Override public View createRenderState(){return new View();}
    @Override public boolean shouldRender(WindingCharge e,Vec3 cam){
        return e.getBlockPos().getY()<=WorkshopCutaway.ceiling() && e.getBlockPos().distToCenterSqr(cam)<48*48;
    }
    @Override public void extractRenderState(WindingCharge e,View s,float partial,Vec3 cam,ModelFeatureRenderer.CrumblingOverlay overlay){
        BlockEntityRenderer.super.extractRenderState(e,s,partial,cam,overlay);
        s.shortRail=e.getBlockState().getValue(WindingHeadBlock.SHORT_RAIL);
        s.toward=e.getBlockState().getValue(WindingHeadBlock.FACING);s.latched=e.loaded();s.phase=-1;s.eject=0;s.feeding=false;
        if(e.getLevel()==null)return;
        float age=e.getLevel().getGameTime()-e.changedAt()+partial;
        s.feeding=age>=0 && age<5;
        s.phase=e.course(e.getLevel().getGameTime(),partial);
        if(!e.loaded()&&age>=0&&age<5)s.eject=Math.clamp((age-3.4f)/1.6f,0,1);
        if(WorkshopMotion.reduced()){s.eject=0;s.phase=e.loaded()?.5f:-1;}
    }
    @Override public void submit(View s,PoseStack p,SubmitNodeCollector out,CameraRenderState camera){
        p.pushPose();p.translate(.5,.5,.5);
        switch(s.toward){
            case EAST->p.rotateDegrees(Axis.YP,-90);case WEST->p.rotateDegrees(Axis.YP,90);
            case SOUTH->p.rotateDegrees(Axis.YP,180);case UP->p.rotateDegrees(Axis.XP,90);
            case DOWN->p.rotateDegrees(Axis.XP,-90);default->{}
        }
        show(p,out,s,s.blockPos.distToCenterSqr(camera.pos)<26*26);p.popPose();
    }
    /// Used by the handbook with its local demonstration clock; world rendering
    /// instead feeds the same geometry only the paid spool's receipt above.
    static void show(PoseStack p,SubmitNodeCollector out,View s,boolean near){
        if(near)part(p,out,s.shortRail?SHORT_FRAME:FRAME,s.lightCoords);
        drawWorks(p,out,s.phase,s.eject,s.lightCoords,near,s.feeding&&!s.shortRail,s.shortRail);
    }
    static void drawWorks(PoseStack p,SubmitNodeCollector out,float phase,float eject,int light,boolean near){
        drawWorks(p,out,phase,eject,light,near,true,false);
    }
    private static void drawWorks(PoseStack p,SubmitNodeCollector out,float phase,float eject,int light,boolean near,boolean feeding,boolean shortRail){
        double end=MillTooling.guideEnd(shortRail);
        double travel=traverse(phase<0?0:phase<.5?2*phase:2-2*phase);
        double unwrap=smoothStroke(Math.clamp((eject-.30)/.70,0,1));
        double jawRelease=smoothStroke(Math.clamp(eject/.30,0,1));
        if(near){
            double open=jawRelease;
            for(int i=0;i<3;i++){
                p.pushPose();p.rotateDegrees(Axis.ZP,30+120*i);
                p.translate(.086,0,.198);p.rotateDegrees(Axis.YP,(float)(open*-82));
                part(p,out,FINGER,light);p.popPose();
            }
            p.pushPose();p.translate(.225,.215,LO+.006);p.rotateDegrees(Axis.ZP,(float)(eject>0?-26*(1-eject):0));part(p,out,JAW,light);p.popPose();
            if(feeding && phase>=0 && eject==0){p.pushPose();p.translate(0,0,-.465);
                p.scale(1,1,(float)(LO+(end-LO)*travel+.465));part(p,out,TAIL,light);p.popPose();}
            p.pushPose();p.translate(0,0,LO+(end-LO)*travel);part(p,out,GUIDE,light);
            if(phase>=0 && eject==0)part(p,out,phase<=.5?INNER_LEAD:OUTER_LEAD,light);
            p.popPose();
            p.pushPose();p.translate(0,0,unwrap*MillTooling.PUSH);part(p,out,PUSHER,light);p.popPose();
        }
        if(phase<=0)return;
        p.pushPose();p.translate(0,0,unwrap*MillTooling.OUTER_TRAVEL);
        // Equal delivered length per tick: the larger outer course runs
        // slower. Its winding window is 3.4 ticks versus 5 on the first course.
        double ratio=MillTooling.CORE_R/(MillTooling.CORE_R+MillTooling.COURSE_RISE);
        double turns=phase<=.5 ? phase*2 : 1+(phase-.5)*2*(3.4/5)*ratio;
        p.rotateDegrees(Axis.ZP,(float)(turns*360));
        int k=Math.clamp(Math.round((float)((phase<=.5?travel:2-travel)*STEPS/2)),1,STEPS);
        part(p,out,(near?PACK:SILHOUETTE)[k],light);p.popPose();
    }
    private static double smoothStroke(double x){return x*x*(3-2*x);}
    /// Short cam dwells at each end of the lead screw. Most of the working
    /// width is traversed at constant pitch instead of easing the entire span.
    private static double traverse(double x){
        double d=.125, k=1/(1-d);
        if(x<d)return k*x*x/(2*d);
        if(x>1-d){double v=1-x;return 1-k*v*v/(2*d);}
        return k*(x-d*.5);
    }
    private static void part(PoseStack p,SubmitNodeCollector o,AssemblyGeometry.Plan plan,int light){
        MachineAssemblyView.world(p,o,plan,AssemblyGeometry.Mode.FORMED,true,1,light);
    }
    private static AssemblyGeometry.Point pt(double x,double y,double z){return new AssemblyGeometry.Point(x,y,z);}
    private static AssemblyGeometry.Plan rail(boolean shortRail){
        double stop=MillTooling.farStop(shortRail);
        var b=new AssemblyGeometry.Builder();var a=b.part("screw_rail",AssemblyGeometry.Layer.FRAME);
        a.tube(STEEL,pt(.305,.169,-.243),pt(.305,.169,stop+.021),.019,0,8,true,true)
         .box(RAIL,.278,.141,-.257,.342,.202,-.224)
         .box(RAIL,.278,.141,stop,.342,.202,stop+.035);a.finish();return b.build();
    }
    private static AssemblyGeometry.Plan guide(){
        var b=new AssemblyGeometry.Builder();var a=b.part("traverse_eye",AssemblyGeometry.Layer.WORKING);
        a.box(0xff9c7451,.266,.132,-.040,.344,.201,.040)
         .box(LIP,.273,.201,-.033,.335,.215,.033)
         .beam(STEEL,pt(.3,.182,0),pt(.232,.232,0),.034,.034)
         .tube(LIP,pt(.225,.213,-.023),pt(.225,.213,.023),.038,.015,8,true,true);
        a.finish();return b.build();
    }
    private static AssemblyGeometry.Plan finger(){
        var b=new AssemblyGeometry.Builder();var a=b.part("retractable_end_dog",AssemblyGeometry.Layer.WORKING);
        a.box(STEEL,-.015,-.032,-.017,.147,.032,.017)
         .tube(RAIL,pt(.005,-.044,0),pt(.005,.044,0),.032,0,8,true,true);
        a.finish();return b.build();
    }
    private static AssemblyGeometry.Plan jaw(){
        var b=new AssemblyGeometry.Builder();var a=b.part("spring_wire_shear",AssemblyGeometry.Layer.WORKING);
        a.box(RAIL,.045,-.028,-.019,.132,.013,.019)
         .beam(STEEL,pt(.101,0,0),pt(.014,.049,0),.024,.017);
        a.finish();return b.build();
    }
    private static AssemblyGeometry.Plan tail(){
        var b=new AssemblyGeometry.Builder();var a=b.part("running_copper_strand",AssemblyGeometry.Layer.WORKING);
        a.tube(WIRE,pt(.225,.213,0),pt(.225,.213,1),.009,0,6,false,false);
        a.finish();return b.build();
    }
    private static AssemblyGeometry.Plan lead(double radius){
        var b=new AssemblyGeometry.Builder();var a=b.part("wire_from_eye_to_live_turn",AssemblyGeometry.Layer.WORKING);
        double x=.225,y=.213;
        double t=Math.atan2(y,x)+Math.acos(radius/Math.hypot(x,y));
        a.tube(WIRE,pt(x,y,0),pt(radius*Math.cos(t),radius*Math.sin(t),0),.009,0,6,false,false);
        a.finish();return b.build();
    }
    private static AssemblyGeometry.Plan pusher(){
        var b=new AssemblyGeometry.Builder();var a=b.part("ejector_fingers",AssemblyGeometry.Layer.WORKING);
        for(int i=0;i<3;i++){
            double angle=i*Math.PI*2/3+.3, x=Math.cos(angle), y=Math.sin(angle);
            a.beam(GRAPHITE,pt(x*.246,y*.246,LO-.044),pt(x*.246,y*.246,LO-.009),.059,.055)
             .beam(STEEL,pt(x*.184,y*.184,LO-.008),pt(x*.25,y*.25,LO-.008),.026,.049);
        }a.finish();return b.build();
    }
    private static AssemblyGeometry.Plan coil(int cuts,boolean detailed){
        var b=new AssemblyGeometry.Builder();if(cuts==0)return b.build();
        var a=b.part("drawn_copper_winding",AssemblyGeometry.Layer.WORKING);
        // Outer course runs back in the opposite direction. Halfway has a
        // real full-width inner course, not a bar of copper or a filled drum.
        for(int layer=0;layer<2;layer++){
            int n=Math.clamp(cuts-12*layer,0,12);if(n==0)break;
            double r=MillTooling.CORE_R+MillTooling.COURSE_RISE*layer, step=(HI-LO)/12, start=layer==0?LO:HI, sign=layer==0?1:-1;
            double z=start+sign*n*step;
            a.tube(COPPER,pt(0,0,Math.min(start,z)),pt(0,0,Math.max(start,z)),r,.088,detailed?14:8,true,true);
            if(!detailed)continue;
            for(int j=0;j<n;j++){
                // A single sloping turn per course interval, no independent
                // hoops. Broad facets keep the strand readable at 2.5D scale.
                int color=((j&3)==0)?LIP:WIRE;
                for(int k=0;k<8;k++){
                    double u=k/8d, w=(k+1)/8d, t=u*Math.PI*2, v=w*Math.PI*2, radius=r+MillTooling.WIRE_CREST;
                    a.beam(color,pt(radius*Math.cos(t),radius*Math.sin(t),start+sign*(j+u)*step),
                            pt(radius*Math.cos(v),radius*Math.sin(v),start+sign*(j+w)*step),.014,.015);
                }
            }
        }
        a.finish();return b.build();
    }
}
