package io.github.tki_sor.veilmatics.client;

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

/** 只在客户端 tick 更新。渲染和 HUD 共用最近一次的不可变快照。 */
public final class WorkshopPlan {
    public enum Status { READY, SUPPORT_NEEDED, BLOCKED, FAR, MISSING, PENDING, BUILT }
    public record Cell(BlockPos pos, BlockState state, Status status) {}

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
    private static boolean running;
    private static int cooldown;

    private WorkshopPlan() {}

    public static List<Cell> preview() { return cells; }
    public static int anchorCount() { return anchors.size(); }
    public static int spacing() { return spacing; }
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

    public static void clear() {
        anchors.clear();
        axes.clear();
        unlock();
        cells = List.of();
        overflow = false;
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
        var target = WorkshopPicking.target();
        return target != null && target.getY() == CameraController.layer() ? target : null;
    }

    public static void addAnchor() {
        if (!editing() || anchors.size() >= BuildRoute.MAX_CELLS) return;
        WorkshopPicking.update(Minecraft.getInstance());
        var pos = cursor();
        if (pos == null || !anchors.isEmpty() && anchors.getLast().equals(pos)) return;
        if (!anchors.isEmpty()) axes.add(xFirst);
        anchors.add(pos.immutable());
        shown = false;
    }

    public static void toggleAxis() {
        if (!editing()) return;
        xFirst = !xFirst;
        shown = false;
    }

    public static void adjustSpacing(int delta) {
        if (!editing()) return;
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
        var route = BuildRoute.trace(points, axes, xFirst, spacing);
        overflow = route.overflow();
        return route.cells();
    }

    public static void confirm() {
        var mc = Minecraft.getInstance();
        if (!sync(mc) || !CameraController.planning() || running || anchors.isEmpty()
                || !shown || mc.gui.hud.isHidden() || mc.isPaused() || !CameraController.projectionReady() || snapshotLayer != CameraController.layer()
                || snapshotFacing != mc.player.getDirection() || turned() || PlacementAck.pending()) return;
        if (!confirmed()) {
            WorkshopPicking.update(mc);
            var end = cursor();
            if (end == null) return;
            var path = trace(end);
            if (overflow || path.isEmpty() || !path.equals(cells.stream().map(Cell::pos).toList())) return;
            locked = path;
            blueprint = cells;
            if (cells.getFirst().state().hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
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
            cells = follow(mc);
            return;
        }
        if (turned() || timedOut()) running = false;
        var facing = CameraController.projectionReady() ? mc.player.getDirection() : null;
        if (snapshotFacing != facing || snapshotLayer != CameraController.layer()) shown = false;
        snapshotFacing = facing;
        snapshotLayer = CameraController.layer();
        var path = confirmed() ? locked : trace(cursor());
        int available = mc.player.hasInfiniteMaterials() ? Integer.MAX_VALUE : mc.player.getMainHandItem().getCount();
        var snapshot = new ArrayList<Cell>(path.size());
        var supports = new HashMap<BlockPos, BlockState>();
        Cell next = null;
        boolean complete = true;
        for (int i = 0; i < path.size(); i++) {
            var pos = path.get(i);
            var state = confirmed() ? blueprint.get(i).state() : path.size() == 1 ? PlanPlacement.preview(pos)
                    : PlanPlacement.preview(pos, axis(pos, path.get(i == 0 ? 1 : i - 1)));
            var status = PlanPlacement.status(pos, state, supports);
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
            if (status != Status.BUILT) complete = false;
            if (next == null && status == Status.READY) next = cell;
        }
        // Several ticks can run between frames. ACK and inventory changes do not move the displayed design.
        if (!confirmed() && shown && !sameDesign(snapshot)) shown = false;
        cells = List.copyOf(snapshot);
        if (!confirmed() || PlacementAck.pending()) return;
        if (complete) {
            clear();
        } else if (next == null) {
            running = false;
        } else if (running && cooldown == 0 && !mc.player.isUsingItem() && !mc.options.keyUse.isDown()) {
            // 每次确认对每个坐标最多发送一次交互，服务器拒绝后等待手动重试。
            attempted.add(next.pos());
            cooldown = 4;
            PlanPlacement.place(next.pos(), next.state());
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
        if (state == null) return List.of(new Cell(pos, item.getBlock().defaultBlockState(), Status.BLOCKED));
        boolean valid = mc.level.getWorldBorder().isWithinBounds(pos) && state.canSurvive(mc.level, pos)
                && mc.level.isUnobstructed(state, pos, net.minecraft.world.phys.shapes.CollisionContext.of(mc.player));
        return List.of(new Cell(pos, state, valid ? Status.READY : Status.BLOCKED));
    }
}
