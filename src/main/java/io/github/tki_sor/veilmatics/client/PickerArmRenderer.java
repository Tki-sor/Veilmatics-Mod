package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.PickerArmBlock;
import io.github.tki_sor.veilmatics.server.PickerArmEntity;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/// A short rotary shoulder and two steel links. The tip points are the actual pocket coordinates.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class PickerArmRenderer implements BlockEntityRenderer<PickerArmEntity, PickerArmRenderer.State> {
    private final ItemModelResolver models;

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.PICKER_SERVO.getId(),
                () -> (BlockEntityRendererProvider<PickerArmEntity, State>) PickerArmRenderer::new);
    }

    private PickerArmRenderer(BlockEntityRendererProvider.Context context) { models = context.itemModelResolver(); }

    public static final class State extends BlockEntityRenderState {
        final ItemStackRenderState cargo = new ItemStackRenderState(), sample = new ItemStackRenderState();
        float yaw, front, radius, y;
        int lamp;
        boolean draw, closed, near;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public AABB getRenderBoundingBox(PickerArmEntity arm) {
        var p = arm.getBlockPos();
        return new AABB(p.getX() - 1, p.getY() - .16, p.getZ() - 1, p.getX() + 2, p.getY() + 1.7, p.getZ() + 2);
    }

    @Override public void extractRenderState(PickerArmEntity arm, State state, float partial,
                                             Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(arm, state, partial, camera, overlay);
        var level = arm.getLevel();
        var pos = arm.getBlockPos();
        state.draw = level != null && pos.getY() <= WorkshopCutaway.ceiling();
        if (!state.draw) return;
        state.front = 180 - arm.getBlockState().getValue(PickerArmBlock.FACING).toYRot();
        state.near = camera.distanceToSqr(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5) < 26 * 26;
        var a = arm.from();
        var b = arm.to();
        float time = Math.clamp((level.getGameTime() - arm.movedAt() + partial) / PickerArmEntity.HALF, 0F, 1F);
        float t = time * time * (3F - 2F * time);
        float bow = 4 * t * (1 - t);
        float x = a.x() + t * (b.x() - a.x());
        float z = a.z() + t * (b.z() - a.z());
        float y = a.y() + t * (b.y() - a.y());
        // Sweep past the shoulder on straight transfers. The empty jaw
        // takes the same path back rather than orbiting through its pedestal.
        if (a.x() * b.x() + a.z() * b.z() < 0) {
            if (Math.abs(a.x() - b.x()) > Math.abs(a.z() - b.z())) z += 6F * bow;
            else x += 6F * bow;
        }
        state.radius = (float) Math.hypot(x, z);
        state.yaw = state.radius < .04F ? state.front : (float) Math.toDegrees(Math.atan2(x, z));
        state.y = y + 5.4F * bow;
        state.lamp = switch (arm.phase()) {
            case TAKEN, SENT -> 0xFF7CE9C7;
            case BLOCKED, NO_TRAY, CONFLICT -> 0xFFF2754F;
            case POWER, STOP -> 0xFFE4A350;
            default -> 0xFF476374;
        };
        state.closed = arm.carrying() != Items.AIR;
        state.cargo.clear();
        state.sample.clear();
        if (state.near && state.closed) models.updateForTopItem(state.cargo, new ItemStack(arm.carrying()),
                ItemDisplayContext.FIXED, level, null, 0);
        if (state.near && arm.pattern() != Items.AIR) models.updateForTopItem(state.sample, new ItemStack(arm.pattern()),
                ItemDisplayContext.FIXED, level, null, 0);
    }

    @Override public void submit(State state, PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
        if (!state.draw) return;
        int light = state.lightCoords;
        float r = state.radius, y = state.y, wrist = y + 3.1F;
        // Inverse kinematics in the vertical plane of the rotary table.
        // Each link has a short telescoping end so an outer corner is in reach.
        float dy = wrist - 8.5F;
        float d = Math.max(.01F, (float) Math.hypot(r, dy));
        float bend = (float) Math.sqrt(Math.max(0, 10.75F * 10.75F - d * d / 4));
        float elbowR = r / 2 - dy * bend / d;
        float elbowY = 8.5F + dy / 2 + r * bend / d;
        int lamp = state.lamp;
        boolean near = state.near;
        poses.pushPose();
        poses.translate(.5F, 0, .5F);
        poses.scale(.0625F, .0625F, .0625F);
        poses.pushPose();
        poses.rotateDegrees(Axis.YP, state.front);
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (m, out) -> {
            LiquidMesh.volume(m, out, light, -2, 3.1F, -8.08F, 2, 4.18F, -6.4F, lamp, lamp, 0xFF2A262C);
        });
        if (!state.sample.isEmpty()) {
            poses.translate(0, 5.36F, 4.7F);
            poses.rotateDegrees(Axis.XP, -90);
            poses.scale(3.6F, 3.6F, 1.2F);
            state.sample.submit(poses, collector, light, OverlayTexture.NO_OVERLAY, 0);
        }
        poses.popPose();

        poses.rotateDegrees(Axis.YP, state.yaw);
        beam(poses, collector, light, 0, 8.5F, elbowR, elbowY, true, near);
        beam(poses, collector, light, elbowR, elbowY, r, wrist, false, near);
        poses.translate(0, y, r);
        float gap = state.closed ? 1.43F : 2.12F;
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (m, out) -> {
            LiquidMesh.volume(m, out, light, -2.41F, 2, -1.28F, 2.41F, 3.89F, 1.28F,
                    0xFFE2AE76, 0xFFAA6041, 0xFF713C31);
            for (int side = -1; side <= 1; side += 2) {
                float x = side * gap;
                LiquidMesh.volume(m, out, light, x - .39F, -.8F, -.7F, x + .39F, 2.34F, .7F,
                        0xFFABBDC4, 0xFF63798A, 0xFF3B4B5B);
                if (near) LiquidMesh.volume(m, out, light, x - .6F, -.9F, -.85F, x + .6F, .02F, .85F,
                        0xFF43515C, 0xFF213849, 0xFF121F2D);
            }
        });
        if (!state.cargo.isEmpty()) {
            poses.rotateDegrees(Axis.XP, -68);
            poses.scale(4F, 4F, 2.3F);
            state.cargo.submit(poses, collector, light, OverlayTexture.NO_OVERLAY, 0);
        }
        poses.popPose();
    }

    private static void beam(PoseStack poses, SubmitNodeCollector collector, int light, float startR, float startY,
                             float endR, float endY, boolean base, boolean near) {
        float length = Math.max(.2F, (float) Math.hypot(endR - startR, endY - startY));
        float width = base ? 1.66F : 1.13F;
        poses.pushPose();
        poses.translate(0, startY, startR);
        poses.rotateDegrees(Axis.XP, (float) Math.toDegrees(Math.atan2(startY - endY, endR - startR)));
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (m, out) -> {
            LiquidMesh.volume(m, out, light, -width, -.91F, 0, width, .91F, length,
                    base ? 0xFF607B90 : 0xFFB3BDC0, base ? 0xFF304658 : 0xFF637D8F, 0xFF172737);
            LiquidMesh.volume(m, out, light, -width - .76F, -1.4F, -1.4F, width + .76F, 1.4F, 1.4F,
                    0xFFEFA96E, 0xFFB56A40, 0xFF744130);
            if (!near) return;
            LiquidMesh.volume(m, out, light, -width - .96F, -.66F, -.66F, width + .96F, .66F, .66F,
                    0xFF91A6AB, 0xFF5A7180, 0xFF334358);
            if (length > 4) {
                LiquidMesh.volume(m, out, light, -.48F, .91F, 1.54F, .48F, 1.17F, length - 1.15F,
                        0xFF27394C, 0xFF152C3A, 0xFF15212B);
                LiquidMesh.volume(m, out, light, -width - .12F, -.98F, length * .52F,
                        width + .12F, 1.27F, length * .72F, 0xFFD9985B, 0xFF9E5B39, 0xFF5B3532);
            }
        });
        poses.popPose();
    }
}
