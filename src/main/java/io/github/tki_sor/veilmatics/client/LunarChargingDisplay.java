package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.LunariumPart;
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
    private static final AssemblyGeometry.Plan LEAF=leaf(),HUB=hub(),BED=bed(),CONTACT=contact(),RAM=ram();
    public static final class Crown extends BlockEntityRenderState{boolean formed;float open;}
    @SubscribeEvent public static void register(RegisterEvent e){
        e.register(ClientRegistries.BLOCK_ENTITY_RENDERER,ContentRegistry.MOON_CROWN_BEARING.getId(),
                ()->(BlockEntityRendererProvider<MoonCrownBearing,Crown>)(c->new LunarChargingDisplay()));
    }
    @Override public Crown createRenderState(){return new Crown();}
    @Override public boolean shouldRender(MoonCrownBearing e,Vec3 camera){return e.getBlockPos().getY()<=WorkshopCutaway.ceiling() && e.getBlockPos().distToCenterSqr(camera)<64*64;}
    @Override public void extractRenderState(MoonCrownBearing e,Crown s,float partial,Vec3 c,ModelFeatureRenderer.CrumblingOverlay overlay){
        BlockEntityRenderer.super.extractRenderState(e,s,partial,c,overlay);
        var b=e.getBlockState();s.formed=b.getValue(VoxelPlantBlock.FORMED);
        boolean open=b.getValue(LunariumPart.Aperture.EXPOSED);
        s.open=(e.getLevel()==null||WorkshopMotion.reduced())?(open?1:0):e.opening(open,e.getLevel().getGameTime(),partial);
    }
    @Override public void submit(Crown s,PoseStack p,SubmitNodeCollector o,CameraRenderState cam){
        if(!s.formed)return;p.pushPose();p.translate(.5,.684,.5);crown(p,o,s.open,s.lightCoords);p.popPose();
    }
    static void crown(PoseStack p,SubmitNodeCollector o,float open,int light){
        emit(p,o,HUB,light);
        for(int i=0;i<6;i++){
            p.pushPose();p.rotateDegrees(Axis.YP,30+60*i);p.translate(0,0,.164);
            // Stowed as a steep louvred turret by day; unfold the specular
            // faces to the real zenith at night. No beam or emissive wall.
            p.rotateDegrees(Axis.XP,-74+54*open);emit(p,o,LEAF,light);p.popPose();
        }
    }
    static void socket(VesselRenderer.State s,PoseStack p,SubmitNodeCollector o){
        p.pushPose();p.translate(.5,.5,.5);
        switch(s.facing){case EAST->p.rotateDegrees(Axis.YP,-90);case WEST->p.rotateDegrees(Axis.YP,90);
            case SOUTH->p.rotateDegrees(Axis.YP,180);case UP->p.rotateDegrees(Axis.XP,90);
            case DOWN->p.rotateDegrees(Axis.XP,-90);default->{}}
        p.translate(0,s.vent?-.014:-.231,-.291);emit(p,o,BED,s.lightCoords);
        float t=s.time;
        if(s.vent){
            float clamp=s.recipe==2?1:s.recipe!=1?0:Math.clamp((t-1)/2,0,1)*(1-Math.clamp((t-6)/2,0,1));
            p.pushPose();p.translate(0,-.119f*clamp,0);emit(p,o,CONTACT,s.lightCoords);p.popPose();
            if(s.spare!=null){p.pushPose();p.translate(0,.059f,-.105f*(1-Math.clamp(t/2,0,1)));
                CarriedPart.rest(s.spare,p,o,s.lightCoords,.20f,.055f);p.popPose();}
        }else{
            float f=s.recipe==3?Math.clamp(t/7,0,1):0;
            p.pushPose();p.translate(0,0,-.157f*(f<.72?f/.72:(1-f)/.28));emit(p,o,RAM,s.lightCoords);p.popPose();
            if(s.spare!=null){p.pushPose();p.translate(0,.059,-.18f*f);CarriedPart.rest(s.spare,p,o,s.lightCoords,.20f,.055f);p.popPose();}
        }p.popPose();
    }
    private static AssemblyGeometry.Point pt(double x,double y,double z){return new AssemblyGeometry.Point(x,y,z);}
    private static void emit(PoseStack p,SubmitNodeCollector o,AssemblyGeometry.Plan m,int light){MachineAssemblyView.world(p,o,m,AssemblyGeometry.Mode.FORMED,true,2,light);}
    private static AssemblyGeometry.Plan leaf(){
        var b=new AssemblyGeometry.Builder();var a=b.part("hinged_silvered_collector_facet",AssemblyGeometry.Layer.WORKING);
        var l=pt(-.072,.010,.024);var r=pt(.072,.010,.024);var tl=pt(-.127,.038,.252);var tr=pt(.127,.038,.252);
        a.quad(0xff637e84,l,tl,tr,r).quad(CASE,r,tr,tl,l)
         .quad(0xff719a9c,pt(-.047,.017,.033),pt(-.100,.045,.243),pt(.100,.045,.243),pt(.047,.017,.033))
         .quad(SILVER,pt(-.096,.0455,.232),pt(-.100,.0455,.242),pt(.099,.0455,.242),pt(.096,.0455,.232))
         .beam(EDGE,l,tl,.018,.019).beam(EDGE,r,tr,.018,.019)
         .beam(COPPER,pt(0,-.012,.020),pt(0,.024,.246),.023,.020)
         .tube(COPPER,pt(-.079,0,0),pt(.079,0,0),.022,.009,8,true,true);
        a.finish();return b.build();
    }
    private static AssemblyGeometry.Plan hub(){
        var b=new AssemblyGeometry.Builder();var a=b.part("crown_well",AssemblyGeometry.Layer.FRAME);
        a.tube(CASE,pt(0,-.100,0),pt(0,-.010,0),.19,.095,12,true,true)
         .tube(EDGE,pt(0,-.011,0),pt(0,.001,0),.173,.104,12,true,true)
         .tube(0xff416e78,pt(0,-.052,0),pt(0,-.032,0),.092,0,8,true,true);
        a.finish();return b.build();
    }
    private static AssemblyGeometry.Plan bed(){
        var b=new AssemblyGeometry.Builder();var a=b.part("battery_roller_cradle",AssemblyGeometry.Layer.FRAME);
        for(double x:new double[]{-.16,.16})a.box(CASE,x-.019,-.031,-.145,x+.019,.063,.159);
        for(int i=0;i<4;i++){double z=-.104+.075*i;a.tube(EDGE,pt(-.16,.008,z),pt(.16,.008,z),.029,0,8,false,false);}
        a.finish();return b.build();
    }
    private static AssemblyGeometry.Plan contact(){
        var b=new AssemblyGeometry.Builder();var a=b.part("bipolar_contact_head",AssemblyGeometry.Layer.WORKING);
        a.box(CASE,-.153,.223,.067,.153,.267,.117);
        for(double x:new double[]{-.082,.082})
            a.beam(EDGE,pt(x,.235,.080),pt(x,.233,-.011),.042,.042)
             .tube(COPPER,pt(x,.183,-.013),pt(x,.237,-.013),.022,0,8,true,true);
        a.finish();return b.build();
    }
    private static AssemblyGeometry.Plan ram(){
        var b=new AssemblyGeometry.Builder();var a=b.part("cell_push_bar",AssemblyGeometry.Layer.WORKING);
        a.box(EDGE,-.121,.043,.118,.121,.089,.141).box(CASE,-.046,.047,.14,.046,.080,.236);
        a.finish();return b.build();
    }
}
