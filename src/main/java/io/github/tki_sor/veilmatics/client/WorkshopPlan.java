package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** 只在客户端 tick 更新。渲染和 HUD 共用最近一次的不可变快照。 */
public final class WorkshopPlan {
    public enum Status { READY, SUPPORT_NEEDED, BLOCKED, FAR, MISSING, PENDING, BUILT }
    public record Cell(BlockPos pos, BlockState state, Status status) {
        static Cell choose(Cell next, Cell candidate, Vec3 eye, boolean belt) {
            if (candidate.status != Status.READY) return next;
            if (next == null || belt && eye.distanceToSqr(Vec3.atCenterOf(candidate.pos))
                    > eye.distanceToSqr(Vec3.atCenterOf(next.pos))) return candidate;
            return next;
        }
    }

    private static final List<BlockPos> anchors = new ArrayList<>();
    private static final List<Boolean> axes = new ArrayList<>();
    private static final Set<BlockPos> attempted = new HashSet<>();
    private static List<BlockPos> locked = List.of();
    private static List<Cell> blueprint = List.of();
    private static Direction lockedFacing;
    private static Direction snapshotFacing;
    private static int snapshotLayer;
    private static boolean shown;
    private static List<Cell> cells = List.of();
    private static ClientLevel world;
    private static ItemStack material = ItemStack.EMPTY;
    private static int slot;
    private static boolean xFirst = true;
    private static int spacing = 1;
    private static boolean overflow;
    private static boolean invalidBelt;
    private static BlockPos lastTarget;
    private static BlockState cursorState;
    private static BlockState pinnedState;
    private static boolean running;
    private static int cooldown;

    private WorkshopPlan() {}

    public static List<Cell> preview() { return cells; }
    public static int anchorCount() { return anchors.size(); }
    private static boolean belt() {
        return material.getItem() instanceof BlockItem item && item.getBlock() == ContentRegistry.BELT.get();
    }

    public static boolean fixedSpacing() {
        if (!(material.getItem() instanceof BlockItem item)) return false;
        var block = item.getBlock();
        return block == ContentRegistry.BELT.get() || block == ContentRegistry.POWER_CABLE.get()
                || PlanPlacement.verticalTransport(block);
    }

    public static boolean invalidBelt() { return invalidBelt; }
    public static int spacing() { return fixedSpacing() ? 1 : spacing; }
    public static boolean xFirst() { return xFirst; }
    public static boolean overflow() { return overflow; }
    public static boolean running() { return running; }
    public static boolean confirmed() { return !locked.isEmpty(); }

    public static boolean waiting() { return confirmed() && PlacementAck.pending(); }
    public static boolean timedOut() { return waiting() && PlacementAck.timedOut(); }

    public static boolean turned() {
        var player = Minecraft.getInstance().player;
        return lockedFacing != null && player != null && player.getDirection() != lockedFacing;
    }

    public static void markShown() {
        if (snapshotFacing != null && !anchors.isEmpty() && CameraController.planning()
                && CameraController.projectionReady() && snapshotLayer == CameraController.layer()) shown = true;
    }

    public static int count(Status status) {
        int count = 0;
        for (Cell cell : cells) if (cell.status() == status) count++;
        return count;
    }

    static void pause() {
        running = false;
        shown = false;
        snapshotFacing = null;
        cells = List.of();
    }

    public static void clear() {
        anchors.clear();
        axes.clear();
        unlock();
        cells = List.of();
        overflow = false;
        invalidBelt = false;
        lastTarget = null;
        cursorState = pinnedState = null;
    }

    private static void unlock() {
        running = false;
        shown = false;
        locked = List.of();
        blueprint = List.of();
        lockedFacing = null;
        snapshotFacing = null;
        attempted.clear();
    }

    public static void reset() {
        clear();
        world = null;
        material = ItemStack.EMPTY;
        xFirst = true;
        spacing = 1;
        cooldown = 0;
    }

    private static boolean sync(Minecraft mc) {
        if (!CameraController.active() || mc.player.isSpectator()) {
            reset();
            return false;
        }
        if (world != mc.level) {
            reset();
            world = mc.level;
        }
        if (WorkshopMode.combat()) return false;
        var held = mc.player.getMainHandItem();
        int selected = mc.player.getInventory().getSelectedSlot();
        // 生存模式放完最后一块时允许在同一槽补货。
        if (selected != slot || !(held.isEmpty() && confirmed())
                && !ItemStack.isSameItemSameComponents(held, material)) {
            clear();
            slot = selected;
            material = held.copyWithCount(1);
        }
        if (!CameraController.controlsActive() || !CameraController.planning()) running = false;
        return CameraController.controlsActive() && held.getItem() instanceof BlockItem;
    }

    private static boolean editing() {
        return sync(Minecraft.getInstance()) && CameraController.planning() && !confirmed();
    }

    private static BlockPos cursor() {
        if (!CameraController.projectionReady()) return null;
        if (CameraController.worldPointer()) {
            var target = WorkshopPicking.target();
            cursorState = null;
            var mc = Minecraft.getInstance();
            if (material.getItem() instanceof BlockItem item && item.getBlock() instanceof TransportBlock.Horizontal track
                    && target != null && mc.hitResult instanceof BlockHitResult hit
                    && hit.getType() == HitResult.Type.BLOCK) {
                var context = new BlockPlaceContext(mc.player, InteractionHand.MAIN_HAND, mc.player.getMainHandItem(), hit);
                var adjusted = item.updatePlacementContext(context);
                if (adjusted != null && target.equals(adjusted.getClickedPos())) {
                    cursorState = track.previewPlacement(adjusted);
                }
            }
            lastTarget = target != null && target.getY() == CameraController.layer() ? target.immutable() : null;
        }
        return lastTarget == null ? null : lastTarget.atY(CameraController.layer());
    }

    // Moving to Confirm crosses unrelated world cells. Only pinned points belong to the dock design.
    private static BlockPos endpoint() {
        return !CameraController.worldPointer() && !anchors.isEmpty() ? anchors.getLast() : cursor();
    }

    public static void addAnchor() {
        if (!editing() || anchors.size() >= BuildRoute.MAX_CELLS) return;
        if (CameraController.worldPointer()) WorkshopPicking.update(Minecraft.getInstance());
        var pos = cursor();
        if (pos == null || !anchors.isEmpty() && anchors.getLast().equals(pos)) return;
        if (!anchors.isEmpty()) axes.add(xFirst);
        else pinnedState = cursorState;
        anchors.add(pos.immutable());
        shown = false;
    }

    public static void toggleAxis() {
        if (!editing()) return;
        xFirst = !xFirst;
        shown = false;
    }

    public static void adjustSpacing(int delta) {
        if (!editing() || fixedSpacing()) return;
        shown = false;
        spacing = Math.clamp(spacing + delta, 1, BuildRoute.MAX_SPACING);
    }

    public static void undo() {
        shown = false;
        if (confirmed()) {
            unlock();
        } else if (!anchors.isEmpty()) {
            anchors.removeLast();
            if (!axes.isEmpty()) axes.removeLast();
        }
    }

    private static List<BlockPos> trace(BlockPos end) {
        var points = new ArrayList<>(anchors);
        if (end != null) points.add(end);
        if (belt()) {
            var route = BeltRoute.trace(points, axes, xFirst);
            overflow = route.overflow();
            invalidBelt = !overflow && !route.valid();
            return route.cells();
        }
        var route = BuildRoute.trace(points, axes, xFirst, spacing());
        invalidBelt = false;
        overflow = route.overflow();
        return route.cells();
    }

    public static void confirm() {
        var mc = Minecraft.getInstance();
        if (!sync(mc) || !CameraController.planning() || running || anchors.isEmpty()
                || !shown || mc.gui.hud.isHidden() || mc.isPaused() || !CameraController.projectionReady() || snapshotLayer != CameraController.layer()
                || snapshotFacing != mc.player.getDirection() || turned() || PlacementAck.pending()) return;
        if (!confirmed()) {
            if (CameraController.worldPointer()) WorkshopPicking.update(mc);
            var end = endpoint();
            if (end == null) return;
            var path = trace(end);
            if (overflow || invalidBelt || path.isEmpty() || !path.equals(cells.stream().map(Cell::pos).toList())) return;
            locked = path;
            blueprint = cells;
            if (!belt() && cells.getFirst().state().hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
                lockedFacing = snapshotFacing;
            }
        }
        attempted.clear();
        running = true;
    }

    public static void tick() {
        var mc = Minecraft.getInstance();
        if (cooldown > 0) cooldown--;
        if (!sync(mc)) {
            if (!PlacementAck.pending()) running = false;
            if (!confirmed() || !CameraController.controlsActive() || !CameraController.planning()) {
                shown = false;
                snapshotFacing = null;
                cells = List.of();
                return;
            }
        }
        if (!CameraController.planning()) {
            shown = false;
            snapshotFacing = null;
            lastTarget = null;
            cursorState = null;
            invalidBelt = false;
            overflow = false;
            cells = follow(mc);
            return;
        }
        if (turned() || timedOut()) running = false;
        var facing = CameraController.projectionReady() ? mc.player.getDirection() : null;
        if (snapshotFacing != facing || snapshotLayer != CameraController.layer()) shown = false;
        snapshotFacing = facing;
        snapshotLayer = CameraController.layer();
        var path = confirmed() ? locked : trace(endpoint());
        int available = mc.player.hasInfiniteMaterials() ? Integer.MAX_VALUE : mc.player.getMainHandItem().getCount();
        var snapshot = new ArrayList<Cell>(path.size());
        var supports = new HashMap<BlockPos, BlockState>();
        var eye = mc.player.getEyePosition();
        boolean beltPlan = belt();
        // 单点保留点击时的完整带型。第二个点开始，统一由整条路线决定朝向和坡度。
        var singleState = anchors.isEmpty() ? cursorState : pinnedState;
        Cell next = null;
        int remaining = 0, last = -1;
        for (int i = 0; i < path.size(); i++) {
            var pos = path.get(i);
            var state = confirmed() ? blueprint.get(i).state() : path.size() == 1
                    ? (singleState != null ? singleState : PlanPlacement.preview(pos, null, null))
                    : PlanPlacement.preview(pos, axis(pos, path.get(i == 0 ? 1 : i - 1)),
                            belt() && !invalidBelt && !overflow ? BeltRoute.output(path, i) : null);
            if (!confirmed() && beltPlan && !invalidBelt && !overflow && path.size() > 1) {
                state = state.setValue(TransportBlock.SLOPE, BeltRoute.slope(path, i));
            }
            var status = invalidBelt ? Status.BLOCKED : PlanPlacement.status(pos, state, supports);
            if (pos.equals(PlacementAck.position())) status = Status.PENDING;
            else if (status != Status.BUILT && attempted.contains(pos)) status = Status.BLOCKED;
            else if ((status == Status.READY || status == Status.SUPPORT_NEEDED) && available-- <= 0) {
                status = Status.MISSING;
            }
            if (status == Status.READY || status == Status.SUPPORT_NEEDED || status == Status.PENDING) {
                supports.put(pos, state);
            }
            var cell = new Cell(pos, state, status);
            snapshot.add(cell);
            if (status != Status.BUILT) {
                remaining++;
                last = i;
            }
            // 物料仍按路径分配。传送带优先铺远格，避免近格挡住后续交互射线。
            next = Cell.choose(next, cell, eye, beltPlan);
        }
        // 下坡通常由低处反向搭建。只把已有预算的虚影作为预测支撑，实际施工仍逐格重新验射线。
        if (beltPlan && !invalidBelt && !overflow && !supports.isEmpty()) {
            for (int i = snapshot.size() - 1; i >= 0; i--) {
                var cell = snapshot.get(i);
                if (cell.status() != Status.BLOCKED || attempted.contains(cell.pos())) continue;
                if (PlanPlacement.status(cell.pos(), cell.state(), supports) != Status.SUPPORT_NEEDED) continue;
                var status = available-- > 0 ? Status.SUPPORT_NEEDED : Status.MISSING;
                if (status == Status.SUPPORT_NEEDED) supports.put(cell.pos(), cell.state());
                snapshot.set(i, new Cell(cell.pos(), cell.state(), status));
            }
        }
        // 只补本轮近格挡住的最后一格，不抢先消耗材料，也不重试被拒的格子。
        Set<BlockPos> siblings = null;
        if (running && confirmed() && !beltPlan && next == null && remaining == 1 && available > 0
                && !PlacementAck.pending() && !attempted.isEmpty()) {
            var cell = snapshot.get(last);
            if (cell.status == Status.BLOCKED && blueprint.get(last).status == Status.READY && !attempted.contains(cell.pos)
                    && PlanPlacement.visibleCorner(cell.pos, cell.state, attempted)) {
                siblings = attempted;
                next = new Cell(cell.pos, cell.state, Status.READY);
                snapshot.set(last, next);
            }
        }
        // Several ticks can run between frames. ACK and inventory changes do not move the displayed design.
        if (!confirmed() && shown && !sameDesign(snapshot)) shown = false;
        cells = List.copyOf(snapshot);
        if (!confirmed() || PlacementAck.pending()) return;
        if (remaining == 0) {
            clear();
        } else if (next == null) {
            running = false;
        } else if (running && cooldown == 0 && !mc.player.isUsingItem() && !mc.options.keyUse.isDown()) {
            // 每次确认对每个坐标最多发送一次交互，服务器拒绝后等待手动重试。
            attempted.add(next.pos());
            cooldown = 4;
            PlanPlacement.place(next.pos(), next.state(), siblings);
        }
    }

    private static boolean sameDesign(List<Cell> snapshot) {
        if (cells.size() != snapshot.size()) return false;
        for (int i = 0; i < cells.size(); i++) {
            var previous = cells.get(i);
            var current = snapshot.get(i);
            if (!previous.pos().equals(current.pos()) || previous.state() != current.state()) return false;
        }
        return true;
    }

    private static Direction.Axis axis(BlockPos pos, BlockPos other) {
        if (pos.getY() != other.getY()) return Direction.Axis.Y;
        return pos.getX() != other.getX() ? Direction.Axis.X : Direction.Axis.Z;
    }

    private static List<Cell> follow(Minecraft mc) {
        if (!CameraController.projectionReady() || !(mc.hitResult instanceof BlockHitResult hit)
                || hit.getType() != HitResult.Type.BLOCK) return List.of();
        var stack = mc.player.getMainHandItem();
        var item = (BlockItem) stack.getItem();
        var context = new BlockPlaceContext(mc.player, InteractionHand.MAIN_HAND, stack, hit);
        if (!context.canPlace()) return List.of();
        var adjusted = item.updatePlacementContext(context);
        if (adjusted == null) return List.of();
        var pos = adjusted.getClickedPos().immutable();
        var state = item.getBlock().getStateForPlacement(adjusted);
        if (state == null) {
            var blocked = item.getBlock() instanceof TransportBlock.Horizontal track
                    ? track.previewPlacement(adjusted) : item.getBlock().defaultBlockState();
            return List.of(new Cell(pos, blocked, Status.BLOCKED));
        }
        boolean valid = mc.level.getWorldBorder().isWithinBounds(pos) && state.canSurvive(mc.level, pos)
                && mc.level.isUnobstructed(state, pos, net.minecraft.world.phys.shapes.CollisionContext.of(mc.player));
        return List.of(new Cell(pos, state, valid ? Status.READY : Status.BLOCKED));
    }
}
