package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.StockGateBlock;
import io.github.tki_sor.veilmatics.server.WorksCrateBlock;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.ShaftElbowBlock;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;

import java.util.function.Function;

public final class WorkshopPicking {
    private static BlockPos target;
    private static boolean reachable;
    private static BlockHitResult surface;
    private static boolean faceBlocked;

    private WorkshopPicking() {}

    public static BlockPos target() {
        return target;
    }

    public static boolean reachable() {
        return reachable;
    }

    static boolean faceBlocked(HitResult current) {
        return faceBlocked && current == surface;
    }

    public static void update(Minecraft minecraft) {
        surface = null;
        faceBlocked = false;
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
        Vec3 ray = cursorRay(inverseProjection(camera), CameraController.cursorX(), CameraController.cursorY(),
                window.getGuiScaledWidth(), window.getGuiScaledHeight());
        if (ray == Vec3.ZERO) return;
        double range = player.blockInteractionRange();
        BlockHitResult hit;
        BlockPos mountedTarget = null;
        boolean exactCap = false;
        if (CameraController.planning()) {
            int layer = CameraController.layer();
            Vec3 point = layerPoint(origin, ray, layer);
            if (point == null) return;
            if (ModulePlanner.active() || CanopyDraft.active()) {
                // The lip sits above the layer floor. At a shallow camera
                // angle the two projections can be a whole tile apart.
                if (!ModulePlanner.active()) point = point.add(ray.scale(CanopyDraft.LIP / ray.y));
                target = layerCell(point, layer);
                reachable = player.isWithinBlockInteractionRange(target, 0);
                return;
            }
            var context = CollisionContext.of(player);
            hit = layerHit(origin, ray, layer, point, pos -> {
                if (!loaded(level, pos)) return null;
                return level.getBlockState(pos).getShape(level, pos, context);
            });
            /// 浅俯视角下，传送带、解析台与电池架的低顶面可能投影到邻格。只取切层下第一处可见支点。
            var tool = player.getMainHandItem();
            boolean crown = tool.is(ContentRegistry.ROLL_STAND_ITEM.get()) || tool.is(ContentRegistry.CASING_PRESS_ITEM.get());
            if (hit == null && (crown || tool.is(ContentRegistry.WAYSIDE_LOADER_ITEM.get())
                    || tool.is(ContentRegistry.LOADING_YOKE_ITEM.get())
                    || tool.is(ContentRegistry.DISPATCH_MAST_ITEM.get())
                    || tool.is(ContentRegistry.PHASE_LENS_ITEM.get())
                    || tool.is(ContentRegistry.CELL_RACK_ITEM.get()) || tool.is(ContentRegistry.MOON_CAROUSEL_ITEM.get()))) {
                var deck = lowerFace(ray, point, p -> loaded(level, p)
                        ? level.getBlockState(p).getShape(level, p, context) : null);
                if (deck != null && deck.getType() == HitResult.Type.BLOCK && deck.getDirection() == Direction.UP
                        && !deck.isInside() && deck.getBlockPos().getY() == layer - 1
                        && (crown ? io.github.tki_sor.veilmatics.server.RollPermit.bed(level.getBlockState(deck.getBlockPos()))
                                  : PlanPlacement.frameMount(level.getBlockState(deck.getBlockPos()), tool, Direction.UP))
                        && level.getBlockState(deck.getBlockPos().above()).isAir()) {
                    hit = deck;
                    mountedTarget = deck.getBlockPos().above();
                    exactCap = true;
                }
            }
            // Keep a full-height mirror court visible while reading its
            // ground scale. Only an actual visible tile can extend a probe
            // pick. Never change a build target or bypass the hand check.
            if (hit == null && !player.isSecondaryUseActive() &&
                    (player.getMainHandItem().is(ContentRegistry.POWER_PROBE.get())
                    || player.getMainHandItem().isEmpty() && player.getOffhandItem().is(ContentRegistry.POWER_PROBE.get()))) {
                var dial = lowerFace(ray, point, pos -> loaded(level, pos)
                        ? level.getBlockState(pos).getShape(level, pos, context) : null);
                if (dial != null && dial.getType() == HitResult.Type.BLOCK
                        && level.getBlockState(dial.getBlockPos()).is(ContentRegistry.AZIMUTH_TILE.get())) hit = dial;
            }
            if (hit != null) {
                target = mountedTarget == null ? hit.getBlockPos() : mountedTarget;
                var face = hit.getDirection();
                var held = player.getMainHandItem();
                boolean sensor = held.is(ContentRegistry.STOCK_SENSOR_ITEM.get());
                boolean tally = held.is(ContentRegistry.TALLY_COUNTER_ITEM.get());
                boolean bridge = held.is(ContentRegistry.HEAT_BRIDGE_ITEM.get());
                boolean drive = drivePart(held, face, PlanPlacement.direction(player));
                boolean collector = held.is(ContentRegistry.AMETHYST_COLLECTOR_ITEM.get());
                boolean vessel = WorksCrateBlock.accepts(held) || PlanPlacement.emptyCauldron(held);
                boolean bracket = PlanPlacement.anchorPart(held);
                if (!hit.isInside() && held.isComponentsPatchEmpty()
                        && StockGateBlock.accepts(held, level.getBlockState(target))) {
                    var socket = target.relative(face);
                    if (loaded(level, socket) && level.getWorldBorder().isWithinBounds(socket)
                            && level.getBlockState(socket).isAir()) {
                        mountedTarget = socket;
                        exactCap = true;
                    }
                } else if (!hit.isInside() && face.getAxis().isHorizontal()
                        && (sensor || tally || bridge || drive || collector || vessel || bracket
                        || PlanPlacement.powerPart(held) || PipeSketch.holds(held))) {
                    var base = level.getBlockState(target);
                    boolean liftShaft = drive && PlanPlacement.liftShaft(level, target, base, held, face);
                    boolean contact;
                    if (sensor) contact = PlanPlacement.stockSupport(base);
                    else if (tally) contact = base.getBlock() instanceof TransportBlock;
                    else if (bridge) contact = PlanPlacement.bridgeSupport(base, face, PlanPlacement.direction(player).getOpposite());
                    else if (collector) contact = PlanPlacement.collectorCap(level, target, base, held, face);
                    else if (vessel) contact = PlanPlacement.vesselMount(base, held, face);
                    else if (bracket) contact = PlanPlacement.frameMount(level,target,base,held,face);
                    else if (drive) contact = liftShaft || PlanPlacement.shaftEnd(base, face)
                            || PlanPlacement.shaftMount(held, base, face);
                    else if (PipeSketch.holds(held)) contact = PipeSketch.support(target, base, face, held);
                    else contact = PlanPlacement.powerPort(base, face, held);
                    var next = target.relative(face);
                    if (contact && loaded(level, next) && level.getWorldBorder().isWithinBounds(next)
                            && level.getBlockState(next).isAir()) {
                        if (drive || collector || vessel || bracket) mountedTarget = next;
                        else target = next;
                        exactCap = collector || vessel || bracket || liftShaft || held.is(ContentRegistry.WATER_WHEEL_ITEM.get())
                                || held.is(ContentRegistry.SHAFT_ELBOW_ITEM.get())
                                || base.is(ContentRegistry.SHAFT_FORK.get())
                                || base.is(ContentRegistry.SHAFT_ELBOW.get());
                    }
                }
            } else {
                target = layerCell(point, layer);
                if (!loaded(level, target)
                        || !level.getBlockState(target).isAir()) return;
                var support = target.below();
                if (!level.isInWorldBounds(support)) return;
                var base = level.getBlockState(support);
                var held = player.getMainHandItem();
                boolean cable = (base.is(ContentRegistry.POWER_CABLE.get()) || PlanPlacement.inlinePart(base))
                        && PlanPlacement.powerPart(held) && PlanPlacement.powerPort(base, Direction.UP, held);
                boolean tower = base.is(ContentRegistry.SHAFT.get())
                        && base.getValue(BlockStateProperties.AXIS) == Direction.Axis.Y
                        && (held.is(ContentRegistry.SHAFT_ITEM.get()) || held.is(ContentRegistry.POWERED_MINE_ITEM.get())
                        || held.is(ContentRegistry.RIDGE_TURBINE_ITEM.get())
                        || held.is(ContentRegistry.FOLDWING_TURBINE_ITEM.get())
                        || held.is(ContentRegistry.POWER_PROBE.get()) && player.isSecondaryUseActive());
                boolean liftExit = base.is(ContentRegistry.MECHANICAL_LIFT.get())
                        && (held.is(ContentRegistry.BELT_ITEM.get()) || held.is(ContentRegistry.SPLITTER_ITEM.get()))
                        && held.getComponentsPatch().isEmpty();
                exactCap = liftExit || PlanPlacement.frameMount(base, held, Direction.UP)
                        || StockGateBlock.accepts(held, base)
                        || PlanPlacement.collectorCap(level, support, base, held, Direction.UP)
                        || PlanPlacement.vesselMount(base, held, Direction.UP);
                if (cable || tower || exactCap || PipeSketch.support(support, base, Direction.UP, held)) {
                    var start = origin.y > layer + 0.002 ? point.add(ray.scale(0.002 / ray.y)) : origin;
                    hit = base.getShape(level, support, context).clip(start, layerPoint(origin, ray, layer - 1), support);
                    if (hit == null || hit.isInside() || hit.getDirection() != Direction.UP) return;
                } else {
                    if (!base.isFaceSturdy(level, support, Direction.UP)) return;
                    hit = new BlockHitResult(point, Direction.UP, support, false);
                }
            }
            if (exactCap) {
                var placement = new BlockPlaceContext(player, InteractionHand.MAIN_HAND, player.getMainHandItem(), hit);
                var destination = mountedTarget == null ? target : mountedTarget;
                if (!placement.canPlace() || !destination.equals(placement.getClickedPos())) return;
            }
        } else {
            double length = origin.distanceTo(player.getEyePosition()) + Math.max(range, player.entityInteractionRange()) + 2;
            hit = level.clip(new ClipContext(origin, origin.add(ray.scale(length)),
                    ClipContext.Block.OUTLINE, BucketPointer.cursor(player), player));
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
            var end = hit.getLocation();
            if (exactCap) end = end.add(end.subtract(eye).scale(0.001));
            var first = level.clip(new ClipContext(eye, end,
                    ClipContext.Block.OUTLINE, BucketPointer.cursor(player), player));
            if (exactCap && (first.getType() != HitResult.Type.BLOCK || first.isInside()
                    || first.getDirection() != hit.getDirection()
                    || mountedTarget != null && first.getLocation().distanceTo(hit.getLocation()) > 0.001)) return;
            if (!unobstructed(first, hit.getBlockPos())) return;
            /// 跟随视角可见同一块的背面。手线止于面上时可能是 MISS，只记明确遮挡。
            if (surface == hit) {
                faceBlocked = hit.isInside() || first.getType() == HitResult.Type.BLOCK
                        && (first.isInside() || first.getDirection() != hit.getDirection());
            }
            if (mountedTarget != null) target = mountedTarget;
            minecraft.hitResult = hit;
            reachable = true;
        }
    }

    /// 电机正面或弯头的一只端口必须指回轴端。
    static boolean drivePart(ItemStack held, Direction face, Direction looking) {
        return face.getAxis().isHorizontal() && (PlanPlacement.shaftPart(held)
                || held.is(ContentRegistry.WATER_WHEEL_ITEM.get()) && held.getComponentsPatch().isEmpty()
                || held.is(ContentRegistry.SHAFT_ELBOW_ITEM.get())
                && ShaftElbowBlock.otherPort(looking.getOpposite(), face.getOpposite()) != null
                || held.is(ContentRegistry.ELECTRIC_MOTOR_ITEM.get()) && face == looking);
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
        return ChunkView.loaded(level, pos);
    }

    static Matrix4f inverseProjection(Camera camera) {
        // This is the world renderer's projection, including any FOV change made after getFov().
        return camera.getViewRotationProjectionMatrix(new Matrix4f()).invert();
    }

    static Vec3 cursorRay(Matrix4fc clipToCameraRelativeWorld, double cursorX, double cursorY, int width, int height) {
        if (width <= 0 || height <= 0) return Vec3.ZERO;
        float x = (float) (2 * cursorX / width - 1);
        float y = (float) (1 - 2 * cursorY / height);
        // The matrix omits translation. An interior depth therefore maps straight to a ray from the eye.
        var point = clipToCameraRelativeWorld.transformProject(x, y, 0.5F, new Vector3f());
        return point.isFinite() ? new Vec3(point.x, point.y, point.z).normalize() : Vec3.ZERO;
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

    /// Probe from the open cut towards the first surface. A missing
    /// chunk is a hard stop, not a window through a nearer roof.
    static BlockHitResult lowerFace(Vec3 ray, Vec3 cut, Function<BlockPos, VoxelShape> outline) {
        if (ray.y >= -1.0e-6 || !ray.isFinite() || !cut.isFinite()) return null;
        Vec3 start = cut.subtract(ray.scale(.003));
        Vec3 end = cut.add(ray.scale(Math.min(24, -9 / ray.y)));
        return BlockGetter.traverseBlocks(start, end, outline, (shapes, pos) -> {
            var shape = shapes.apply(pos);
            if (shape == null) return BlockHitResult.miss(start, Direction.UP, pos);
            return shape.clip(start, end, pos);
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
