package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.DoseMeter;
import io.github.tki_sor.veilmatics.server.DoseMeterBlock;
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

/// Read the needle through the glass, even with the HUD off. Only the pointer
/// and the range catch move; the entire fixed instrument is baked into the chunk.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class DoseDialRenderer implements BlockEntityRenderer<DoseMeter, DoseDialRenderer.State> {
    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.DOSE_REGISTER.getId(),
                () -> (BlockEntityRendererProvider<DoseMeter, State>) context -> new DoseDialRenderer());
    }

    public static final class State extends BlockEntityRenderState {
        boolean visible;
        boolean close;
        float turns;
        int range;
        int hub;
        Direction facing = Direction.NORTH;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(DoseMeter meter, State state, float partial, Vec3 eye,
                                             ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(meter, state, partial, eye, overlay);
        var pos = meter.getBlockPos();
        var face = meter.getBlockState().getValue(DoseMeterBlock.FACING);
        double distance = pos.distToCenterSqr(eye);
        state.visible = pos.getY() <= WorkshopCutaway.ceiling() && distance <= 30 * 30
                && face.getAxis().choose(eye.x - pos.getX() - .5, eye.y - pos.getY() - .5, eye.z - pos.getZ() - .5)
                    * face.getAxisDirection().getStep() < .15;
        if (!state.visible) return;
        state.facing = face;
        state.range = meter.scaleIndex();
        state.turns = meter.fraction(partial);
        state.hub = !meter.wet() ? 0xff889d9d : meter.hot() ? 0xffff9040 : 0xff73e7ee;
        state.close = distance < 16 * 16;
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
        poses.translate(-1.25f, 0, -1.68f);
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                (pose, sink) -> dial(pose, sink, state));
        poses.popPose();
    }

    private static void dial(PoseStack.Pose pose, VertexConsumer out, State state) {
        int light = state.lightCoords;
        float shift = -3.15f + state.range * 1.22f;
        if (state.close) {
            LiquidMesh.volume(pose, out, light, 4.76f, shift, -.49f, 6.22f, shift + .65f, .72f,
                    0xffffe2ac, 0xffefa34d, 0xffa55235);
        }
        var hand = pose.copy();
        hand.rotateDegrees(Axis.ZP, -360f * state.turns);
        LiquidMesh.volume(hand, out, light, -.23f, -.94f, .1f, .23f, 2.77f, .43f,
                0xfff3edd0, 0xffffbe57, 0xffac5935);
        if (!state.close) return;
        LiquidMesh.volume(hand, out, light, -.14f, 1.25f, .45f, .14f, 2.78f, .52f,
                0xfffff3db, 0xfffff3db, 0xffffe2ac);
        LiquidMesh.volume(hand, out, light, -.44f, -1.36f, .11f, .44f, -.78f, .55f,
                0xffef954c, 0xffbf673d, 0xff643229);
        LiquidMesh.volume(pose, out, light, -.57f, -.57f, .43f, .57f, .57f, .68f,
                0xffffe2ac, 0xffd6824c, 0xff71392c);
        LiquidMesh.volume(pose, out, light, -.31f, -.31f, .69f, .31f, .31f, .71f,
                state.hub, state.hub, 0xff293643);
    }
}
