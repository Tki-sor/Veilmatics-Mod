package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.WitnessRelayBlock;
import io.github.tki_sor.veilmatics.server.WitnessRelayEntity;
import io.github.tki_sor.veilmatics.simulation.Witness;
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

/// Side contactors fall onto their stationary pads; the first proof remains
/// seated while waiting for its mate. A spring hand returns towards zero.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class WitnessRelayRenderer implements BlockEntityRenderer<WitnessRelayEntity, WitnessRelayRenderer.State> {
    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.WITNESS_COIL.getId(),
                () -> (BlockEntityRendererProvider<WitnessRelayEntity, State>) ignored -> new WitnessRelayRenderer());
    }

    public static final class State extends BlockEntityRenderState {
        boolean visible, close;
        float cyan, brass, fraction;
        Direction front = Direction.NORTH;
        Witness register = Witness.DEFAULT;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(WitnessRelayEntity unit, State state, float partial, Vec3 eye,
                                             ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(unit, state, partial, eye, overlay);
        var pos = unit.getBlockPos();
        double distance = pos.distToCenterSqr(eye);
        var level = unit.getLevel();
        state.visible = level != null && pos.getY() <= WorkshopCutaway.ceiling() && distance <= 54 * 54;
        if (!state.visible) return;
        state.front = unit.getBlockState().getValue(WitnessRelayBlock.FACING);
        state.close = distance <= 20 * 20;
        state.cyan = unit.arm(Witness.A, level.getGameTime(), partial);
        state.brass = unit.arm(Witness.B, level.getGameTime(), partial);
        state.fraction = unit.remaining(level.getGameTime(), partial);
        state.register = unit.cycle();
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
                    rocker(origin, out, state.lightCoords, true, state.cyan);
                    rocker(origin, out, state.lightCoords, false, state.brass);
                    if (state.close) spring(origin, out, state);
                });
        if (state.close) collector.submitCustomGeometry(poses, RenderTypes.entitySolid(TallyRenderer.SPRITE),
                (origin, out) -> {
                    TallyRenderer.pair(origin, out, state.lightCoords, state.register.mode().ordinal() + 1,
                            3F, 6.49F, 11.37F);
                    if (state.register.mode().timed()) TallyRenderer.pair(origin, out, state.lightCoords,
                            state.register.beats(), 13F, 6.49F, 11.37F);
                });
        poses.popPose();
    }

    private static void rocker(PoseStack.Pose root, VertexConsumer out, int light, boolean aqua, float held) {
        int top = aqua ? 0xff7eefc7 : 0xffffc368, front = aqua ? 0xff43af97 : 0xffca7136;
        var lever = root.copy();
        lever.translate(aqua ? 1.27F : 14.73F, 7.83F, 6.45F);
        if (!aqua) lever.rotateDegrees(Axis.YP, 180);
        lever.rotateDegrees(Axis.ZP, 29F * (1 - held) - 12F * held);
        LiquidMesh.volume(lever, out, light, -.38F,-.32F,-.72F,3.92F,.32F,.72F,
                0xff94a4a2,0xff475763,0xff223744);
        LiquidMesh.volume(lever, out, light, .25F,.32F,-.29F,2.86F,.6F,.29F,
                top, front, 0xff44362c);
        LiquidMesh.volume(lever, out, light, 3.06F,-.77F,-.95F,3.86F,.79F,.95F,
                top, front, 0xff71361e);
    }

    private static void spring(PoseStack.Pose root, VertexConsumer out, State state) {
        int light = state.lightCoords;
        var needle = root.copy();
        needle.translate(8F, 9.08F, 7.18F);
        needle.rotateDegrees(Axis.YP, 128 - state.fraction * 256);
        int ink = state.register.tripped() ? 0xffff5939 : state.register.passing() ? 0xff1d866d : 0xff884522;
        LiquidMesh.volume(needle, out, light, -.19F,0,-2.29F,.19F,.18F,.42F,ink,ink,ink);
        LiquidMesh.volume(root, out, light, 7.65F,9.23F,6.83F,8.35F,9.64F,7.53F,
                0xff78442d, 0xff3f2e26, 0xff322522);
        int contact = state.register.first();
        if (contact != 0) {
            float x = contact == Witness.A ? 2F : 12.15F;
            LiquidMesh.cap(root, out, 0xf000f0, x, 6.58F, 10.58F, x + 1.85F, 11.01F,
                    contact == Witness.A ? 0xff7bf2d7 : 0xffffc36f);
        }
    }
}
