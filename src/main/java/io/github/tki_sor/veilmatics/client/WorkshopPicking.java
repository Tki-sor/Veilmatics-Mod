package io.github.tki_sor.veilmatics.client;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.function.Function;

public final class WorkshopPicking {
    private static BlockPos target;
    private static boolean reachable;
    private static BlockHitResult surface;

    private WorkshopPicking() {}

    public static BlockPos target() {
        return target;
    }

    public static boolean reachable() {
        return reachable;
    }

    public static void update(Minecraft minecraft) {
        surface = null;
        target = null;
        reachable = false;
        var player = minecraft.player;
        var level = minecraft.level;
        if (!CameraController.controlsActive() || player == null || level == null) return;

        var camera = minecraft.gameRenderer.mainCamera();
        var window = minecraft.getWindow();
        minecraft.crosshairPickEntity = null;
        minecraft.hitResult = BlockHitResult.miss(player.getEyePosition(), Direction.UP, player.blockPosition());
        if (!CameraController.worldPointer() || !CameraController.projectionReady() || !camera.isInitialized() || window.getGuiScaledWidth() <= 0 || window.getGuiScaledHeight() <= 0) return;

        Vec3 origin = camera.position();
        Vec3 ray = cursorRay(camera.getNearPlane(camera.getFov()), CameraController.cursorX(),
                CameraController.cursorY(), window.getGuiScaledWidth(), window.getGuiScaledHeight());
        double range = player.blockInteractionRange();
        BlockHitResult hit;
        if (CameraController.planning()) {
            int layer = CameraController.layer();
            Vec3 point = layerPoint(origin, ray, layer);
            if (point == null) return;
            var context = CollisionContext.of(player);
            hit = layerHit(origin, ray, layer, point, pos -> {
                if (!loaded(level, pos)) return null;
                return level.getBlockState(pos).getShape(level, pos, context);
            });
            if (hit != null) {
                target = hit.getBlockPos();
            } else {
                target = layerCell(point, layer);
                if (!loaded(level, target)
                        || !level.getBlockState(target).isAir()) return;
                var support = target.below();
                if (!level.getBlockState(support).isFaceSturdy(level, support, Direction.UP)) return;
                hit = new BlockHitResult(point, Direction.UP, support, false);
            }
        } else {
            double length = origin.distanceTo(player.getEyePosition()) + Math.max(range, player.entityInteractionRange()) + 2;
            hit = level.clip(new ClipContext(origin, origin.add(ray.scale(length)),
                    ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
            // Clip the camera ray at the first block. A creature behind it cannot steal a click.
            Vec3 end = hit.getLocation();
            EntityHitResult nearest = null;
            for (var entity : level.getEntities(player, new AABB(origin, end), WorkshopTarget::pickable)) {
                var contact = entity.getBoundingBox().clip(origin, end);
                if (contact.isPresent()) {
                    end = contact.get();
                    nearest = new EntityHitResult(entity, end);
                }
            }
            if (nearest != null) {
                var legal = WorkshopTarget.contact(minecraft, nearest.getEntity());
                if (legal != null) {
                    minecraft.hitResult = legal;
                    minecraft.crosshairPickEntity = legal.getEntity();
                }
                return;
            }
            surface = hit;
            // 保留落点供锁定容差使用，原版交互只收到 MISS，不能挖掘或对地放置。
            if (WorkshopMode.combat()) return;
            if (hit.getType() != HitResult.Type.BLOCK) return;
            target = hit.getBlockPos();
        }

        // The camera may travel far outside the player's interaction sphere.
        Vec3 eye = player.getEyePosition();
        if (inReach(eye, hit.getLocation(), range)
                && level.getWorldBorder().isWithinBounds(target)
                && level.getWorldBorder().isWithinBounds(hit.getBlockPos())) {
            // Cutaway hides upper floors from the camera, but walls still block the player's hand.
            var first = level.clip(new ClipContext(eye, hit.getLocation(),
                    ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
            if (!unobstructed(first, hit.getBlockPos())) return;
            minecraft.hitResult = hit;
            reachable = true;
        }
    }

    static boolean assistSurface(AABB box, BlockHitResult hit) {
        // A near miss in the overhead view normally lands on the ground behind the mob.
        return hit.getType() == HitResult.Type.MISS
                || (hit.getDirection() == Direction.UP && hit.getLocation().y <= box.minY + 0.01);
    }

    static boolean nearRay(AABB box, Vec3 origin, Vec3 end) {
        return box.inflate(0.4).clip(origin, end).isPresent();
    }

    public static HitResult attackPick(Minecraft mc) {
        update(mc);
        var locked = WorkshopTarget.entity(mc);
        if (locked == null || surface == null) return mc.hitResult;
        Vec3 origin = mc.gameRenderer.mainCamera().position();
        var box = locked.getBoundingBox();
        if (!assistSurface(box, surface) || !nearRay(box, origin, surface.getLocation())) return mc.hitResult;
        var cover = mc.level.clip(new ClipContext(origin, box.getCenter(),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
        if (cover.getType() != HitResult.Type.MISS) return mc.hitResult;
        var legal = WorkshopTarget.contact(mc, locked);
        return legal != null ? legal : mc.hitResult;
    }

    static boolean loaded(ClientLevel level, BlockPos pos) {
        return level.isInWorldBounds(pos) && level.getChunkSource().hasChunk(
                SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()));
    }

    static Vec3 cursorRay(Camera.NearPlane plane, double cursorX, double cursorY, int width, int height) {
        float x = (float) (2 * cursorX / width - 1);
        float y = (float) (1 - 2 * cursorY / height);
        return plane.getPointOnPlane(x, y).normalize();
    }

    static Vec3 layerPoint(Vec3 origin, Vec3 ray, int layer) {
        if (ray.y >= -1.0e-6 || origin.y <= layer) return null;
        return origin.add(ray.scale((layer - origin.y) / ray.y));
    }

    static BlockHitResult layerHit(Vec3 origin, Vec3 ray, int layer, Vec3 bottom,
                                   Function<BlockPos, VoxelShape> outline) {
        Vec3 top = origin.y > layer + 1 ? layerPoint(origin, ray, layer + 1) : origin;
        // VoxelShape.clip probes 0.1% into the segment for inside hits. Start just above the face.
        Vec3 start = origin.y > layer + 1.002 ? top.add(ray.scale(0.002 / ray.y)) : origin;
        return BlockGetter.traverseBlocks(top, bottom, outline, (shapes, pos) -> {
            if (pos.getY() != layer) return null;
            var shape = shapes.apply(pos);
            return shape == null ? null : shape.clip(start, bottom, pos);
        }, ignored -> null);
    }

    static BlockPos layerCell(Vec3 point, int layer) {
        return BlockPos.containing(point.x, layer, point.z);
    }

    static boolean unobstructed(BlockHitResult first, BlockPos clicked) {
        // A ray ending exactly on the clicked face may miss the surface.
        return first.getType() == HitResult.Type.MISS || first.getBlockPos().equals(clicked);
    }

    static boolean inReach(Vec3 eye, Vec3 hit, double range) {
        return eye.distanceToSqr(hit) < range * range;
    }
}
