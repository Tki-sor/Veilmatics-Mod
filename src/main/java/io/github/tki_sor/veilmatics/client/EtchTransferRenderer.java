package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.EtchLinkBlock;
import io.github.tki_sor.veilmatics.server.EtchGantryClearance;
import net.minecraft.core.BlockPos;
import io.github.tki_sor.veilmatics.server.EtchLinkStore;
import io.github.tki_sor.veilmatics.server.VoxelPlantBlock;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/// The receiving chute draws the one real wafer, even while it is crossing
/// a cell boundary. The previous chute has already relinquished ownership.
@EventBusSubscriber(modid=Veilmatics.MOD_ID,value=Dist.CLIENT)
public final class EtchTransferRenderer implements BlockEntityRenderer<EtchLinkStore,EtchTransferRenderer.State> {
    private final DeckIcons icons;
    private EtchTransferRenderer(BlockEntityRendererProvider.Context context){icons=new DeckIcons(context.itemModelResolver());}
    public static final class State extends BlockEntityRenderState{ItemStackRenderState wafer;float x,y,z,tilt,span;}
    @SubscribeEvent public static void register(RegisterEvent event){
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER,ContentRegistry.ETCHING_TRANSFER_STOCK.getId(),
                ()->(BlockEntityRendererProvider<EtchLinkStore,State>)EtchTransferRenderer::new);
    }
    @Override public State createRenderState(){return new State();}
    @Override public AABB getRenderBoundingBox(EtchLinkStore e){return BlockEntityRenderer.super.getRenderBoundingBox(e).inflate(1);}
    @Override public boolean shouldRender(EtchLinkStore e,Vec3 camera){
        return e.getBlockPos().getY()<=WorkshopCutaway.ceiling()&&BlockEntityRenderer.super.shouldRender(e,camera);
    }
    @Override public void extractRenderState(EtchLinkStore e,State s,float partial,Vec3 camera,ModelFeatureRenderer.CrumblingOverlay overlay){
        BlockEntityRenderer.super.extractRenderState(e,s,partial,camera,overlay);
        s.wafer=null;
        var state=e.getBlockState();var level=e.getLevel();
        if(level==null||!state.getValue(VoxelPlantBlock.FORMED)||!state.getValue(EtchLinkBlock.LOADED))return;
        s.wafer=icons.icon(ContentRegistry.ETCHED_CRYSTAL.get(),level);
        float age=e.receivedAt()<0?PowerWindow.TICKS:level.getGameTime()-e.receivedAt()+partial;
        float t=Math.clamp(age/PowerWindow.TICKS,0,1);
        float left=1-t*t*(3-2*t);
        s.tilt=0;s.span=4.6f;
        // The clamp releases directly above this very seat, not over the
        // neighbor's input mouth. Only horizontal deliveries enter from a face.
        if(e.hoistDrop()){
            s.x=s.z=8;
            s.y=6.56f+((float)EtchGantryClearance.release(BlockPos.ZERO).y*16f-1.17f-6.56f)*left;
            s.tilt=17f*left;s.span=4.6f-(4.6f-EtchingAssemblyRenderer.WAFER_SPAN*16f)*left;
            return;
        }
        float remaining=left*(e.fromCenter()?16:8);
        var from=e.enteredFrom();
        s.x=8+from.getStepX()*remaining;
        s.y=6.56f+from.getStepY()*remaining;
        s.z=8+from.getStepZ()*remaining;
    }
    @Override public void submit(State s,PoseStack poses,SubmitNodeCollector out,CameraRenderState camera){
        if(s.wafer==null)return;
        poses.pushPose();poses.scale(.0625f,.0625f,.0625f);poses.translate(s.x,s.y,s.z);
        if(s.tilt!=0)poses.rotateDegrees(com.mojang.math.Axis.XP,s.tilt);
        CarriedPart.rest(s.wafer,poses,out,s.lightCoords,s.span,.76f);poses.popPose();
    }
}
