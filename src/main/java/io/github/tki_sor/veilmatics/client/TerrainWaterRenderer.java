package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.tki_sor.veilmatics.bootstrap.*;
import io.github.tki_sor.veilmatics.server.*;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.*;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

/// Flat, lightly variegated runs clipped against the paid waterline. Natural
/// ledges and islands remain dry even when contained in the dam's overall AABB.
@EventBusSubscriber(modid=Veilmatics.MOD_ID,value=Dist.CLIENT)
public final class TerrainWaterRenderer implements BlockEntityRenderer<ReservoirEntity,TerrainWaterRenderer.State>{
    @SubscribeEvent public static void register(RegisterEvent e){e.register(ClientRegistries.BLOCK_ENTITY_RENDERER,ContentRegistry.RESERVOIR_BODY.getId(),()->(BlockEntityRendererProvider<ReservoirEntity,State>)c->new TerrainWaterRenderer());}
    public static final class State extends BlockEntityRenderState{int[] strips;float height;boolean display;}
    @Override public State createRenderState(){return new State();}
    @Override public AABB getRenderBoundingBox(ReservoirEntity e){return new AABB(e.getBlockPos()).inflate(33,24,33);}
    @Override public void extractRenderState(ReservoirEntity body,State state,float partial,Vec3 camera,ModelFeatureRenderer.@Nullable CrumblingOverlay overlay){
        BlockEntityRenderer.super.extractRenderState(body,state,partial,camera,overlay);int level=body.shownHeight();
        state.height=level/32f-32;state.strips=body.shownRows();state.display=level>=0&&state.strips.length>0&&body.getBlockPos().getY()+state.height<WorkshopCutaway.upperEdge();
    }
    @Override public void submit(State s,PoseStack pose,SubmitNodeCollector out,CameraRenderState c){
        if(!s.display)return;int[] runs=s.strips;float h=s.height-.006f;int light=s.lightCoords;
        out.submitCustomGeometry(pose,RenderTypes.entityTranslucentCull(LiquidMesh.SPRITE),(m,v)->{
            for(int packed:runs){int x=(packed>>>16)-64,z=((packed>>>8)&255)-64,z1=(packed&255)-63;
                int tint=(x&3)==1?0xae315b6b:0xae2e5767;LiquidMesh.cap(m,v,light,x,h,z,x+1,z1,tint);}
        });
    }
}
