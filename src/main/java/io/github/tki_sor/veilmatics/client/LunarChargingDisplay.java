package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.LunariumPart;
import io.github.tki_sor.veilmatics.server.LunarCrownFit;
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
    private static final AssemblyGeometry.Plan LEAF=leaf(),HUB=hub(),BED=bed(),CONTACT=contact(),RAM=ram(),JAW=jaw(),DIODE=diode();
    public static final class Crown extends BlockEntityRenderState{boolean formed,low;float open;}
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
        s.low=e.getLevel()!=null&&LunarCrownFit.low(e.getLevel(),e.getBlockPos());
        s.open=(e.getLevel()==null||WorkshopMotion.reduced())?(open?1:0):e.opening(open,e.getLevel().getGameTime(),partial);
    }
    @Override public void submit(Crown s,PoseStack p,SubmitNodeCollector o,CameraRenderState cam){
        if(!s.formed)return;p.pushPose();p.translate(.5,LunarCrownFit.pivot(s.low),.5);crown(p,o,s.open,s.lightCoords,s.low);p.popPose();
    }
    static void crown(PoseStack p,SubmitNodeCollector o,float open,int light){
        crown(p,o,open,light,false);
    }
    private static void crown(PoseStack p,SubmitNodeCollector o,float open,int light,boolean low){
        emit(p,o,HUB,light);
        for(int i=0;i<4;i++){
            p.pushPose();p.rotateDegrees(Axis.YP,45+90*i);p.translate(0,0,LunarCrownFit.RADIAL);
            // Stowed as a steep louvred turret by day; unfold the specular
            // faces to the real zenith at night. No beam or emissive wall.
            p.rotateDegrees(Axis.XP,LunarCrownFit.tilt(open,low));emit(p,o,LEAF,light);p.popPose();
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
            // The pocket owns the shell through clamping, payment and retraction.
            // Recipe 2 is a charged cell waiting for a free outlet, not a new cycle.
            boolean paid=s.recipe==1, held=s.recipe==2;
            float close=paid?ease(t,.5f,2.5f)*(1-ease(t,6,8)):0;
            for(int side:new int[]{-1,1}){
                p.pushPose();p.translate(side*(.163f-.05f*close),.035,0);
                if(side<0)p.rotateDegrees(Axis.YP,180);emit(p,o,JAW,s.lightCoords);p.popPose();
            }
            float contact=paid?ease(t,1.8f,3.4f)*(1-ease(t,5.4f,7)):0;
            p.pushPose();p.translate(0,-.117f*contact,0);emit(p,o,CONTACT,s.lightCoords);p.popPose();
            if(s.spare!=null){
                p.pushPose();p.translate(0,.059f,-.107f*(1-(held?1:ease(t,0,2))));
                CarriedPart.rest(s.spare,p,o,s.lightCoords,.20f,.055f);
                if(held||paid&&t>=4){p.translate(.08,.036,0);emit(p,o,DIODE,s.lightCoords);}
                p.popPose();
            }
        }else{
            float f=s.recipe==3?ease(t,0,4.4f)*(1-ease(t,5,7)):0;
            p.pushPose();p.translate(0,0,-.157f*f);emit(p,o,RAM,s.lightCoords);p.popPose();
            if(s.spare!=null){p.pushPose();p.translate(0,.059,-.24f*ease(t,0,7));CarriedPart.rest(s.spare,p,o,s.lightCoords,.20f,.055f);p.popPose();}
        }p.popPose();
    }
    private static float ease(float t,float a,float b){float x=Math.clamp((t-a)/(b-a),0,1);return x*x*(3-2*x);}
    private static AssemblyGeometry.Point pt(double x,double y,double z){return new AssemblyGeometry.Point(x,y,z);}
    private static void emit(PoseStack p,SubmitNodeCollector o,AssemblyGeometry.Plan m,int light){MachineAssemblyView.world(p,o,m,AssemblyGeometry.Mode.FORMED,true,2,light);}
    private static AssemblyGeometry.Plan leaf(){
        var b=new AssemblyGeometry.Builder();var a=b.part("hinged_silvered_collector_facet",AssemblyGeometry.Layer.WORKING);
        // Two silver faces make a shallow folded optical trough. The tip narrows
        // rather than ending in a square shutter; the opposing leaves stay disjoint.
        var leftRoot=pt(-.066,.015,.012);var rightRoot=pt(.066,.015,.012);
        var leftElbow=pt(-.146,.054,.184);var rightElbow=pt(.146,.054,.184);
        var leftTip=pt(-.095,LunarCrownFit.TIP_Y,.295);var rightTip=pt(.095,LunarCrownFit.TIP_Y,.295);
        var seam0=pt(0,.012,.012);var seam1=pt(0,.018,.184);var seam2=pt(0,.038,LunarCrownFit.TIP);
        a.quad(0xffc2cdca,leftRoot,leftElbow,seam1,seam0).quad(0xff899fa2,seam0,seam1,rightElbow,rightRoot)
         .quad(0xffa2b3b4,leftElbow,leftTip,seam2,seam1).quad(0xffd0d8ce,seam1,seam2,rightTip,rightElbow)
         .quad(CASE,seam0,seam1,leftElbow,leftRoot).quad(CASE,rightRoot,rightElbow,seam1,seam0)
         .quad(CASE,seam1,seam2,leftTip,leftElbow).quad(CASE,rightElbow,rightTip,seam2,seam1)
         .beam(CASE,leftRoot,leftElbow,.021,.026).beam(CASE,rightRoot,rightElbow,.021,.026)
         .beam(EDGE,leftElbow,leftTip,.018,.023).beam(EDGE,rightElbow,rightTip,.018,.023)
         .beam(CASE,leftTip,seam2,.018,.022).beam(CASE,seam2,rightTip,.018,.022)
         .beam(COPPER,pt(0,-.015,.015),pt(0,.015,.295),.026,.022)
         .tube(COPPER,pt(-.083,0,0),pt(.083,0,0),.024,.009,8,true,true);
        a.finish();return b.build();
    }
    private static AssemblyGeometry.Plan hub(){
        var b=new AssemblyGeometry.Builder();var a=b.part("crown_well",AssemblyGeometry.Layer.FRAME);
        a.tube(CASE,pt(0,-.100,0),pt(0,-.010,0),.19,.095,12,true,true)
         .tube(EDGE,pt(0,-.011,0),pt(0,.001,0),.173,.104,12,true,true)
         .tube(0xff365966,pt(0,-.052,0),pt(0,-.032,0),.099,0,8,true,true)
         .tube(0xff87c5bf,pt(0,-.033,0),pt(0,-.027,0),.059,0,8,true,true);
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
    private static AssemblyGeometry.Plan jaw(){
        var b=new AssemblyGeometry.Builder();var a=b.part("spring_cell_guide",AssemblyGeometry.Layer.WORKING);
        a.box(EDGE,-.006,-.022,-.070,.027,.018,.072)
         .box(SHADE,-.023,.004,-.063,.012,.040,.060)
         .box(0xffc0b5a2,-.025,.036,-.056,.006,.049,.055);
        a.finish();return b.build();
    }
    private static AssemblyGeometry.Plan diode(){
        var b=new AssemblyGeometry.Builder();var a=b.part("charged_cell_witness",AssemblyGeometry.Layer.WORKING);
        a.box(0xff82c8bd,-.008,0,-.032,.005,.017,.032);
        a.finish();return b.build();
    }
    private static AssemblyGeometry.Plan ram(){
        var b=new AssemblyGeometry.Builder();var a=b.part("cell_push_bar",AssemblyGeometry.Layer.WORKING);
        a.box(EDGE,-.121,.043,.118,.121,.089,.141).box(CASE,-.046,.047,.14,.046,.080,.236);
        a.finish();return b.build();
    }
}
