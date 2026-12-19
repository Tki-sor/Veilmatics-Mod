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
    private static final AssemblyGeometry.Plan LEAF=leaf(),HUB=hub(),LENS=lens(),BED=bed(),CONTACT=contact(),RAM=ram(),JAW=jaw(),DIODE=diode();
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
        // Two valve shells, not a radial impeller. Rotate about the installed
        // trunnions: their silvered inner faces turn skyward as the slit opens.
        // Either swept shell fits the existing crown cell, including the low rack.
        int opticalLight=Math.max(light & 0xffff, (int)(open*112)) | (light & 0xffff0000);
        emit(p,o,LENS,opticalLight);
        for(int side=0;side<2;side++){
            p.pushPose();p.rotateDegrees(Axis.YP,side*180);p.translate(0,0,.222);
            p.rotateDegrees(Axis.XP,(low?82:125)*open);
            emit(p,o,LEAF,light);p.popPose();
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
        var b=new AssemblyGeometry.Builder();var s=b.part("silvered_clamshell",AssemblyGeometry.Layer.WORKING);
        // Three folds along the shell and three facets across its width.
        // The outside is cast blue-steel. The polished silver belongs inside.
        double[] run={0,-.066,-.153,-.210},rise={.015,.080,.128,.149},span={.142,.210,.229,.216};
        var grid=new AssemblyGeometry.Point[4][4];
        for(int j=0;j<4;j++)for(int i=0;i<4;i++){
            double x=(i==0?-1:i==1?-.48:i==2?.48:1)*span[j];
            grid[j][i]=pt(x,rise[j]-(i==0||i==3?.031:0),run[j]);
        }
        int[] lining={0xffb4c4c1,0xffd5ddcf,0xffaabbbb};
        for(int j=0;j<3;j++)for(int i=0;i<3;i++){
            var l=grid[j][i];var r=grid[j][i+1];var L=grid[j+1][i];var R=grid[j+1][i+1];
            s.quad(i==1?0xff6f878b:EDGE,l,r,R,L).quad(lining[i],L,R,r,l);
        }
        for(int i=0;i<3;i++)s.beam(SILVER,grid[3][i],grid[3][i+1],.012,.015);
        for(int side:new int[]{0,3})for(int j=0;j<3;j++)s.beam(CASE,grid[j][side],grid[j+1][side],.014,.018);
        for(double x:new double[]{-.094,.094}){
            s.tube(COPPER,pt(x-.033,0,0),pt(x+.033,0,0),.023,.009,8,true,true)
             .beam(SHADE,pt(x,.002,0),pt(x,.083,-.092),.024,.029);
        }
        s.finish();return b.build();
    }
    private static AssemblyGeometry.Plan hub(){
        var b=new AssemblyGeometry.Builder();var a=b.part("receiver_neck_and_floating_optic",AssemblyGeometry.Layer.FRAME);
        a.tube(CASE,pt(0,-.132,0),pt(0,-.110,0),.18,.113,12,true,true)
         .tube(SHADE,pt(0,-.042,0),pt(0,-.008,0),.257,.127,12,true,true)
         .tube(EDGE,pt(0,-.009,0),pt(0,.003,0),.235,.173,12,true,true);
        for(int side:new int[]{-1,1})for(int end:new int[]{-1,1}){
            var foot=pt(end*.090,-.126,side*.097);var seat=pt(end*.141,-.021,side*.143);
            a.beam(CASE,foot,seat,.035,.042);
            a.beam(EDGE,seat,pt(end*.141,-.011,side*.218),.027,.031);
            a.tube(COPPER,pt(end*.110,0,side*.222),pt(end*.150,0,side*.222),.031,.012,8,true,true);
        }
        a.tube(SHADE,pt(0,-.075,0),pt(0,-.032,0),.106,.079,12,true,true);
        a.finish();return b.build();
    }
    private static AssemblyGeometry.Plan lens(){
        var b=new AssemblyGeometry.Builder();var a=b.part("polished_lunar_objective",AssemblyGeometry.Layer.WORKING);
        a.tube(0xff427c81,pt(0,-.060,0),pt(0,-.029,0),.087,0,12,true,true)
         .tube(0xff77beb7,pt(0,-.030,0),pt(0,-.021,0),.063,0,12,true,true)
         .tube(0xffcae4d4,pt(0,-.022,0),pt(0,-.016,0),.030,0,12,true,true);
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
