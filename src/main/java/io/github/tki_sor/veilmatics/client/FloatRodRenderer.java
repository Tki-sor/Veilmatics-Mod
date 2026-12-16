package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.FloatSwitch;
import io.github.tki_sor.veilmatics.server.FloatSwitchBlock;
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

/// Only the two dogs, float and wet column move; the casing stays baked.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class FloatRodRenderer implements BlockEntityRenderer<FloatSwitch, FloatRodRenderer.State> {
    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.FLOAT_CONTACT.getId(),
                () -> (BlockEntityRendererProvider<FloatSwitch, State>) context -> new FloatRodRenderer());
    }

    public static final class State extends BlockEntityRenderState {
        boolean visible;
        boolean close;
        float wet;
        float low, high;
        boolean hot, read, powered, inverted;
        Direction facing = Direction.NORTH;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(FloatSwitch meter, State state, float partial, Vec3 eye,
                                             ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(meter, state, partial, eye, overlay);
        var pos = meter.getBlockPos();
        var face = meter.getBlockState().getValue(FloatSwitchBlock.FACING);
        double distance = pos.distToCenterSqr(eye);
        state.visible = pos.getY() <= WorkshopCutaway.ceiling() && distance <= 30 * 30
                && face.getAxis().choose(eye.x - pos.getX() - .5, eye.y - pos.getY() - .5, eye.z - pos.getZ() - .5)
                    * face.getAxisDirection().getStep() < .15;
        if (!state.visible) return;
        state.facing = face;
        var setting = meter.setting();
        state.read = meter.visible();
        state.wet = meter.fraction(partial);
        state.hot = setting.hot();
        state.inverted = setting.inverted();
        state.low = setting.low() * .6f + 3.2f;
        state.high = setting.high() * .6f + 3.2f;
        state.powered = meter.getBlockState().getValue(FloatSwitchBlock.POWERED);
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
        poses.translate(-8, -8, -8);
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                (pose, sink) -> dial(pose, sink, state));
        poses.popPose();
    }

    private static void dial(PoseStack.Pose pose, VertexConsumer out, State state) {
        int light = state.lightCoords;
        float y = 3.2f + state.wet * 9.6f;
        if (state.read) {
            if (state.wet > 0) {
                LiquidMesh.volume(pose, out, light, 6.39f, 3, 3.88f, 9.61f, y, 6.17f,
                        state.hot ? 0xffffda71 : 0xff7cebec, state.hot ? 0xffeb7829 : 0xff289ec0,
                        state.hot ? 0xffad3730 : 0xff27667b);
            }
            LiquidMesh.volume(pose, out, light, 6, y - .37f, 3.78f, 10, y + .37f, 6.38f,
                    0xfffff7d9, 0xffffdc80, 0xffb86137);
            if (state.close) {
                LiquidMesh.volume(pose, out, light, 7.44f, y - .3f, 6.37f, 8.56f, y + .3f, 6.5f,
                        0xfff4ffff, 0xfff4ffff, 0xffb99358);
            }
        }
        // Short projecting fingers read from directly above as well as from the aisle.
        for (int side = 0; side < 2; side++) {
            boolean high = side == 1;
            float h = high ? state.high : state.low;
            boolean live = state.powered && high != state.inverted;
            int tint = high ? 0xffe28840 : 0xff49b8c4;
            LiquidMesh.volume(pose, out, light, high ? 9.99f : 2.81f, h - .47f, 4.25f,
                    high ? 13.19f : 6.01f, h + .47f, 6.26f,
                    high ? 0xffffd783 : 0xff8ae9da, tint, high ? 0xff863f32 : 0xff28505d);
            if (!state.close && !live) continue;
            float x = high ? 11.05f : 3.45f;
            int steel = live ? 0xffff6852 : 0xff374d55;
            LiquidMesh.volume(pose, out, light, x, h - .43f, 6.23f, x + 1.5f, h + .43f, live ? 7.85f : 6.82f,
                    live ? 0xffffd094 : 0xffadbdb7, steel, 0xff452d2e);
        }
    }
}
