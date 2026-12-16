package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.RatioBalanceBlock;
import io.github.tki_sor.veilmatics.server.RatioBalanceEntity;
import io.github.tki_sor.veilmatics.simulation.PairLedger;
import net.minecraft.core.Direction;
import com.mojang.math.Axis;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/// The crossbeam tips with fractional delivery; the slings pivot freely,
/// so the two pans always stay level. The two number wheels show the set
/// points, not an estimate of the original units represented by each edge.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class RatioBalanceRenderer implements BlockEntityRenderer<RatioBalanceEntity, RatioBalanceRenderer.State> {
    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.WEIGHBEAM.getId(),
                () -> (BlockEntityRendererProvider<RatioBalanceEntity, State>) ignored -> new RatioBalanceRenderer());
    }

    public static final class State extends BlockEntityRenderState {
        boolean visible, close;
        float angle;
        Direction front = Direction.NORTH;
        PairLedger ledger = PairLedger.EMPTY;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(RatioBalanceEntity unit, State state, float partial, Vec3 eye,
                                             ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(unit, state, partial, eye, overlay);
        var pos = unit.getBlockPos();
        double distance = pos.distToCenterSqr(eye);
        var level = unit.getLevel();
        state.visible = level != null && pos.getY() <= WorkshopCutaway.ceiling() && distance <= 54 * 54;
        if (!state.visible) return;
        state.front = unit.getBlockState().getValue(RatioBalanceBlock.FACING);
        state.close = distance <= 20 * 20;
        state.angle = 20 * unit.beam(level.getGameTime(), partial);
        state.ledger = unit.ledger();
    }

    @Override public void submit(State state, PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
        if (!state.visible) return;
        poses.pushPose();
        poses.translate(.5f, 0, .5f);
        poses.rotateDegrees(Axis.YP, 180 - state.front.toYRot());
        poses.scale(1f / 16, 1f / 16, 1f / 16);
        poses.translate(-8, 0, -8);
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                (origin, out) -> balance(origin, out, state));
        if (state.close) collector.submitCustomGeometry(poses, RenderTypes.entitySolid(TallyRenderer.SPRITE),
                (origin, out) -> {
                    TallyRenderer.pair(origin, out, state.lightCoords, state.ledger.quotaA(), 3.52f, 4.43f, 11.48f);
                    TallyRenderer.pair(origin, out, state.lightCoords, state.ledger.quotaB(), 12.48f, 4.43f, 11.48f);
                });
        poses.popPose();
    }

    private static void balance(PoseStack.Pose origin, VertexConsumer out, State s) {
        int light = s.lightCoords;
        var beam = origin.copy();
        beam.translate(8, 11.65f, 8);
        beam.rotateDegrees(Axis.ZP, s.angle);
        LiquidMesh.volume(beam, out, light, -5.64f,-.53f,-.78f,5.64f,.53f,.78f,
                0xfff6c47b,0xffb66737,0xff5d3025);
        if (s.close) LiquidMesh.volume(beam, out, light, -4.56f,-.16f,-.81f,4.56f,.19f,.81f,
                0xfffeda92,0xff78432e,0xff622827);
        for (int i = 0; i < 2; i++) {
            boolean cyan = i == 0;
            float span = cyan ? -5.05f : 5.05f;
            var sling = beam.copy();
            sling.translate(span, 0, 0);
            sling.rotateDegrees(Axis.ZP, -s.angle);
            int edge = cyan ? 0xff9befdc : 0xffffcf76;
            int paint = cyan ? 0xff29887f : 0xffc6632f;
            LiquidMesh.volume(sling, out, light, -.41f,-.42f,-1.88f,.41f,.43f,1.88f,
                    edge,paint,0xff29212a);
            for (int pole = -1; pole <= 1; pole += 2) {
                float z = pole * 1.67f;
                LiquidMesh.volume(sling, out, light, -.18f,-3.26f,z-.16f,.18f,.07f,z+.16f,
                        0xffc4c9bb,0xff8a9c9a,0xff41505d);
            }
            LiquidMesh.volume(sling, out, light, -1.83f,-4.32f,-1.64f,1.83f,-3.61f,1.64f,
                    0xff677f81,0xff344553,0xff1b2733);
            LiquidMesh.volume(sling, out, light, -2.19f,-3.72f,-1.99f,2.19f,-3.15f,1.99f,
                    edge,paint,0xff2c3639);
            LiquidMesh.cap(sling, out, light,-1.73f,-3.13f,-1.45f,1.73f,1.45f,0xff14232b);
            float fill = cyan ? (float) s.ledger.creditA() / s.ledger.quotaA()
                    : (float) s.ledger.creditB() / s.ledger.quotaB();
            if (fill <= 0) continue;
            float height = -3.09f + fill * 1.83f;
            LiquidMesh.volume(sling, out, light, -1.42f,-3.15f,-1.18f,1.42f,height,1.18f,
                    edge,paint,0xff1d3440);
            if (s.close) LiquidMesh.cap(sling, out, light, -.26f,height+.01f,-1.18f,.26f,1.18f,0xff744a2f);
        }
    }
}
