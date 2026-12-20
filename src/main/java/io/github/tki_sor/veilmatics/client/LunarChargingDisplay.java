package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.LunariumPart;
import io.github.tki_sor.veilmatics.server.LunarCrownFit;
import io.github.tki_sor.veilmatics.simulation.MoonMirror;
import io.github.tki_sor.veilmatics.server.MoonCrownBearing;
import io.github.tki_sor.veilmatics.server.VoxelPlantBlock;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid=Veilmatics.MOD_ID,value=Dist.CLIENT)
public final class LunarChargingDisplay implements BlockEntityRenderer<MoonCrownBearing,LunarChargingDisplay.Crown>{
    private static final int CASE=0xff34505a, EDGE=0xff758e93, COPPER=0xffb47d54, SILVER=0xffa2b7ba, SHADE=0xff213239;
    private static final AssemblyGeometry.Plan BED=bed(),CONTACT=contact(),RAM=ram(),JAW=jaw(),DIODE=diode();
    public static final class Crown extends BlockEntityRenderState{boolean formed,low,collecting;float open;}
    @SubscribeEvent public static void register(RegisterEvent e){
        e.register(ClientRegistries.BLOCK_ENTITY_RENDERER,ContentRegistry.MOON_CROWN_BEARING.getId(),
                ()->(BlockEntityRendererProvider<MoonCrownBearing,Crown>)(c->new LunarChargingDisplay()));
    }
    @Override public Crown createRenderState(){return new Crown();}
    @Override public boolean shouldRender(MoonCrownBearing e,Vec3 camera){return e.getBlockPos().getY()<=WorkshopCutaway.ceiling() && e.getBlockPos().distToCenterSqr(camera)<64*64;}
    @Override public void extractRenderState(MoonCrownBearing e,Crown s,float partial,Vec3 c,ModelFeatureRenderer.CrumblingOverlay overlay){
        BlockEntityRenderer.super.extractRenderState(e,s,partial,c,overlay);
        var b=e.getBlockState();s.formed=b.getValue(VoxelPlantBlock.FORMED);
        boolean open=b.getValue(LunariumPart.Aperture.EXPOSED);s.collecting=open;
        s.low=e.getLevel()!=null&&LunarCrownFit.low(e.getLevel(),e.getBlockPos());
        s.open=(e.getLevel()==null||WorkshopMotion.reduced())?(open?1:0):e.opening(open,e.getLevel().getGameTime(),partial);
    }
    @Override public void submit(Crown s,PoseStack p,SubmitNodeCollector o,CameraRenderState cam){
        if(!s.formed)return;p.pushPose();p.translate(.5,LunarCrownFit.pivot(s.low),.5);crown(p,o,s.open,s.lightCoords,s.low,s.collecting);p.popPose();
    }
    static void crown(PoseStack p,SubmitNodeCollector o,float open,int light){
        crown(p,o,open,light,false,open>0);
    }
    private static void crown(PoseStack p,SubmitNodeCollector o,float open,int light,boolean low,boolean collecting){
        emit(p,o,LunarCrescentOptic.FIXED,light);
        // The polished silver catches the admitted moonlight. Neither the cast
        // backs nor the journals are luminous, and the crystal is still brightest.
        int reflection=Math.max(light & 0xffff, collecting?(int)(open*132):0) | (light & 0xffff0000);
        int opticalLight=Math.max(light & 0xffff, collecting?(int)(open*172):0) | (light & 0xffff0000);
        emit(p,o,LunarCrescentOptic.GLASS,opticalLight);
        for(int side=0;side<2;side++){
            p.pushPose();p.rotateDegrees(Axis.YP,side*180);p.translate(0,0,MoonMirror.HINGE);
            p.rotateDegrees(Axis.XP,MoonMirror.pitch(open,low));
            emit(p,o,LunarCrescentOptic.MIRROR,light);emit(p,o,LunarCrescentOptic.LINING,reflection);p.popPose();
        }
    }
    private static final AssemblyGeometry.Plan CONTACT_GUIDE=contactGuide();
    static void socket(VesselRenderer.State s,PoseStack p,SubmitNodeCollector o){
        p.pushPose();p.translate(.5,.5,.5);
        switch(s.facing){case EAST->p.rotateDegrees(Axis.YP,-90);case WEST->p.rotateDegrees(Axis.YP,90);
            case SOUTH->p.rotateDegrees(Axis.YP,180);case UP->p.rotateDegrees(Axis.XP,90);
            case DOWN->p.rotateDegrees(Axis.XP,-90);default->{}}
        // Socket faces are local north (including on suspended/vertical ports).
        // The cast plinth is baked; only its roller tray and transaction move here.
        p.translate(0,-.285,-.235);emit(p,o,BED,s.lightCoords);
        float t=s.time;
        if(s.vent){
            boolean paid=s.recipe==1, waiting=s.recipe==2;
            float cycle=WorkshopMotion.reduced()&&paid?4:t;
            float grip=paid?ease(cycle,.45f,2.20f)*(1-ease(cycle,6.25f,7.8f)):0;
            for(int side=-1; side<=1; side+=2){
                p.pushPose();p.translate(side*(.214f-.073f*grip),.037,0);
                if(side<0)p.rotateDegrees(Axis.YP,180);
                emit(p,o,JAW,s.lightCoords);p.popPose();
            }
            float stroke=paid?ease(cycle,2.02f,3.85f)*(1-ease(cycle,5.02f,6.47f)):0;
            float headTop=.278f-.158f*stroke;
            for(int side=-1;side<=1;side+=2){
                // Telescopes join the moving head and the cast bridge even at full stroke.
                p.pushPose();p.translate(side*.088,headTop,.045);p.scale(1,.335f-headTop,1);
                emit(p,o,CONTACT_GUIDE,s.lightCoords);p.popPose();
            }
            p.pushPose();p.translate(0,-.158f*stroke,0);emit(p,o,CONTACT,s.lightCoords);
            // Only a single closure witness. A paid cell stranded at the exit
            // remains the charged item, but never sparks a second time.
            if(paid&&t>=3.85f&&t<5.05f){
                p.translate(0,.227,-.026);emit(p,o,DIODE,s.lightCoords);
            }
            p.popPose();
            if(s.spare!=null){
                p.pushPose();p.translate(0,.049,-.112f*(1-(waiting?1:ease(cycle,0,1.7f))));
                CarriedPart.rest(s.spare,p,o,s.lightCoords,.314f,.056f);p.popPose();
            }
        }else{
            float push=s.recipe==3?ease(t,.35f,4.9f):0;
            float travel=push*(1-ease(t,5.05f,7.6f));
            p.pushPose();p.translate(0,0,-.188f*travel);emit(p,o,RAM,s.lightCoords);p.popPose();
            if(s.spare!=null){
                p.pushPose();p.translate(0,.049,-.192f*push);
                CarriedPart.rest(s.spare,p,o,s.lightCoords,.314f,.056f);p.popPose();
            }
        }
        p.popPose();
    }
    private static float ease(float t,float a,float b){float x=Math.clamp((t-a)/(b-a),0,1);return x*x*(3-2*x);}
    private static AssemblyGeometry.Point pt(double x,double y,double z){return new AssemblyGeometry.Point(x,y,z);}
    private static void emit(PoseStack p,SubmitNodeCollector o,AssemblyGeometry.Plan m,int light){MachineAssemblyView.world(p,o,m,AssemblyGeometry.Mode.FORMED,true,2,light);}
    private static AssemblyGeometry.Plan bed(){
        var b=new AssemblyGeometry.Builder();var a=b.part("battery_roller_cradle",AssemblyGeometry.Layer.FRAME);
        for(double x:new double[]{-.181,.181})
            a.box(SHADE,x-.016,-.027,-.179,x+.016,.041,.167);
        for(int i=0;i<4;i++){
            double z=-.129+.084*i;
            a.tube(i==0?SILVER:EDGE,pt(-.184,.015,z),pt(.184,.015,z),.033,0,8,true,true);
        }
        a.finish();return b.build();
    }
    private static AssemblyGeometry.Plan contact(){
        var b=new AssemblyGeometry.Builder();var a=b.part("bipolar_contact_head",AssemblyGeometry.Layer.WORKING);
        a.box(CASE,-.134,.250,.001,.134,.278,.081)
         .box(EDGE,-.083,.278,.028,.083,.293,.071);
        for(double x:new double[]{-.088,.088}){
            a.beam(EDGE,pt(x,.264,.042),pt(x,.258,-.020),.036,.035)
             .tube(COPPER,pt(x,.219,-.022),pt(x,.268,-.022),.027,0,8,true,true);
        }
        a.finish();return b.build();
    }
    private static AssemblyGeometry.Plan contactGuide(){
        var b=new AssemblyGeometry.Builder();var a=b.part("telescoping_contact_post",AssemblyGeometry.Layer.WORKING);
        a.tube(EDGE,pt(0,0,0),pt(0,1,0),.019,0,6,true,true);
        a.finish();return b.build();
    }
    private static AssemblyGeometry.Plan jaw(){
        var b=new AssemblyGeometry.Builder();var a=b.part("spring_cell_guide",AssemblyGeometry.Layer.WORKING);
        a.box(CASE,-.018,-.021,-.093,.024,.044,.093)
         .box(SHADE,-.026,.021,-.074,-.013,.065,.074)
         .box(EDGE,-.012,.044,-.063,.012,.053,.064);
        a.finish();return b.build();
    }
    private static AssemblyGeometry.Plan diode(){
        var b=new AssemblyGeometry.Builder();var a=b.part("charged_cell_witness",AssemblyGeometry.Layer.WORKING);
        a.box(0xff91d3c9,-.043,0,-.021,.043,.013,.017);
        a.finish();return b.build();
    }
    private static AssemblyGeometry.Plan ram(){
        var b=new AssemblyGeometry.Builder();var a=b.part("cell_push_bar",AssemblyGeometry.Layer.WORKING);
        a.box(EDGE,-.154,.046,.139,.154,.087,.163)
         .box(CASE,-.047,.048,.163,.047,.080,.320);
        a.finish();return b.build();
    }
}
