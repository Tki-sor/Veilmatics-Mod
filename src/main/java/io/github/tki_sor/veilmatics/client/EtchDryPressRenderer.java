package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.EtchDryBed;
import io.github.tki_sor.veilmatics.server.VoxelPlantBlock;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/// The pad under the shoe is dry quartz. The coupon only exists while the
/// installed bill is owned by the platen, not merely while the hall is powered.
@EventBusSubscriber(modid=Veilmatics.MOD_ID,value=Dist.CLIENT)
public final class EtchDryPressRenderer implements BlockEntityRenderer<EtchDryBed,EtchDryPressRenderer.View> {
    private final DeckIcons icons;
    private static final int ENAMEL=0xff344f59,SEAL=0xff25343b,COPPER=0xffbc8656,EDGE=0xff8a9998;
    private static final AssemblyGeometry.Plan FRAME=buildFrame(), SHOE=buildShoe(), ROD=buildRod();
    private EtchDryPressRenderer(BlockEntityRendererProvider.Context c){icons=new DeckIcons(c.itemModelResolver());}
    @SubscribeEvent public static void register(RegisterEvent e){
        e.register(ClientRegistries.BLOCK_ENTITY_RENDERER,ContentRegistry.ETCHING_DRY_WORK.getId(),
                ()->(BlockEntityRendererProvider<EtchDryBed,View>)EtchDryPressRenderer::new);
    }
    public static final class View extends BlockEntityRenderState{
        Direction drive=Direction.NORTH,entry=Direction.NORTH;
        boolean formed;float approach,pressure,reach;
        ItemStackRenderState wafer;
    }
    @Override public View createRenderState(){return new View();}
    @Override public boolean shouldRender(EtchDryBed e,Vec3 camera){
        return e.getBlockPos().getY()<=WorkshopCutaway.ceiling()&&BlockEntityRenderer.super.shouldRender(e,camera);
    }
    @Override public net.minecraft.world.phys.AABB getRenderBoundingBox(EtchDryBed e){
        return BlockEntityRenderer.super.getRenderBoundingBox(e).inflate(1);
    }
    @Override public void extractRenderState(EtchDryBed e,View s,float partial,Vec3 camera,ModelFeatureRenderer.CrumblingOverlay overlay){
        BlockEntityRenderer.super.extractRenderState(e,s,partial,camera,overlay);
        s.formed=e.getBlockState().getValue(VoxelPlantBlock.FORMED);s.wafer=null;s.pressure=0;
        var level=e.getLevel();if(level==null||!s.formed)return;
        s.drive=e.drive();s.entry=e.entry();s.reach=e.track()?1:.34f;
        if(!e.loaded())return;
        float t=Math.clamp((level.getGameTime()-e.arrival()+partial)/10f,0,1);
        s.approach=t*t*(3-2*t);
        s.wafer=icons.icon(ContentRegistry.ETCHED_CRYSTAL.get(),level);
        float progress=e.travelJ(level.getGameTime(),partial);
        // In-feed, close, dwell under pressure, lift before release. An
        // electrical pause freezes the press at its last paid stroke.
        s.pressure=pressure(progress)*s.approach;
    }
    static float pressure(float progress){
        float closing=Math.clamp((progress-.12f)/.39f,0,1);
        float rising=Math.clamp((progress-.70f)/.27f,0,1);
        return closing*closing*(3-2*closing)*(1-rising*rising*(3-2*rising));
    }
    @Override public void submit(View s,PoseStack p,SubmitNodeCollector out,CameraRenderState view){
        if(!s.formed)return;
        boolean detail=s.blockPos.distToCenterSqr(view.pos)<32*32;
        p.pushPose();p.translate(.5,0,.5);
        drawTool(p,out,s.lightCoords,detail,s.drive,s.pressure);
        p.popPose();
        if(s.wafer!=null){
            float left=(1-s.approach)*s.reach;
            p.pushPose();p.translate(.5f+s.entry.getStepX()*left,.585f+(.412f-.585f)*(1-s.approach)
                    +s.entry.getStepY()*left,.5f+s.entry.getStepZ()*left);
            CarriedPart.rest(s.wafer,p,out,s.lightCoords,.32f,.029f);p.popPose();
        }
    }
    /// Pose origin is the centre of the platen floor. The polished piston
    /// stays in its guide for the entire paid stroke, not just when raised.
    static void drawTool(PoseStack p,SubmitNodeCollector out,int light,boolean detail,Direction drive,float pressure){
        p.pushPose();
        p.rotateDegrees(Axis.YP,switch(drive){case EAST->-90;case WEST->90;case SOUTH->180;default->0;});
        MachineAssemblyView.world(p,out,FRAME,AssemblyGeometry.Mode.FORMED,detail,2,light);
        float offset=.21f*pressure,rodBase=.851f-offset;
        p.pushPose();p.translate(0,rodBase,0);p.scale(1,.924f-rodBase,1);
        MachineAssemblyView.world(p,out,ROD,AssemblyGeometry.Mode.FORMED,detail,2,light);p.popPose();
        p.translate(0,-offset,0);
        MachineAssemblyView.world(p,out,SHOE,AssemblyGeometry.Mode.FORMED,detail,2,light);
        p.popPose();
    }
    private static AssemblyGeometry.Plan buildRod(){
        var b=new AssemblyGeometry.Builder();var a=b.part("guided_pressure_rod",AssemblyGeometry.Layer.WORKING);
        a.tube(EDGE,new AssemblyGeometry.Point(0,0,.02),new AssemblyGeometry.Point(0,1,.02),.041,0,12,false,false);
        a.finish();return b.build();
    }
    private static AssemblyGeometry.Plan buildFrame(){
        var b=new AssemblyGeometry.Builder();var a=b.part("quartz_register_and_press_arch",AssemblyGeometry.Layer.FRAME);
        // Cold quartz sits below the copper ram and is dry even when
        // the neighboring basin is full. The two seats leave the entry open.
        a.box(0xff5c7375,-.271,.499,-.257,.271,.544,.257)
         .box(0xffd2c9af,-.252,.542,-.248,.252,.582,.248);
        // Two ground locating dowels stand out against the warm quartz. The
        // approaches remain open: no raised rail across the infeed path.
        for(double x:new double[]{-.207,.207})
            a.tube(0xff61747a,new AssemblyGeometry.Point(x,.582,-.184),new AssemblyGeometry.Point(x,.634,-.184),.024,0,10,true,true);
        for(double sign:new double[]{-1,1}){
            double x=sign*.318;
            a.box(SEAL,x-.049,.495,-.27,x+.049,.605,-.15)
             .box(ENAMEL,x-.033,.604,-.255,x+.033,.928,-.168)
             .beam(ENAMEL,new AssemblyGeometry.Point(x,.828,-.221),new AssemblyGeometry.Point(x,.909,.063),.059,.073)
             ;
        }
        a.box(ENAMEL,-.368,.901,-.27,.368,.994,-.151)
         .box(EDGE,-.208,.927,-.178,.208,.952,.145)
         .box(ENAMEL,-.122,.914,-.212,.122,.985,.126)
         .tube(COPPER,new AssemblyGeometry.Point(0,.884,.02),new AssemblyGeometry.Point(0,.961,.02),.086,.043,12,true,false);
        a.finish();return b.build();
    }
    private static AssemblyGeometry.Plan buildShoe(){
        var b=new AssemblyGeometry.Builder();var a=b.part("lamination_pressure_shoe",AssemblyGeometry.Layer.WORKING);
        a.box(ENAMEL,-.2,.826,-.164,.2,.861,.164)
         .box(0xffbbc3c0,-.192,.820,-.157,.192,.826,.157);
        a.finish();return b.build();
    }
}
