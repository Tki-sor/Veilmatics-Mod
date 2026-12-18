package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.simulation.CrankTravel;
import io.github.tki_sor.veilmatics.simulation.PressRamTravel;
import net.minecraft.core.Direction;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.PressBayEntity;
import io.github.tki_sor.veilmatics.server.VoxelPlantBlock;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.standalone.SimpleUnbakedStandaloneModel;
import net.neoforged.neoforge.client.model.standalone.StandaloneModelKey;
import net.neoforged.neoforge.registries.RegisterEvent;

/// Models are baked once. Moving the fixed-size shoe and extending only the
/// telescoping rod follows actual station work, not a decorative repeating timer.
@EventBusSubscriber(modid=Veilmatics.MOD_ID,value=Dist.CLIENT)
public final class PressHallMotion implements BlockEntityRenderer<PressBayEntity,PressHallMotion.State>{
    private record Mesh(Identifier id,StandaloneModelKey<BlockStateModelPart> key){}
    private static Mesh mesh(String path){
        var id=Identifier.fromNamespaceAndPath("veilmatics","block/hall_press_"+path);
        return new Mesh(id,new StandaloneModelKey<>(id::toString));
    }
    private static final Mesh SHOE=mesh("moving_shoe"),ROD=mesh("rod_section"), BILLET=mesh("stock_billet"), PLATE=mesh("stock_plate"),
            ROUGH=mesh("stock_crown_raw"), FINISHED=mesh("stock_crown"), TOOL=mesh("crown_die"), CRANK=mesh("eccentric_rotor");
    private static final int[] COLOR={-1};
    public PressHallMotion(BlockEntityRendererProvider.Context unused){}
    @SubscribeEvent static void register(RegisterEvent e){
        e.register(ClientRegistries.BLOCK_ENTITY_RENDERER,ContentRegistry.HALL_PRESS_BED_ENTITY.getId(),
                ()->(BlockEntityRendererProvider<PressBayEntity,State>)PressHallMotion::new);
    }
    @SubscribeEvent static void models(ModelEvent.RegisterStandalone e){
        for(var m:List.of(SHOE,ROD,BILLET,PLATE,ROUGH,FINISHED,TOOL,CRANK))e.register(m.key,SimpleUnbakedStandaloneModel.simpleModelWrapper(m.id));
    }
    private final PressBedLocator locator=new PressBedLocator();
    public static final class State extends BlockEntityRenderState {
        float shoe,high,crankAngle; int stock,count,span; Direction shaft;
        boolean visible,showShoe,fitted;
        PressBedLocator.@org.jspecify.annotations.Nullable View stop;
    }
    @Override public State createRenderState(){return new State();}
    @Override public boolean shouldRenderOffScreen(){return true;}
    @Override public boolean shouldRender(PressBayEntity e,Vec3 eye){
        return eye.distanceToSqr(Vec3.atCenterOf(e.getBlockPos()).add(0,e.strokeSpan()*.5,0))<52*52;
    }
    @Override public AABB getRenderBoundingBox(PressBayEntity e){return new AABB(e.getBlockPos()).expandTowards(0,e.strokeSpan()+.25,0);}
    @Override public void extractRenderState(PressBayEntity b,State state,float partial,Vec3 eye,ModelFeatureRenderer.CrumblingOverlay overlay){
        BlockEntityRenderer.super.extractRenderState(b,state,partial,eye,overlay);
        state.visible=false;state.showShoe=false;state.shaft=null;state.stop=null;var level=b.getLevel();
        if(level==null||b.getBlockPos().getY()>WorkshopCutaway.ceiling()||!b.getBlockState().getValue(VoxelPlantBlock.FORMED))return;
        if(b.underCrosshead()){
            state.stop=locator.take(b,(double)level.getGameTime()+partial);
            return;
        }
        int span=b.strokeSpan();
        state.stock=b.stockKind();state.count=b.visibleCount();state.fitted=b.hasFormingDie();state.shoe=state.high=0;state.visible=true;
        if(span<2)return;
        if(b.getBlockPos().getY()+span<=WorkshopCutaway.ceiling()){
            state.span=span;state.shaft=b.shaftSide();
            state.crankAngle=CrankTravel.angle(b.shaftMotion(),WorkshopMotion.reduced()?10:
                Math.max(0,(level.getGameTime()-b.shaftMoveTick())+partial));
        }
        float tick=Math.max(0,(level.getGameTime()-b.sampleTick())+partial);
        float work=b.poseWork(tick,!WorkshopMotion.reduced());
        float cursor=(state.stock&1)!=0?Math.clamp(work/b.job().workJ(span),0,1):0;
        state.shoe=height(span,cursor);
        state.high=Math.min(span+.12f,WorkshopCutaway.ceiling()+1f-b.getBlockPos().getY());
        state.showShoe=state.shoe<=state.high;
    }
    private static float height(int span,float cursor){
        return PressRamTravel.height(span,cursor);
    }
    /// Shared linked motion for the legal bench example. Only a real world
    /// block entity can provide paid work or real stock to the gameplay renderer.
    public static void illustrate(PoseStack p,SubmitNodeCollector out,int span,float cycle,boolean broad){
        var state=new State();state.visible=state.showShoe=true;
        state.fitted=broad;state.count=broad&&cycle>.81f?2:1;
        state.stock=cycle>.81f?(broad?4:2):(broad?3:1);
        state.shoe=height(span,cycle);state.high=span+.12f;
        state.lightCoords=net.minecraft.util.LightCoordsUtil.FULL_BRIGHT;
        render(state,p,out);
    }
    private static void part(PoseStack p,SubmitNodeCollector out,Mesh m,int light){
        var mesh=Minecraft.getInstance().getModelManager().getStandaloneModel(m.key);
        out.submitBlockModel(p,RenderTypes.solidMovingBlock(),List.of(mesh),COLOR,light,OverlayTexture.NO_OVERLAY,0);
    }
    static void drawStock(PoseStack p,SubmitNodeCollector out,int kind,int count,int light,boolean pressedAtDie){
        if(kind<=0)return;
        var spec=switch(kind){case 1->BILLET;case 2->PLATE;case 3->ROUGH;default->FINISHED;};
        for(int i=0;i<count;i++){
            p.pushPose();p.translate(0,.104*i,0);
            if(pressedAtDie&&kind==2)p.scale(1,.68f,1);
            part(p,out,spec,light);p.popPose();
        }
    }
    @Override public void submit(State s,PoseStack p,SubmitNodeCollector out,CameraRenderState camera){
        PressBedLocator.draw(s.stop,p,out,s.lightCoords);
        render(s,p,out);
    }
    private static void render(State s,PoseStack p,SubmitNodeCollector out){
        if(!s.visible)return;
        if(s.fitted){p.pushPose();p.translate(0,.338,0);part(p,out,TOOL,s.lightCoords);p.popPose();}
        if(s.stock>0){
            p.pushPose();p.translate(0,.366+(s.fitted?.061:0),0);
            drawStock(p,out,s.stock,s.count,s.lightCoords,false);
            p.popPose();
        }
        if(s.showShoe){p.pushPose();p.translate(0,s.shoe,0);part(p,out,SHOE,s.lightCoords);p.popPose();}
        if(s.shaft!=null){
            p.pushPose();p.translate(.5+s.shaft.getStepX(),s.span+.5,.5+s.shaft.getStepZ());
            p.rotateDegrees(Axis.YP,180-s.shaft.toYRot());
            p.rotateDegrees(Axis.ZP,-s.crankAngle);
            p.translate(-.5,-.5,-.5);part(p,out,CRANK,s.lightCoords);p.popPose();
        }
        float toe=s.shoe+.19f;
        for(float y=toe;s.high>y;y++){
            p.pushPose();p.translate(0,y,0);p.scale(1,Math.min(1,s.high-y),1);part(p,out,ROD,s.lightCoords);p.popPose();
        }
    }
}
