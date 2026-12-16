package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.MoonPostEntity;
import io.github.tki_sor.veilmatics.server.MoonPath;
import io.github.tki_sor.veilmatics.simulation.PrismFlight;
import net.minecraft.core.Direction;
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
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/// A single light packet, steered by the same turns held by the sender.
/// A removed or unobserved span must never paint through an opaque wall.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class MoonPostRenderer implements BlockEntityRenderer<MoonPostEntity, MoonPostRenderer.State> {
    private final ItemModelResolver models;

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.MOON_POST_ENTITY.getId(),
                () -> (BlockEntityRendererProvider<MoonPostEntity, State>) MoonPostRenderer::new);
    }

    private MoonPostRenderer(BlockEntityRendererProvider.Context context) {
        models = context.itemModelResolver();
    }

    public static final class State extends BlockEntityRenderState {
        final ItemStackRenderState item = new ItemStackRenderState();
        boolean visible, marker, receiver, moving, near;
        Direction socket = Direction.UP;
        PrismFlight path = PrismFlight.EMPTY;
        float x, y, z, progress, pulse, size, yaw, pitch;
        double centerX, centerY, centerZ;
        int charge, ink;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public AABB getRenderBoundingBox(MoonPostEntity post) {
        var at = post.getBlockPos();
        var bounds = new AABB(at);
        var route = post.flight();
        for (int i = 0; i < route.legs(); i++) {
            at = at.relative(MoonPath.ray(route, i), route.span(i));
            bounds = bounds.minmax(new AABB(at));
        }
        return bounds;
    }

    @Override public void extractRenderState(MoonPostEntity post, State s, float partial, Vec3 camera,
                                            ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(post, s, partial, camera, overlay);
        s.visible = false;
        s.marker = false;
        s.size = 0;
        s.item.clear();
        s.path = PrismFlight.EMPTY;
        var level = post.getLevel();
        var at = post.getBlockPos();
        if (level == null || at.getY() > WorkshopCutaway.ceiling()) return;
        long now = level.getGameTime();
        s.receiver = post.receiving();
        s.charge = Math.min(5, Math.ceilDiv(post.reserveJ(), PrismFlight.CELL_J / 5));
        s.socket = post.cellFace();
        s.ink = switch (post.status()) {
            case READY, EMPTY -> 0xFF6695A6;
            case FLYING -> 0xFFE3CAFF;
            case NO_CELL, CELL_MIXED, CELL_FULL -> 0xFFFFBF61;
            case LATCHED, STOPPED -> 0xFFE99848;
            default -> 0xFFDE5260;
        };
        s.pulse = s.receiver && post.received() >= 0
                ? Math.max(0, 1 - ((now - post.received()) + partial) / MoonPostEntity.RECEIPT) : 0;
        s.marker = at.distToCenterSqr(camera) < 28 * 28 && (!s.receiver || s.pulse > 0);
        s.visible = s.marker;
        if (!post.laden() || post.flight().code() == 0 || s.receiver) return;
        var survey = MoonPath.follow(level, at, post.front());
        if (!survey.linked() || !survey.flight().equals(post.flight())) return;
        var path = survey.flight();
        s.moving = post.status() == MoonPostEntity.Status.FLYING;
        s.progress = path.distanceAt(post.age(now, partial));
        float left = s.progress;
        s.x = s.y = s.z = 0;
        int h = at.getY();
        for (int i = 0; i < path.legs(); i++) {
            Direction face = MoonPath.ray(path, i);
            h += face.getStepY() * path.span(i);
            if (h > WorkshopCutaway.ceiling()) return;
            float stride = Math.clamp(left, 0, path.span(i));
            left -= stride;
            s.x += 16 * stride * face.getStepX();
            s.y += 16 * stride * face.getStepY();
            s.z += 16 * stride * face.getStepZ();
        }
        s.path = path;
        s.visible = true;
        double dx = camera.x - at.getX() - .5 - s.x / 16;
        double dz = camera.z - at.getZ() - .5 - s.z / 16;
        double dy = camera.y - at.getY() - .5 - s.y / 16;
        s.near = dx * dx + dy * dy + dz * dz < 32 * 32;
        if (!s.near || s.progress < .66F || s.progress > path.distance() - .66F) return;
        var item = post.cargo();
        models.updateForTopItem(s.item, item.copyWithCount(1), ItemDisplayContext.FIXED, level, null, 0);
        if (s.item.isEmpty()) return;
        var b = s.item.getModelBoundingBox();
        double side = Math.max(b.maxX - b.minX, Math.max(b.maxY - b.minY, b.maxZ - b.minZ));
        if (!Double.isFinite(side) || side < .0001) return;
        s.centerX = -(b.minX + b.maxX) * .5;
        s.centerY = -(b.minY + b.maxY) * .5;
        s.centerZ = -(b.minZ + b.maxZ) * .5;
        s.size = (float) (5.25 / side);
        s.yaw = (float) Math.toDegrees(Math.atan2(dx, dz));
        s.pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
    }

    @Override public void submit(State s, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        if (!s.visible) return;
        poses.pushPose();
        poses.translate(.5F, .5F, .5F);
        poses.scale(1 / 16F, 1 / 16F, 1 / 16F);
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (p, v) -> {
            if (s.marker) meter(s, p, v);
            if (s.path.code() != 0) beam(s, p, v);
        });
        if (s.size > 0) {
            poses.translate(s.x, s.y, s.z);
            poses.rotateDegrees(Axis.YP, s.yaw);
            poses.rotateDegrees(Axis.XP, s.pitch);
            poses.scale(s.size, s.size, s.size);
            poses.translate(s.centerX, s.centerY, s.centerZ);
            s.item.submit(poses, out, LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0);
        }
        poses.popPose();
    }

    /// The five-window cassette is always on the actual supply side. A jade
    /// flash replaces it for one receipt pulse only on a successful delivery.
    private static void meter(State s, PoseStack.Pose p, VertexConsumer v) {
        var side = s.socket;
        var axis = side.getAxis();
        float x = 7.18F * side.getStepX();
        float y = 7.18F * side.getStepY();
        float z = 7.18F * side.getStepZ();
        if (s.receiver) {
            float w = 2 + 1.5F * s.pulse;
            for (int i = -1; i <= 1; i += 2) {
                LiquidMesh.volume(p, v, LightCoordsUtil.FULL_BRIGHT, i*w-.45F, 6.75F, -2.5F, i*w+.45F, 7.65F, 2.5F,
                        0xFFFFFEEE, 0xFF87E3C8, 0xFF278D94);
            }
            return;
        }
        LiquidMesh.volume(p, v, s.lightCoords, x - (axis == Direction.Axis.X ? .4F : 3.75F),
                y - (axis == Direction.Axis.Y ? .4F : 1.25F), z - (axis == Direction.Axis.X ? 3.75F : axis == Direction.Axis.Z ? .4F : 1.25F),
                x + (axis == Direction.Axis.X ? .4F : 3.75F), y + (axis == Direction.Axis.Y ? .4F : 1.25F),
                z + (axis == Direction.Axis.X ? 3.75F : axis == Direction.Axis.Z ? .4F : 1.25F),
                0xFFC07A53, 0xFF724038, 0xFF442635);
        for (int i = 0; i < 5; i++) {
            float delta = (i - 2) * 1.43F;
            float a = x + .37F * side.getStepX() + (axis == Direction.Axis.X ? 0 : delta);
            float b = y + .37F * side.getStepY();
            float c = z + .37F * side.getStepZ() + (axis == Direction.Axis.X ? delta : 0);
            int ink = i >= s.charge ? 0xFF323353 : 0xFFD3B2FF;
            LiquidMesh.volume(p, v, i < s.charge ? LightCoordsUtil.FULL_BRIGHT : s.lightCoords,
                    a - .42F, b - .42F, c - .42F, a + .42F, b + .42F, c + .42F, ink, ink, 0xFF594580);
        }
    }

    private static void beam(State s, PoseStack.Pose p, VertexConsumer v) {
        int x = 0, y = 0, z = 0, passed = 0;
        float location = s.progress * 16;
        for (int i = 0; i < s.path.legs(); i++) {
            var ray = MoonPath.ray(s.path, i);
            int span = s.path.span(i) * 16;
            float start = i == 0 ? 7.9F : 0;
            float end = i == s.path.legs() - 1 ? span - 7.9F : span;
            int ink = s.moving ? 0xFFB69BE6 : 0xFF645880;
            rod(p, v, x, y, z, ray, start, end, .18F, ink, 0xFF665BB4);
            if (s.moving) {
                // Two small pulses trail the cargo, even across a folded corner.
                for (int j = 0; j < 2; j++) {
                    float a = location - passed - 7 - j * 6;
                    rod(p, v, x, y, z, ray, Math.max(start, a - 4), Math.min(end, a), .43F, 0xFFFFF7FE, 0xFFDCAAFE);
                }
            }
            x += ray.getStepX() * span;
            y += ray.getStepY() * span;
            z += ray.getStepZ() * span;
            passed += span;
        }
        if (location < 7 || location > passed - 7) return;
        int highlight = s.moving ? 0xFFFEF1DC : s.ink;
        float r = s.near ? 3.1F : 1.6F;
        for (int i = 0; i < (s.near ? 6 : 1); i++) {
            float dx = s.near && i < 2 ? (i == 0 ? -r : r) : 0;
            float dy = i == 2 ? -r : i == 3 ? r : 0;
            float dz = i == 4 ? -r : i == 5 ? r : 0;
            float a = s.x + dx, b = s.y + dy, c = s.z + dz;
            LiquidMesh.volume(p,v,LightCoordsUtil.FULL_BRIGHT,a-.66F,b-.66F,c-.66F,a+.66F,b+.66F,c+.66F,
                    highlight, s.moving ? 0xFFBDA4FF : s.ink, 0xFF684783);
        }
    }

    private static void rod(PoseStack.Pose p, VertexConsumer v, int x, int y, int z,
                            Direction ray, float a, float b, float h, int top, int side) {
        if (a >= b) return;
        int dx = ray.getStepX(), dy = ray.getStepY(), dz = ray.getStepZ();
        LiquidMesh.volume(p, v, LightCoordsUtil.FULL_BRIGHT,
                x + (dx < 0 ? -b : dx > 0 ? a : -h), y + (dy < 0 ? -b : dy > 0 ? a : -h),
                z + (dz < 0 ? -b : dz > 0 ? a : -h), x + (dx < 0 ? -a : dx > 0 ? b : h),
                y + (dy < 0 ? -a : dy > 0 ? b : h), z + (dz < 0 ? -a : dz > 0 ? b : h),
                top, side, 0xFF705398);
    }
}
