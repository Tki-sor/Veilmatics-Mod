package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import static io.github.tki_sor.veilmatics.client.KineticSkin.box;
import static io.github.tki_sor.veilmatics.client.KineticSkin.cut;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.PickerArmBlock;
import io.github.tki_sor.veilmatics.server.PickerArmEntity;
import io.github.tki_sor.veilmatics.simulation.GripperMotion;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.resources.Identifier;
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
    private static final Identifier SKIN = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,
            "textures/block/picker_joint.png");
    private static final KineticSkin PIN = cut(0, 0, 8, 8), RING = cut(8, 0, 16, 8);
    private static final KineticSkin NAVY = cut(0, 8, 8, 12), STEEL = cut(0, 12, 8, 16);
    private static final KineticSkin ENAMEL = cut(8, 8, 16, 11), BRASS = cut(8, 12, 16, 15);
    private final ItemModelResolver models;

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.PICKER_SERVO.getId(),
                () -> (BlockEntityRendererProvider<PickerArmEntity, State>) PickerArmRenderer::new);
    }

    private PickerArmRenderer(BlockEntityRendererProvider.Context context) { models = context.itemModelResolver(); }

    public static final class State extends BlockEntityRenderState {
        final ItemStackRenderState cargo = new ItemStackRenderState(), sample = new ItemStackRenderState();
        GripperMotion.Pose pose;
        float front;
        int lamp;
        SolidView rotary = SolidView.RELATIVE;
        boolean draw, near, detailed;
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
        boolean closed = arm.carrying() != Items.AIR;
        float elapsed = (level.getGameTime() - arm.movedAt() + partial) / arm.travelTicks();
        state.pose = arm.movedAt() < 0 && !closed
                ? GripperMotion.solve(state.front, 5, 11, 0)
                : GripperMotion.stroke(a.x(), a.y(), a.z(), b.x(), b.y(), b.z(), state.front,
                        elapsed, closed, arm.trimming());
        double theta = Math.toRadians(state.pose.yaw());
        double dx = 16 * (camera.x() - pos.getX() - .5);
        double dz = 16 * (camera.z() - pos.getZ() - .5);
        double dy = 16 * (camera.y() - pos.getY());
        double sin = Math.sin(theta), cos = Math.cos(theta);
        state.detailed = dx * dx + dy * dy + dz * dz < 16 * 16 * 13 * 13;
        state.rotary = new SolidView(dx * cos - dz * sin, dy, dz * cos + dx * sin);
        state.lamp = switch (arm.phase()) {
            case TAKEN, SENT, AIM -> 0xFF7CE9C7;
            case BLOCKED, NO_TRAY, CONFLICT -> 0xFFF2754F;
            case POWER, STOP -> 0xFFE4A350;
            default -> 0xFF476374;
        };
        state.cargo.clear();
        state.sample.clear();
        if (state.near && closed) models.updateForTopItem(state.cargo, new ItemStack(arm.carrying()),
                ItemDisplayContext.FIXED, level, null, 0);
        if (state.detailed && arm.pattern() != Items.AIR) models.updateForTopItem(state.sample, new ItemStack(arm.pattern()),
                ItemDisplayContext.FIXED, level, null, 0);
    }

    @Override public void submit(State state, PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
        if (!state.draw) return;
        int light = state.lightCoords;
        var pose = state.pose;
        float r = pose.reach(), y = pose.height();
        int lamp = state.lamp;
        boolean near = state.near, detailed = state.detailed;
        poses.pushPose();
        poses.translate(.5F, 0, .5F);
        poses.scale(.0625F, .0625F, .0625F);

        // Fixed selector on the plinth; never follows the load or spins under it.
        poses.pushPose();
        poses.rotateDegrees(Axis.YP, state.front);
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(SKIN), (m, out) ->
                LiquidMesh.volume(m, out, light, -1.66F, 2.53F, -8.025F, 1.66F, 3.49F, -7.65F,
                        lamp, lamp, 0xFF2A262C));
        if (!state.sample.isEmpty()) {
            poses.translate(0, 4.83F, 6.43F);
            poses.rotateDegrees(Axis.XP, -65);
            held(state.sample, poses, collector, light, 2.2F, .6F);
        }
        poses.popPose();

        poses.rotateDegrees(Axis.YP, pose.yaw());
        var rotor = state.rotary;
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(SKIN), (m, out) -> {
            JointMetal.cut(m, out, light, rotor, false, 0, 5.14F, 0, 4.48F, .56F, RING, NAVY);
            JointMetal.cut(m, out, light, rotor, false, 0, 6.09F, 0, 3.79F, .48F, RING, STEEL);
            for (int i = -1; i <= 1; i += 2) {
                float x = i * 1.87F;
                box(m, out, light, rotor, x - .61F, 6.42F, -1.52F, x + .61F, 8.97F, 1.52F, STEEL, NAVY);
            }
            if (near) {
                box(m, out, light, rotor, -1.34F, 5.78F, 3.28F, 1.34F, 6.8F, 4.49F, BRASS, BRASS);
                box(m, out, light, rotor, -1.62F, 5.94F, -3.85F, 1.62F, 7.72F, -1.78F, NAVY, NAVY);
            }
        });
        beam(poses, collector, light, rotor, 0, GripperMotion.PIN, pose.elbowR(), pose.elbowY(), true, near, detailed);
        beam(poses, collector, light, rotor, pose.elbowR(), pose.elbowY(), r, y + GripperMotion.WRIST, false, near, detailed);
        poses.translate(0, y, r);
        float gap = 2.39F - .67F * pose.jaw();
        SolidView eye = new SolidView(rotor.x(), rotor.y() - y, rotor.z() - r);
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(SKIN), (m, out) -> {
            box(m, out, light, eye, -2.43F, 1.92F, -1.06F, 2.43F, 3.54F, 1.07F, NAVY, NAVY);
            if (near) {
                JointMetal.cut(m, out, light, eye, true, 0, GripperMotion.WRIST, 0, 1.14F, 1.43F, RING, NAVY);
                box(m, out, light, eye, -1.56F, 2.13F, 1.04F, 1.56F, 3.37F, 1.47F, BRASS, BRASS);
                if (eye.y() > 4.15) LiquidMesh.cap(m, out, light, -.93F, 4.17F, -.33F, .93F, .36F, lamp);
            }
            for (int side = -1; side <= 1; side += 2) {
                float x = side * gap;
                box(m, out, light, eye, x - .36F, -.81F, -.73F, x + .36F, 2.13F, .73F, STEEL, STEEL);
                if (!near) continue;
                box(m, out, light, eye, x - .52F, -.89F, -.86F, x + .52F, .06F, .86F, NAVY, NAVY);
                box(m, out, light, eye, x - .49F, 1.49F, -.95F, x + .49F, 2.25F, .95F, BRASS, BRASS);
                if (detailed) {
                    float shoe = x - side * .40F;
                    LiquidMesh.solid(eye, m, out, light, shoe - .12F, -.68F, -.67F, shoe + .12F, .62F, .67F,
                            0xFF4A6A69, 0xFF2F514B, 0xFF213B3C);
                }
            }
        });
        if (!state.cargo.isEmpty()) {
            poses.rotateDegrees(Axis.XP, -78);
            held(state.cargo, poses, collector, light, 2.65F, 1.65F);
        }
        poses.popPose();
    }

    /// Fit the baked silhouette into the two pads. A thin plate and a
    /// miniature machine block do not share the same item transform.
    private static void held(ItemStackRenderState item, PoseStack poses, SubmitNodeCollector collector,
                             int light, float span, float depth) {
        var b = item.getModelBoundingBox();
        double extent = Math.max(b.getXsize(), b.getYsize());
        if (Double.isFinite(extent) && extent > .001 && Double.isFinite(b.getZsize())) {
            float xy = (float) Math.min(7D, span / extent);
            poses.scale(xy, xy, (float) Math.min(xy, depth / Math.max(.001D, b.getZsize())));
            poses.translate((float) (-(b.minX + b.maxX) / 2), (float) (-(b.minY + b.maxY) / 2),
                    (float) (-(b.minZ + b.maxZ) / 2));
        } else poses.scale(span, span, depth);
        item.submit(poses, collector, light, OverlayTexture.NO_OVERLAY, 0);
    }

    /// Pivot at the centre of the octagonal axle. The upper member is a
    /// fixed casting; only the twin exposed rails on the forearm telescope.
    private static void beam(PoseStack poses, SubmitNodeCollector collector, int light, SolidView rotary,
                             float startR, float startY, float endR, float endY,
                             boolean base, boolean near, boolean detailed) {
        float length = Math.max(.2F, (float) Math.hypot(endR - startR, endY - startY));
        float sin = (startY - endY) / length, cos = (endR - startR) / length;
        double dy = rotary.y() - startY, dr = rotary.z() - startR;
        SolidView eye = new SolidView(rotary.x(), dy * cos + dr * sin, dr * cos - dy * sin);
        poses.pushPose();
        poses.translate(0, startY, startR);
        poses.rotateDegrees(Axis.XP, (float) Math.toDegrees(Math.atan2(sin, cos)));
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(SKIN), (m, out) -> {
            JointMetal.cut(m, out, light, eye, true, 0, 0, 0, base ? 2.02F : 1.94F, base ? 2.62F : 2.16F,
                    PIN, NAVY);
            if (!near || length < 5.3F) {
                float half = base ? 1.33F : 1.22F;
                box(m, out, light, eye, -half, -.85F, 1.42F, half, .85F, length,
                        base ? ENAMEL : STEEL, base ? ENAMEL : STEEL);
                return;
            }
            if (base) {
                box(m, out, light, eye, -1.28F, -1.02F, 1.45F, 1.28F, 1.07F, length - .9F, ENAMEL, ENAMEL);
                box(m, out, light, eye, -.94F, -1.64F, .47F, .94F, -.96F, length - .65F, NAVY, NAVY);
                if (eye.y() > 1.07) LiquidMesh.cap(m, out, light, -.64F, 1.09F, 2.15F, .64F, 5.97F, 0xFF3B5369);
                if (detailed) {
                    box(m, out, light, eye, -1.4F, -1.17F, 2.09F, 1.4F, 1.17F, 2.69F, NAVY, NAVY);
                    box(m, out, light, eye, -.46F, -1.91F, 1.94F, .46F, -1.59F, length - .66F, STEEL, STEEL);
                }
            } else {
                for (int side = -1; side <= 1; side += 2) {
                    float x = side * .9F;
                    box(m, out, light, eye, x - .51F, -.86F, 1.2F, x + .51F, .86F, 5.76F, NAVY, NAVY);
                    box(m, out, light, eye, x - .34F, -.57F, 5.46F, x + .34F, .57F, length, STEEL, STEEL);
                }
                box(m, out, light, eye, -1.49F, -.98F, 4.9F, 1.49F, 1.03F, 5.93F, BRASS, BRASS);
                if (detailed)
                    box(m, out, light, eye, -.26F, -.79F, 1.63F, .26F, -.09F, length - .69F, NAVY, NAVY);
            }
        });
        poses.popPose();
    }
}
