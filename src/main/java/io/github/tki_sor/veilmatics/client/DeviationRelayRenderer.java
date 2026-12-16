package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.DeviationRelayBlock;
import io.github.tki_sor.veilmatics.server.DeviationRelayEntity;
import io.github.tki_sor.veilmatics.simulation.Deviation;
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

/// A taut brass hand follows the signed difference. At a distance the two
/// coarse contacts and the trip vanes remain baked into the block model.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class DeviationRelayRenderer implements BlockEntityRenderer<DeviationRelayEntity, DeviationRelayRenderer.State> {
    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.DEVIATION_COIL.getId(),
                () -> (BlockEntityRendererProvider<DeviationRelayEntity, State>) ignored -> new DeviationRelayRenderer());
    }

    public static final class State extends BlockEntityRenderState {
        boolean visible, close;
        float position;
        int flag;
        Direction front = Direction.NORTH;
        Deviation register = Deviation.DEFAULT;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(DeviationRelayEntity unit, State state, float partial, Vec3 eye,
                                             ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(unit, state, partial, eye, overlay);
        var pos = unit.getBlockPos();
        double distance = pos.distToCenterSqr(eye);
        var level = unit.getLevel();
        state.visible = level != null && pos.getY() <= WorkshopCutaway.ceiling() && distance <= 54 * 54;
        if (!state.visible) return;
        state.front = unit.getBlockState().getValue(DeviationRelayBlock.FACING);
        state.close = distance <= 20 * 20;
        state.position = unit.needle(level.getGameTime(), partial);
        state.register = unit.dial();
        state.flag = unit.getBlockState().getValue(DeviationRelayBlock.FLAG);
    }

    @Override public void submit(State state, PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
        if (!state.visible) return;
        poses.pushPose();
        poses.translate(.5f, 0, .5f);
        poses.rotateDegrees(Axis.YP, 180 - state.front.toYRot());
        poses.scale(1f / 16, 1f / 16, 1f / 16);
        poses.translate(-8, 0, -8);
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                (origin, out) -> {
                    var hand = origin.copy();
                    hand.translate(8F, 7.94F, 7.75F);
                    hand.rotateDegrees(Axis.YP, 58 * state.position / Deviation.STEPS);
                    int lamp = state.flag == 0 ? state.lightCoords : 0xf000f0;
                    int brush = state.flag == 2 ? 0xffff6c47 : 0xffffedbb;
                    LiquidMesh.volume(hand, out, lamp, -.18F,0,-4.47F,.18F,.17F,.5F,
                            brush,0xffbd6638,0xff693825);
                    if (state.close) {
                        LiquidMesh.volume(hand, out, state.lightCoords, -.52F,.01F,-.56F,.52F,.35F,.56F,
                                0xffffb45f,0xff9d522a,0xff5a352b);
                        LiquidMesh.cap(hand, out, lamp, -.21F,.36F,-.18F,.21F,.18F, 0xff425764);
                    }
                    var side = state.register.side();
                    if (side != Deviation.Side.COPPER)
                        LiquidMesh.cap(origin, out, 0xf000f0, 1.47F,7.34F,11.64F,2.77F,13.24F, 0xff6ce6f2);
                    if (side != Deviation.Side.CYAN)
                        LiquidMesh.cap(origin, out, 0xf000f0, 13.23F,7.34F,11.64F,14.53F,13.24F, 0xffffbc66);
                    if (state.close) {
                        for (int i = 0; i < 4; i++) {
                            boolean lit = i == state.register.page();
                            float x = 10.3F + i * .68F;
                            LiquidMesh.cap(origin, out, lit ? 0xf000f0 : state.lightCoords,
                                    x, 5.07F, 14.38F, x+.54F, 14.88F, lit ? 0xffffda8c : 0xff22333e);
                        }
                    }
                });
        if (state.close) collector.submitCustomGeometry(poses, RenderTypes.entitySolid(TallyRenderer.SPRITE),
                (origin, out) -> TallyRenderer.setting(origin, out, state.lightCoords, state.register.limit(),
                        8, 7.6F, 10.78F));
        poses.popPose();
    }
}
