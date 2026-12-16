package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.SplitYoke;
import io.github.tki_sor.veilmatics.server.SplitYokeBlock;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/// Pistons ride a pivoted brass beam. One dial code is enough to draw
/// both pans and ease the joint locally; no per-frame packets.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class SplitYokeRenderer implements BlockEntityRenderer<SplitYoke, SplitYokeRenderer.State> {
    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.YOKE_PIVOT.getId(),
                () -> (BlockEntityRendererProvider<SplitYoke, State>) context -> new SplitYokeRenderer());
    }

    public static final class State extends BlockEntityRenderState {
        boolean visible, close;
        float tilt;

        int view;
        Direction facing = Direction.NORTH;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(SplitYoke meter, State state, float partial, Vec3 eye,
                                             ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(meter, state, partial, eye, overlay);
        var pos = meter.getBlockPos();
        var face = meter.getBlockState().getValue(SplitYokeBlock.FACING);
        double distance = pos.distToCenterSqr(eye);
        state.visible = pos.getY() <= WorkshopCutaway.ceiling() && distance <= 30 * 30
                && face.getAxis().choose(eye.x - pos.getX() - .5, eye.y - pos.getY() - .5, eye.z - pos.getZ() - .5)
                    * face.getAxisDirection().getStep() < .15;
        if (!state.visible) return;
        state.facing = face;
        state.tilt = meter.getLevel() == null ? 0 : meter.needle(meter.getLevel().getGameTime(),partial);
        state.view = meter.visual();
        state.close = distance <= 19 * 19;
    }

    @Override public void submit(State state, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        if (!state.visible) return;
        poses.pushPose();
        poses.translate(.5f, .5f, .5f);
        switch (state.facing) {
            case UP -> poses.last().rotateDegrees(Axis.XP, 90);
            case DOWN -> poses.last().rotateDegrees(Axis.XP, -90);
            case EAST -> poses.last().rotateDegrees(Axis.YP, -90);
            case WEST -> poses.last().rotateDegrees(Axis.YP, 90);
            case SOUTH -> poses.last().rotateDegrees(Axis.YP, 180);
            default -> {}
        }
        poses.scale(1f / 16, 1f / 16, 1f / 16);
        poses.translate(-8F, -8F, -8F);
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                (pose, sink) -> pans(pose, sink, state));
        poses.translate(8F,8F,0);
        poses.last().rotateDegrees(Axis.ZP, state.tilt * 20F);
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                (pose, sink) -> {
                    int light = state.lightCoords;
                    LiquidMesh.volume(pose,sink,light,-5.38F,-.34F,7.83F,5.38F,.34F,8.34F,
                            0xffd47739,0xffffdf92,0xff753a2c);
                    if (state.close) LiquidMesh.volume(pose,sink,light,-4.77F,.14F,8.34F,4.77F,.27F,8.39F,
                            0xfff4b465,0xffffeab1,0xffad5229);
                });
        poses.popPose();
    }

    private static void pans(PoseStack.Pose pose, VertexConsumer out, State state) {
        var gear = io.github.tki_sor.veilmatics.simulation.BranchBeam.Ratio.read(state.view >>> 4 & 7);
        int steel = 0xff354957, black = 0xff1b2932, edge = 0xffa1b8b5;
        int brass = 0xffbe6333, gold = 0xfffcb864, shade = 0xff753c29;
        int light = state.lightCoords;
        boolean coupled = (state.view & 128) != 0;
        for (int side = 0; side < 2; ++side) {
            boolean b = side == 1;
            float x = b ? 12.96F : 3F, h = 8 + state.tilt * (b ? 1.82F : -1.82F);
            int ink = coupled ? b ? 0xffffa54c : 0xff43c5e2 : steel;
            int cap = b ? 0xffffe8a3 : 0xffb4f6ec;
            LiquidMesh.volume(pose,out,light,x-.96F,h-1.45F,6.78F,x+.96F,h+1.45F,7.64F,ink,cap,black);
            LiquidMesh.volume(pose,out,light,x-1.29F,h-1.22F,7.64F,x+1.29F,h+1.18F,8F,brass,gold,shade);
            LiquidMesh.volume(pose,out,light,x-.95F,h-.87F,8F,x+.95F,h+.89F,8.21F,ink,cap,black);
            if (!state.close) continue;
            LiquidMesh.volume(pose,out,light,x-.22F,h-.18F,8.41F,x+.22F,h+.16F,8.59F,steel,edge,black);
            for (int j=0; j<(b?gear.b:gear.a); j++) {
                float p = b ? 8.82F+j*.8F : 6.62F-j*.8F;
                LiquidMesh.volume(pose,out,light,p,2.97F,7.1F,p+.56F,3.9F,7.33F,b?gold:0xff4ec1dc,cap,shade);
            }
        }
        LiquidMesh.volume(pose,out,light,7.11F,7.08F,8.4F,8.89F,8.92F,8.54F,brass,gold,shade);
        if (state.close) {
            LiquidMesh.volume(pose,out,light,7.51F,7.49F,8.54F,8.49F,8.51F,8.74F,black,steel,black);
            int gem = !coupled ? steel : (state.view&512)!=0 ? 0xfff0b25f : (state.view&256)!=0 ? 0xffef5126 : 0xff8ee7d4;
            LiquidMesh.volume(pose,out,light,7.72F,7.78F,8.74F,8.28F,8.22F,8.97F,gem,gold,shade);
        }
    }
}
