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
        SolidView rotary = SolidView.RELATIVE;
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
        // A newly placed arm is folded on its own plinth, not aligned
        // with world north. Once commissioned, retain the taught endpoints.
        if (arm.movedAt() < 0) state.yaw = state.front;
        state.y = y + 5.4F * bow;
        double theta = Math.toRadians(state.yaw);
        double dx = 16 * (camera.x() - pos.getX() - .5);
        double dz = 16 * (camera.z() - pos.getZ() - .5);
        double sin = Math.sin(theta), cos = Math.cos(theta);
        state.rotary = new SolidView(dx * cos - dz * sin, 16 * (camera.y() - pos.getY()), dz * cos + dx * sin);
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
        beam(poses, collector, light, state.rotary, 0, 8.5F, elbowR, elbowY, true, near);
        beam(poses, collector, light, state.rotary, elbowR, elbowY, r, wrist, false, near);
        poses.translate(0, y, r);
        float gap = state.closed ? 1.43F : 2.12F;
        SolidView eye = new SolidView(state.rotary.x(), state.rotary.y() - y, state.rotary.z() - r);
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (m, out) -> {
            LiquidMesh.solid(eye, m, out, light, -2.41F, 2, -1.28F, 2.41F, 3.89F, 1.28F,
                    0xFF486375, 0xFF324656, 0xFF192E3A);
            if (near) {
                LiquidMesh.solid(eye, m, out, light, -1.63F, 2.15F, 1.2F, 1.63F, 3.64F, 1.58F,
                        0xFFDA9858, 0xFF995538, 0xFF693E31);
                if (eye.y() > 3.9) {
                    LiquidMesh.cap(m, out, light, -1.94F, 3.91F, -.55F, 1.94F, .63F, 0xFF13242E);
                    LiquidMesh.cap(m, out, light, -1.12F, 3.93F, -.34F, 1.12F, .37F, lamp);
                }
            }
            for (int side = -1; side <= 1; side += 2) {
                float x = side * gap;
                LiquidMesh.solid(eye, m, out, light, x - .39F, -.8F, -.7F, x + .39F, 2.34F, .7F,
                        0xFFABBDC4, 0xFF63798A, 0xFF3B4B5B);
                if (!near) continue;
                LiquidMesh.solid(eye, m, out, light, x - .60F, -.9F, -.85F, x + .60F, .02F, .85F,
                        0xFF43515C, 0xFF213849, 0xFF121F2D);
                LiquidMesh.solid(eye, m, out, light, x - .57F, 1.57F, -1.05F, x + .57F, 2.25F, 1.05F,
                        0xFFE7AF6B, 0xFFB06943, 0xFF6E3D2D);
            }
        });
        if (!state.cargo.isEmpty()) {
            poses.rotateDegrees(Axis.XP, -68);
            poses.scale(4F, 4F, 2.3F);
            state.cargo.submit(poses, collector, light, OverlayTexture.NO_OVERLAY, 0);
        }
        poses.popPose();
    }

    /// The links share a true axle; forearm rails ride inside the two cheeks.
    /// Compute the eye once per rigid section, not once per moving face.
    private static void beam(PoseStack poses, SubmitNodeCollector collector, int light, SolidView rotary,
                             float startR, float startY, float endR, float endY, boolean base, boolean near) {
        float length = Math.max(.2F, (float) Math.hypot(endR - startR, endY - startY));
        float width = base ? 1.63F : 1.22F;
        float sin = (startY - endY) / length, cos = (endR - startR) / length;
        double dy = rotary.y() - startY, dr = rotary.z() - startR;
        SolidView eye = new SolidView(rotary.x(), dy * cos + dr * sin, dr * cos - dy * sin);
        poses.pushPose();
        poses.translate(0, startY, startR);
        poses.rotateDegrees(Axis.XP, (float) Math.toDegrees(Math.atan2(sin, cos)));
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (m, out) -> {
            float pin = base ? 2.27F : 2.05F;
            LiquidMesh.solid(eye, m, out, light, -pin, -1.36F, -1.34F, pin, 1.36F, 1.34F,
                    0xFF526C7F, 0xFF304353, 0xFF1E2A37);
            if (!near || length < 4.8F) {
                LiquidMesh.solid(eye, m, out, light, -width, -.85F, .8F, width, .85F, length,
                        base ? 0xFF607B90 : 0xFFADBABC, base ? 0xFF304658 : 0xFF637D8F, 0xFF172737);
                return;
            }
            // Twin brass thrust washers and the exposed core of the bearing.
            for (int side = -1; side <= 1; side += 2) {
                float x = side * (pin - .19F);
                LiquidMesh.solid(eye, m, out, light, x - .29F, -1.54F, -1.53F, x + .29F, 1.54F, 1.53F,
                        0xFFE9AD69, 0xFFB56A40, 0xFF703E2F);
            }
            LiquidMesh.solid(eye, m, out, light, -pin - .32F, -.77F, -.77F, pin + .32F, .77F, .77F,
                    0xFFB1C8CD, 0xFF637E90, 0xFF293E53);
            LiquidMesh.solid(eye, m, out, light, -.65F, -.64F, -1.66F, .65F, .64F, -1.25F,
                    0xFF273C4D, 0xFF192C3A, 0xFF0E1823);
            if (eye.y() > 1.4) {
                LiquidMesh.cap(m, out, light, -1.15F, 1.38F, -.59F, 1.15F, .59F, 0xFF263E4A);
                LiquidMesh.cap(m, out, light, -.73F, 1.4F, -.27F, .73F, .27F, 0xFF9AC1C2);
            }
            if (base) {
                float collar = Math.min(6.67F, .63F * length);
                LiquidMesh.solid(eye, m, out, light, -1.45F, -.97F, 1.17F, 1.45F, 1.02F, collar,
                        0xFF63869A, 0xFF354D61, 0xFF1A293A);
                LiquidMesh.solid(eye, m, out, light, -1.57F, -1.11F, collar - .74F, 1.57F, 1.18F, collar + .32F,
                        0xFFD79759, 0xFF8B5137, 0xFF4D3028);
                LiquidMesh.solid(eye, m, out, light, -.86F, -.63F, collar, .86F, .72F, length,
                        0xFFA9C1CC, 0xFF65808A, 0xFF365367);
                LiquidMesh.solid(eye, m, out, light, -.61F, -1.76F, .31F, .61F, -.94F, collar + .68F,
                        0xFF425663, 0xFF253743, 0xFF182331);
                LiquidMesh.solid(eye, m, out, light, -.34F, -1.55F, collar, .34F, -1.07F, length,
                        0xFF8CA8AE, 0xFF648A95, 0xFF253F53);
                if (eye.y() > 1.03) LiquidMesh.cap(m, out, light, -.61F, 1.04F, 1.34F, .61F,
                        collar - .74F, 0xFF1D3544);
            } else {
                // Leave the centre open. The dark drive rod is visible below the runners.
                for (int side = -1; side <= 1; side += 2) {
                    float x = side * .94F;
                    LiquidMesh.solid(eye, m, out, light, x - .38F, -.63F, 1.17F, x + .38F, .62F, length,
                            0xFFC0CBCC, 0xFF718C98, 0xFF3E5363);
                }
                LiquidMesh.solid(eye, m, out, light, -.33F, -.82F, 1.23F, .33F, -.09F, length,
                        0xFF375669, 0xFF223948, 0xFF122432);
                float band = Math.min(6.1F, length * .59F);
                LiquidMesh.solid(eye, m, out, light, -1.52F, -.91F, band - .77F, 1.52F, .92F, band + .76F,
                        0xFF587488, 0xFF2C4453, 0xFF15283B);
                if (eye.y() > .93) LiquidMesh.cap(m, out, light, -1.52F, .94F, band - .68F, 1.52F,
                        band - .14F, 0xFFEFAC67);
            }
        });
        poses.popPose();
    }
}
