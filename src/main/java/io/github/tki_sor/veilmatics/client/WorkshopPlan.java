package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.BeltLayout.Issue;
import io.github.tki_sor.veilmatics.server.BeltLayout.Fault;
import io.github.tki_sor.veilmatics.server.WorksCrateBlock;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.AmethystCollectorBlock;
import io.github.tki_sor.veilmatics.server.PowerCableBlock;
import io.github.tki_sor.veilmatics.server.RailSleeper;
import io.github.tki_sor.veilmatics.server.KitOrder;
import io.github.tki_sor.veilmatics.server.SiteCaseItem;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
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
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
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
    // A rejected prediction never contributes to the receipt. Retrying
    // the same locked plan must not count a coordinate twice.
    private static final Set<BlockPos> acknowledged = new HashSet<>();
    private static BlockPos sent;
    private static Component receipt;
    private static long signedAt;
    private static List<BlockPos> locked = List.of();
    private static List<Cell> blueprint = List.of();
    private static Direction reference;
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
    private static Issue beltShape = Issue.CLEAR;
    private static PipeTrail pipeTrail;
    private static GaugeLine.Mark grade = GaugeLine.Mark.OK;
    private static RailSketch track;
    private static PipeTrail.Conflict pipeFault = PipeTrail.Conflict.NONE;
    private static int pipeCrossings;
    private static PipeSketch.Quote pipeQuote;
    private static BlockPos lastTarget;
    private static final HashMap<Integer,BeltArch> arches = new HashMap<>();
    private static BeltArch proposal;
    private static BeltTip tip;
    private static BeltTip.Pull pull;
    private static boolean latched;
    private static BlockState cursorState;
    private static BlockState pinnedState;
    private static MountSeat cursorSeat;
    private static MountSeat pinnedSeat;
    private static boolean running;
    private static int cooldown;

    private WorkshopPlan() {}

    public static List<Cell> preview() { return cells; }
    public static int anchorCount() { return anchors.size(); }
    static boolean belt() {
        return material.getItem() instanceof BlockItem item && item.getBlock() == ContentRegistry.BELT.get();
    }

    static boolean loom() { return LoomDraft.held(material); }
    private static boolean lineTool() { return belt() || loom() || RailSketch.accepts(material); }
    static RailSketch track() { return track; }
    static boolean invalidTrack() { return track != null && track.invalid(); }

    /// These assemblies lock to a host instead of following the cursor. Once the
    /// quote is up, the empty cell under the pointer is not an interaction.
    static boolean fittingHost() {
        return CameraController.planning() && !ModulePlanner.active()
                && (RollDraft.active() || CanopyDraft.active() || BeltTurnDraft.active());
    }

    public static boolean fixedSpacing() {
        if (RunwayDraft.active() || CanopyDraft.active() || RollDraft.active()) return true;
        if (!(material.getItem() instanceof BlockItem item)) return false;
        var block = item.getBlock();
        return loom() || RailSketch.accepts(block) || block == ContentRegistry.BELT.get() || block == ContentRegistry.POWER_CABLE.get()
                || block == ContentRegistry.FLUID_PIPE.get() || PlanPlacement.verticalTransport(block);
    }

    static boolean invalidPipe() { return pipeFault != PipeTrail.Conflict.NONE; }
    static PipeTrail.Conflict pipeFault() { return pipeFault; }
    static int pipeCrossings() { return pipeCrossings; }
    static PipeReserve pipeReserve() { return pipeQuote == null ? PipeReserve.NONE : pipeQuote.reserve(); }
    static int pipeArms(BlockPos pos) { return pipeTrail == null ? 0 : pipeTrail.arms(pos); }
    public static boolean invalidBelt() { return beltShape.index() >= 0 || belt() && BeltDrawing.issue().index() >= 0; }
    public static int spacing() { return fixedSpacing() ? 1 : spacing; }
    public static boolean xFirst() {
        int span = lineTool() ? bendSpan() : -1;
        return span >= 0 && span < axes.size() ? axes.get(span) : xFirst;
    }

    /// The last pinned span remains editable when the pointer visits the dock.
    /// Flipping the delivery direction does not move the editable anchor.
    private static int bendSpan() {
        if (anchors.isEmpty() || cells.size() < 2) return -1;
        var end = BeltDrawing.backwards() ? cells.getFirst().pos() : cells.getLast().pos();
        if (loom()) {
            int span = anchors.size()-1;
            if (span > 0 && anchors.getLast().equals(end)) span--;
            var start = anchors.get(span);
            if (start.getY() != end.getY() && (start.getX() != end.getX() || start.getZ() != end.getZ()))
                return span;
        }
        return BeltTip.bend(anchors, end);
    }

    private static BlockPos drawnEnd(List<Cell> path) {
        return (BeltDrawing.backwards() ? path.getFirst() : path.getLast()).pos();
    }

    static boolean raised() {
        return !confirmed() && !arches.isEmpty() && !cells.isEmpty() && !anchors.isEmpty()
                && arches.containsKey(anchors.size()-1) && anchors.getLast().equals(drawnEnd(cells));
    }

    static boolean bridgeKey() {
        return !confirmed() && CameraController.planning() && (proposal != null || raised());
    }

    /// R has no bend to flip on a straight. If an existing cross-line
    /// would be touched, offer a reversible *drawing* instead of guessing.
    private static BeltArch suggestion(ClientLevel level, List<Cell> path, Issue issue) {
        if (issue.reason() != Fault.CROSSING || path.size() < 5 || overflow || anchors.isEmpty()
                || confirmed() || !CameraController.planning()) return null;
        var end = drawnEnd(path);
        int index = anchors.size() - 1;
        if (end.equals(anchors.getLast())) index--;
        if (index < 0 || index + 1 >= BuildRoute.MAX_CELLS || arches.containsKey(index + 1)) return null;
        var start = anchors.get(index);
        var crossing = path.get(issue.index()).pos();
        if (start.distManhattan(crossing) + crossing.distManhattan(end) != start.distManhattan(end)) return null;
        return BeltArch.over(level, start, end);
    }

    private static void bridge() {
        var arch = proposal;
        if (raised()) arches.remove(anchors.size()-1);
        else {
            if (arch == null || cells.isEmpty() || !arch.end().equals(drawnEnd(cells))) return;
            // Never apply a suggestion to a cell entered between render and key event.
            if (!latched && !arch.end().equals(endpoint())) return;
            if (!arch.end().equals(anchors.getLast())) {
                if (!arch.start().equals(anchors.getLast())) return;
                anchors.add(arch.end().immutable());
                axes.add(xFirst);
            }
            arches.put(anchors.size()-1, arch);
        }
        pull = null;
        proposal = null;
        tip = null;
        lastTarget = anchors.getLast();
        latched = true;
        shown = false;
    }

    static boolean riser() {
        if (!loom()) return false;
        int span = bendSpan();
        return span >= 0 && anchors.get(span).getY() != cells.getLast().pos().getY();
    }

    static boolean singleLine() {
        var sketch = LoomDraft.sketch();
        return loom() && sketch != null && sketch.path().size() == 1;
    }

    static boolean canBend() { return bendSpan() >= 0; }
    static boolean latched() { return latched; }

    /// The dock's padlock fixes the last pin, not any intervening cells
    /// crossed while reaching the button. G resumes drawing explicitly.
    static void latch() {
        pull = null;
        if (BeltTurnDraft.active() || !editing() || !lineTool() || anchors.isEmpty()) return;
        latched = !latched;
        lastTarget = anchors.getLast();
        tip = null;
        shown = false;
    }
    public static boolean overflow() { return overflow; }
    public static boolean running() { return running; }
    public static boolean confirmed() { return !locked.isEmpty(); }

    /// 取消路线不会撤回已经发出的交互，新路线有固定点后也要等这次回执。
    public static boolean waiting() { return !anchors.isEmpty() && PlacementAck.pending(); }
    public static boolean timedOut() { return waiting() && PlacementAck.timedOut(); }

    /// 同槽缺料时先保留锁定路线；此时解锁会让下一次同步把空手认作换料。
    static boolean awaitingRefill() {
        var player = Minecraft.getInstance().player;
        return confirmed() && player != null && player.getInventory().getSelectedSlot() == slot
                && player.getMainHandItem().isEmpty() && !waiting();
    }

    /// Only a confirmed route can request an exact number of replacement
    /// parts. Other routes and other materials remain under manual control.
    static int trayAmount() {
        if (!awaitingRefill() || running || turned() || beltShape.index() >= 0 || invalidPipe() || overflow
                || material.isEmpty() || SiteCaseItem.token(material) < 0) return 0;
        var mc = Minecraft.getInstance();
        if (world != mc.level || mc.player.isSpectator() || mc.player.hasInfiniteMaterials()
                || mc.isPaused() || !CameraController.controlsActive() || !CameraController.planning()) return 0;
        int wanted = count(Status.MISSING);
        if (wanted <= 0) return 0;
        int packed = SiteCaseItem.packed(mc.player.getInventory(), material.getItem());
        return Math.min(material.getMaxStackSize(), Math.min(packed, wanted));
    }

    static net.minecraft.network.chat.Component trayHint() {
        return WorkshopDock.label("tip.tray", trayAmount(), material.getHoverName());
    }

    private static boolean sameMaterialRefill(Inventory inventory, int target) {
        if (!confirmed() || running || target == slot || !inventory.getItem(slot).isEmpty()) return false;
        var mc = Minecraft.getInstance();
        if (world != mc.level || !CameraController.controlsActive() || !CameraController.planning()
                || !CameraController.projectionReady() || mc.isPaused() || mc.gui.hud.isHidden()
                || mc.player.isSpectator() || inventory != mc.player.getInventory() || PlacementAck.pending()
                || target < 0 || target >= mc.options.keyHotbarSlots.length) return false;
        var next = inventory.getItem(target);
        return !next.isEmpty() && ItemStack.isSameItemSameComponents(material, next);
    }

    /// 仅在一次明确的快捷栏操作前记录来源，不能从一帧结束时的槽位猜测换料路径。
    public static int refillSource(Inventory inventory, int target) {
        return inventory.getSelectedSlot() == slot && sameMaterialRefill(inventory, target) ? slot : -1;
    }

    /// 保留锁定图和轴向；重新展示新余量并由玩家确认后才能继续。
    public static void finishRefill(Inventory inventory, int source, int target) {
        if (source < 0 || source != slot || inventory.getSelectedSlot() != target
                || !sameMaterialRefill(inventory, target)) return;
        slot = target;
        pause();
    }

    static Direction reference() { return reference; }

    public static boolean turned() {
        var player = Minecraft.getInstance().player;
        return lockedFacing != null && player != null && PlanPlacement.direction(player) != lockedFacing;
    }

    public static void markShown() {
        if (snapshotFacing != null && (!anchors.isEmpty() || belt() && BeltDrawing.single()) && CameraController.planning()
                && CameraController.projectionReady() && snapshotLayer == CameraController.layer()) {
            shown = true;
            LoomDraft.markShown();
            RunwayDraft.markShown();
            CanopyDraft.markShown();
            RollDraft.markShown();
            BeltTurnDraft.markShown();
        }
    }

    public static int count(Status status) {
        int count = 0;
        for (Cell cell : cells) if (cell.status() == status) count++;
        return count;
    }

    static void pause() {
        pull = null;
        running = false;
        shown = false;
        snapshotFacing = null;
        cells = List.of();
    }

    public static void clear() {
        LoomDraft.cancel();
        RunwayDraft.cancel();
        CanopyDraft.cancel();
        RollDraft.cancel();
        BeltTurnDraft.cancel();
        pull = null;
        BeltDrawing.clear();
        latched = false;
        tip = null;
        arches.clear();
        proposal = null;
        anchors.clear();
        reference = null;
        axes.clear();
        unlock();
        cells = List.of();
        overflow = false;
        beltShape = Issue.CLEAR;
        pipeTrail = null;
        grade = GaugeLine.Mark.OK;
        track = null;
        pipeFault = PipeTrail.Conflict.NONE;
        pipeCrossings = 0;
        pipeQuote = null;
        lastTarget = null;
        cursorState = pinnedState = null;
        cursorSeat = pinnedSeat = null;
    }

    private static void unlock() {
        BeltDrawing.unlock();
        running = false;
        shown = false;
        locked = List.of();
        blueprint = List.of();
        lockedFacing = null;
        snapshotFacing = null;
        attempted.clear();
        acknowledged.clear();
        sent = null;
    }

    /// Batch replies reach here only after a committed server transaction.
    static void completed(int newlyBuilt) {
        clear();
        if (newlyBuilt > 0) sign(WorkshopDock.label("done", newlyBuilt));
    }

    static void sign(Component text) {
        var level = Minecraft.getInstance().level;
        if (level == null || world != level || !CameraController.planning() || ModulePlanner.active()) return;
        signedAt = level.getGameTime();
        receipt = text;
    }

    static Component receipt() {
        if (receipt != null && (world == null || world != Minecraft.getInstance().level
                || world.getGameTime()-signedAt >= 46 || !CameraController.planning() || ModulePlanner.active()))
            receipt = null;
        return receipt;
    }

    public static void reset() {
        clear();
        receipt = null;
        BeltDrawing.leave();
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
        // A committed batch can empty this slot before the signed reply.
        // Keep only that pending draft alive; its timeout is still ticked.
        boolean signing = selected == slot && held.isEmpty() && (WorkshopDock.submitted() || LoomDraft.submitted());
        if (selected != slot || !(signing || held.isEmpty() && confirmed())
                && !ItemStack.isSameItemSameComponents(held, material)) {
            clear();
            slot = selected;
            material = held.copyWithCount(1);
        }
        if (!CameraController.controlsActive() || !CameraController.planning()) running = false;
        return CameraController.controlsActive() && (signing || held.getItem() instanceof BlockItem);
    }

    private static boolean editing() {
        return sync(Minecraft.getInstance()) && CameraController.planning() && !confirmed() && !LoomDraft.submitted();
    }

    private static BlockPos cursor() {
        if (!CameraController.projectionReady()) return null;
        if (CameraController.worldPointer()) {
            var target = loom() ? LoomDraft.planTarget(Minecraft.getInstance()) : WorkshopPicking.target();
            cursorState = null;
            cursorSeat = null;
            var mc = Minecraft.getInstance();
            if (material.getItem() instanceof BlockItem item && target != null
                    && mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                    && (item.getBlock() instanceof TransportBlock.Horizontal || aimedMount(mc, target, hit))) {
                var context = new BlockPlaceContext(mc.player, InteractionHand.MAIN_HAND, mc.player.getMainHandItem(), hit);
                var adjusted = item.updatePlacementContext(context);
                if (adjusted != null && target.equals(adjusted.getClickedPos())) {
                    cursorState = belt() ? BeltDrawing.single(mc.level, target)
                            : item.getBlock() instanceof TransportBlock.Horizontal track
                            ? track.previewPlacement(adjusted) : item.getBlock().getStateForPlacement(adjusted);
                }
            }
            lastTarget = target == null ? null : target.immutable();
        }
        /// 在面板上换层时，旧命中位置和安装面都不能借给新层。
        if (lastTarget != null && lastTarget.getY() != CameraController.layer()) {
            lastTarget = null;
            cursorState = null;
            cursorSeat = null;
        }
        return lastTarget;
    }

    private static boolean aimedMount(Minecraft mc, BlockPos target, BlockHitResult hit) {
        if (WorkshopPicking.drivePart(material, hit.getDirection(), PlanPlacement.direction(mc.player)))
            return target.equals(hit.getBlockPos().relative(hit.getDirection()));
        boolean vessel = WorksCrateBlock.accepts(material) || PlanPlacement.emptyCauldron(material);
        boolean bracket = PlanPlacement.anchorPart(material);
        if (!material.is(ContentRegistry.AMETHYST_COLLECTOR_ITEM.get()) && !vessel && !bracket) return false;
        var face = hit.getDirection();
        if (!WorkshopPicking.reachable() || !target.equals(hit.getBlockPos().relative(face))
                || !WorkshopPicking.loaded(mc.level, hit.getBlockPos()))
            return false;
        var base = mc.level.getBlockState(hit.getBlockPos());
        if (vessel || bracket) {
            if (bracket ? !PlanPlacement.frameMount(mc.level,hit.getBlockPos(),base,material,face) : !PlanPlacement.vesselMount(base, material, face))
                return false;
            cursorSeat = new MountSeat(base.getBlock(), face, ((BlockItem) material.getItem()).getBlock(),
                    hit.getLocation());
            return true;
        }
        return face != Direction.DOWN && AmethystCollectorBlock.mountFace(base) == face;
    }

    /// 记住玩家选中的支点，不用桶盖或支架的朝向猜测支点在哪一边。
    record MountSeat(Block support, Direction face, Block part, Vec3 point) {
        boolean accepts(BlockState base, ItemStack held) {
            if (!(held.getItem() instanceof BlockItem item) || item.getBlock() != part) return false;
            if (PlanPlacement.anchorPart(held))
                return base.is(support) && PlanPlacement.frameMount(base, held, face);
            return (face == Direction.UP || base.is(support)) && PlanPlacement.vesselMount(base, held, face);
        }
    }

    static MountSeat mountSeat(BlockPos pos) {
        var seat = anchors.isEmpty() ? cursorSeat : pinnedSeat;
        if (seat == null || !aimedSingle(pos, seat.part())) return null;
        return seat.face() != Direction.UP && anchors.size() > 1 ? null : seat;
    }

    /// 桶锅、侧装采收器和弯头接合只认明确瞄准的单格。
    static boolean aimedSingle(BlockPos pos, Block block) {
        var picked = anchors.isEmpty() ? cursorState : pinnedState;
        if (picked == null || !picked.is(block) || !pos.equals(anchors.isEmpty() ? lastTarget : anchors.getFirst()))
            return false;
        if (block == ContentRegistry.AMETHYST_COLLECTOR.get()
                && picked.getValue(AmethystCollectorBlock.INTAKE) == Direction.DOWN) return true;
        return confirmed() ? locked.size() == 1
                : anchors.size() <= 1 && (!CameraController.worldPointer() || pos.equals(lastTarget));
    }

    /// Camera input never counts as extending a track. Grabbing the mouse
    /// may warp it to the window centre and then back in the same game tick.
    static void holdTip() {
        if (!lineTool() || anchors.isEmpty() || confirmed() || !CameraController.planning()) return;
        var end = lastTarget != null ? lastTarget : anchors.getLast();
        if (end.getY() == CameraController.layer()) {
            tip = new BeltTip(end, CameraController.cursorX(), CameraController.cursorY());
        }
    }

    /// Returning from a walk is not a new pin. A player may have crossed
    /// the bridge on a different floor. Resume on the editing plane and
    /// take a fresh pointer origin without ever granting a stale use hit.
    static int resumeLayer(int feet) {
        if (!lineTool() || anchors.isEmpty() || world != Minecraft.getInstance().level) return feet;
        var end = tip != null ? tip.end() : anchors.getLast();
        lastTarget = end;
        tip = new BeltTip(end, CameraController.cursorX(), CameraController.cursorY());
        return end.getY();
    }

    private static BlockPos endpoint() {
        if (latched && lineTool() && !anchors.isEmpty()) return anchors.getLast();
        if (tip != null) {
            if (!anchors.isEmpty() && tip.holds(CameraController.layer(),
                    CameraController.cursorX(), CameraController.cursorY(), CameraController.orbiting())) {
                if (CameraController.orbiting() || CameraController.worldPointer()) return tip.end();
            }
            tip = null;
        }
        // A trip to the dock may cross unrelated world cells. Only the
        // pinned points belong to the design confirmed from a dock button.
        if (!CameraController.worldPointer() && !anchors.isEmpty()) return anchors.getLast();
        var end = cursor();
        if (lineTool() && end != null) holdTip();
        return end;
    }

    /// 单点落锚后保留已选的安装方向，不保留点击权限。
    private static BlockState firstAnchorState(BlockPos pos) {
        if (belt()) return BeltDrawing.single(Minecraft.getInstance().level, pos);
        if (!PlanPlacement.inlinePart(material)
                && !material.is(ContentRegistry.STOCK_SENSOR_ITEM.get())
                && !material.is(ContentRegistry.TALLY_COUNTER_ITEM.get())
                && !io.github.tki_sor.veilmatics.server.StockGateBlock.attaches(material)
                && !material.is(ContentRegistry.HEAT_BRIDGE_ITEM.get())
                && !material.is(Items.CRAFTER)) return cursorState;
        var held = Minecraft.getInstance().player.getMainHandItem();
        if (cells.size() != 1 || !pos.equals(WorkshopPicking.target())
                || !ItemStack.isSameItemSameComponents(held, material)
                || !(held.getItem() instanceof BlockItem item)) return null;
        var cell = cells.getFirst();
        if (!cell.pos().equals(pos) || !cell.state().is(item.getBlock())) return null;
        return cell.status() == Status.READY || cell.status() == Status.BUILT ? cell.state() : null;
    }

    /// A click remains the ordinary pin gesture. Only a drag across
    /// cells adds an end point on release; payment still requires Confirm.
    public static void beginPin(int button) {
        if (BeltTurnDraft.active()) return;
        addAnchor();
        if (anchors.isEmpty() || !lineTool() || !CameraController.worldPointer()
                || !CameraController.projectionReady() || !CameraController.planning() || confirmed()
                || !anchors.getLast().equals(lastTarget) || anchors.size() >= BuildRoute.MAX_CELLS) return;
        pull = new BeltTip.Pull(button, anchors.getLast(), CameraController.cursorX(), CameraController.cursorY());
    }

    public static void endPin(int button) {
        var stroke = pull;
        if (stroke == null || stroke.button() != button) return;
        pull = null;
        var mc = Minecraft.getInstance();
        if (!CameraController.worldPointer() || !CameraController.projectionReady()
                || ModulePlanner.active() || !editing() || !lineTool() || anchors.isEmpty()
                || !stroke.start().equals(anchors.getLast())) return;
        // A quick press/move/release can all arrive before the next tick.
        WorkshopPicking.update(mc);
        var end = cursor();
        if (end == null || !stroke.closes(end, CameraController.cursorX(), CameraController.cursorY())) return;
        if (!end.equals(stroke.start())) addAnchor();
        if (!anchors.isEmpty() && end.equals(anchors.getLast())) latch();
    }

    /// Crossing a HUD control or starting a camera gesture releases the
    /// pointer capture without adding any unseen belt segment.
    public static void abortPin() { pull = null; }

    public static boolean draggingBelt() { return pull != null; }

    public static void addAnchor() {
        if (BeltTurnDraft.active()) return;
        var stroke = pull;
        pull = null;
        if (!editing() || anchors.size() >= BuildRoute.MAX_CELLS) return;
        latched = false;
        tip = null;
        if (CameraController.worldPointer()) WorkshopPicking.update(Minecraft.getInstance());
        var pos = cursor();
        if (pos == null) return;
        if (RollDraft.active()) {
            if (RollDraft.start(Minecraft.getInstance().level, pos)) {
                anchors.set(0, pos.immutable());
                shown = false;
            }
            return;
        }
        if (CanopyDraft.active()) {
            CanopyDraft.edit(pos);
            shown = false;
            return;
        }
        if (RunwayDraft.active()) {
            RunwayDraft.latch(pos);
            shown = false;
            return;
        }
        var mc = Minecraft.getInstance();
        if (anchors.isEmpty() && (RunwayDraft.start(mc.level, pos) || CanopyDraft.start(mc.level, pos)
                || RollDraft.start(mc.level, pos))) {
            reference = PlanPlacement.direction(mc.player);
            anchors.add(pos.immutable());
            shown = false;
            return;
        }
        // G sets an explicit corner, not the end of the mouse gesture.
        // Keep steering the next span with the wheel until the same button
        // comes up, even if the next anchor is on a different deck.
        if (stroke != null && lineTool() && !anchors.isEmpty() && stroke.start().equals(anchors.getLast())
                && CameraController.worldPointer())
            pull = stroke.bend(pos, CameraController.cursorX(), CameraController.cursorY());
        if (!anchors.isEmpty() && anchors.getLast().equals(pos)) return;
        if (!anchors.isEmpty()) axes.add(xFirst);
        else {
            reference = PlanPlacement.direction(Minecraft.getInstance().player);
            if (loom()) LoomDraft.pin();
            pinnedState = firstAnchorState(pos);
            pinnedSeat = cursorSeat;
        }
        anchors.add(pos.immutable());
        holdTip();
        shown = false;
    }

    public static void toggleAxis() {
        if (RunwayDraft.active() || BeltTurnDraft.active()) return;
        if (!sync(Minecraft.getInstance()) || confirmed()) return;
        if (loom() && LoomDraft.rotateSingle()) { shown = false; return; }
        if (RollDraft.active()) { RollDraft.shift(); shown = false; return; }
        if (CanopyDraft.active()) { CanopyDraft.axis(); shown = false; return; }
        if (belt() && bridgeKey()) {
            bridge();
            return;
        }
        if (belt() && BeltDrawing.single()) {
            BeltDrawing.rotate();
            if (!anchors.isEmpty()) pinnedState = BeltDrawing.single(Minecraft.getInstance().level, anchors.getFirst());
        } else if (CameraController.planning()) {
            int span = lineTool() ? bendSpan() : axes.size();
            if (span < 0) return;
            if (span < axes.size()) axes.set(span, !axes.get(span));
            else xFirst = !xFirst;
        }
        shown = false;
    }

    /// A single live belt under the pointer may start a separate maintenance
    /// preview. Pinned paths, even ones over old belts, always remain builds.
    static boolean turnCandidate() {
        if (!CameraController.planning() || !belt() || !anchors.isEmpty() || cells.size() != 1
                || BeltDrawing.manual() || PlacementAck.pending() || ModulePlanner.active()) return false;
        var level = Minecraft.getInstance().level;
        var at = cells.getFirst().pos();
        return level != null && WorkshopPicking.loaded(level, at)
                && level.getBlockState(at).is(ContentRegistry.BELT.get());
    }

    public static void reverseBelt() {
        if (!editing() || !belt()) return;
        if (BeltTurnDraft.submitted()) return;
        if (BeltTurnDraft.active()) { clear(); return; }
        if (turnCandidate()) {
            var mc = Minecraft.getInstance();
            if (!shown || !CameraController.projectionReady() || mc.gui.hud.isHidden()
                    || mc.isPaused() || snapshotLayer != CameraController.layer()) return;
            if (CameraController.worldPointer()) WorkshopPicking.update(mc);
            var focus = cells.getFirst().pos();
            if (!focus.equals(cursor())) return;
            clear();
            anchors.add(focus.immutable());
            BeltTurnDraft.start(mc.level, focus);
            return;
        }
        if (cells.size() < 2) return;
        BeltDrawing.reverse();
        shown = false;
    }

    public static void adjustSpacing(int delta) {
        if (!editing()) return;
        if (loom()) { LoomDraft.shift(delta); shown = false; return; }
        if (CanopyDraft.active()) { CanopyDraft.resize(delta); shown = false; return; }
        if (fixedSpacing()) return;
        shown = false;
        spacing = Math.clamp(spacing + delta, 1, BuildRoute.MAX_SPACING);
    }

    public static void undo() {
        if (WorkshopDock.submitted()) return;
        if (RollDraft.active() || BeltTurnDraft.active()) { clear(); return; }
        if (CanopyDraft.active()) { CanopyDraft.undo(); shown = false; return; }
        if (RunwayDraft.active()) { RunwayDraft.undo(); shown = false; return; }
        pull = null;
        if (awaitingRefill()) return;
        latched = false;
        tip = null;
        shown = false;
        if (confirmed()) {
            unlock();
        } else if (!anchors.isEmpty()) {
            proposal = null;
            arches.remove(anchors.size()-1);
            anchors.removeLast();
            if (anchors.isEmpty()) {
                reference = null;
                pinnedState = null;
                pinnedSeat = null;
            }
            if (!axes.isEmpty()) axes.removeLast();
        }
    }

    private static List<BlockPos> trace(BlockPos end) {
        var points = new ArrayList<>(anchors);
        if (RailSketch.accepts(material)) {
            if (end != null && (points.isEmpty() || !points.getLast().equals(end))) points.add(end);
            var level = Minecraft.getInstance().level;
            var road = GaugeLine.plot(points, axes, xFirst, pos -> RailSketch.bed(level, pos));
            grade = road.issue();
            overflow = road.overflow();
            return road.points();
        }
        if (end != null) points.add(end);
        if (belt()) {
            var route = BeltArch.trace(points, axes, xFirst, arches);
            overflow = route.overflow();
            beltShape = route.issue(BeltDrawing.backwards());
            return BeltDrawing.backwards() ? route.cells().reversed() : route.cells();
        }
        if (loom() && !anchors.isEmpty()) {
            pipeTrail = null;
            var route = BuildRoute.conduit(points, axes, xFirst);
            overflow = route.overflow();
            beltShape = Issue.CLEAR;
            return route.cells();
        }
        pipeTrail = material.is(ContentRegistry.FLUID_PIPE_ITEM.get()) ? PipeTrail.trace(points, axes, xFirst) : null;
        var route = pipeTrail != null ? pipeTrail.route() : BuildRoute.trace(points, axes, xFirst, spacing());
        beltShape = Issue.CLEAR;
        overflow = route.overflow();
        return route.cells();
    }

    /// 平带或上坡高端可从侧面汇入已有平带，终点保留主线的真实出料方向。
    private static BlockState terminalBelt(ClientLevel level, Cell source, BlockPos pos, BlockState planned) {
        if (source.status != Status.BUILT && source.status != Status.READY) return planned;
        var slope = source.state.getValue(TransportBlock.SLOPE);
        var outlet = source.pos.relative(source.state.getValue(TransportBlock.FACING));
        if (slope == TransportBlock.Slope.UP) outlet = outlet.above();
        if (slope == TransportBlock.Slope.DOWN || !outlet.equals(pos)
                || !WorkshopPicking.loaded(level, pos) || !level.getWorldBorder().isWithinBounds(pos)) return planned;
        var receiver = level.getBlockState(pos);
        if (!receiver.is(ContentRegistry.BELT.get())
                || receiver.getValue(TransportBlock.SLOPE) != TransportBlock.Slope.FLAT) return planned;
        var exit = receiver.getValue(TransportBlock.FACING);
        return exit.getAxis() != planned.getValue(TransportBlock.FACING).getAxis()
                ? planned.setValue(TransportBlock.FACING, exit) : planned;
    }

    public static void confirm() {
        pull = null;
        var mc = Minecraft.getInstance();
        if (awaitingRefill()) {
            int amount = trayAmount();
            if (amount > 0 && shown && !mc.gui.hud.isHidden() && CameraController.projectionReady()
                    && snapshotLayer == CameraController.layer() && snapshotFacing == PlanPlacement.direction(mc.player)) {
                int expected = new KitOrder(material.getItem(), amount).button();
                ClientPacketDistributor.sendToServer(new SiteCaseItem.Pick(slot, -2, expected));
            }
            return;
        }
        if (!sync(mc) || !CameraController.planning() || running || invalidBelt()
                || anchors.isEmpty() && !(belt() && BeltDrawing.single())
                || !shown || mc.gui.hud.isHidden() || mc.isPaused() || !CameraController.projectionReady() || snapshotLayer != CameraController.layer()
                || snapshotFacing != PlanPlacement.direction(mc.player) || turned() || invalidPipe() || invalidTrack() || PlacementAck.pending()) return;
        if (LoomDraft.confirm(mc)) return;
        if (BeltTurnDraft.active()) { BeltTurnDraft.confirm(); return; }
        if (RollDraft.active()) { RollDraft.confirm(); return; }
        if (CanopyDraft.active()) { CanopyDraft.confirm(); return; }
        if (RunwayDraft.active()) {
            if (CameraController.worldPointer()) WorkshopPicking.update(mc);
            RunwayDraft.confirm(cursor());
            return;
        }
        if (!confirmed()) {
            if (CameraController.worldPointer()) WorkshopPicking.update(mc);
            var end = endpoint();
            if (end == null) return;
            var previous = pipeTrail;
            var path = trace(end);
            if (!java.util.Objects.equals(previous, pipeTrail)) {
                shown = false;
                return;
            }
            if (overflow || beltShape.index() >= 0 || path.isEmpty() || !path.equals(cells.stream().map(Cell::pos).toList())) return;
            if (belt()) {
                if (anchors.isEmpty()) {
                    reference = snapshotFacing;
                    pinnedState = cells.getFirst().state();
                    anchors.add(path.getFirst());
                }
                BeltDrawing.lock();
            }
            locked = path;
            blueprint = cells;
            if (!belt() && cells.getFirst().state().hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
                lockedFacing = snapshotFacing;
            }
        }
        pull = null;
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
            if (RunwayDraft.active() || CanopyDraft.active() || RollDraft.active() || BeltTurnDraft.active()) clear();
            pull = null;
            shown = false;
            snapshotFacing = null;
            lastTarget = null;
            cursorState = null;
            cursorSeat = null;
            beltShape = Issue.CLEAR;
            track = null;
            pipeFault = PipeTrail.Conflict.NONE;
            pipeCrossings = 0;
            pipeQuote = null;
            overflow = false;
            // A suspended order owns its own frozen route. Never interpret
            // the single tile under a walking player as that order.
            cells = confirmed() && belt() ? List.of() : follow(mc);
            if (belt()) cells = checkedBelt(mc, cells);
            return;
        }
        if (turned() || timedOut()) running = false;
        var facing = CameraController.projectionReady() ? PlanPlacement.direction(mc.player) : null;
        if (snapshotFacing != facing || snapshotLayer != CameraController.layer()) shown = false;
        snapshotFacing = facing;
        snapshotLayer = CameraController.layer();
        if (RunwayDraft.active() || CanopyDraft.active() || RollDraft.active() || BeltTurnDraft.active()) {
            var draft = BeltTurnDraft.active() ? BeltTurnDraft.tick(mc.level)
                    : RollDraft.active() ? RollDraft.tick(mc.level)
                    : CanopyDraft.active() ? CanopyDraft.tick(mc.level) : RunwayDraft.tick(mc.level, cursor());
            if (!cells.equals(draft)) shown = false;
            cells = draft;
            return;
        }
        if (!confirmed() && anchors.isEmpty()) {
            var inlay = sleeper(mc);
            if (inlay != null) {
                shown = running = false;
                pipeTrail = null;
                pipeFault = PipeTrail.Conflict.NONE;
                pipeCrossings = 0;
                pipeQuote = null;
                track = null;
                overflow = false;
                cells = inlay;
                return;
            }
        }
        var previous = pipeTrail;
        var path = confirmed() ? locked : trace(endpoint());
        if (!java.util.Objects.equals(previous, pipeTrail)) shown = false;
        if (!confirmed() && loom()) {
            var bundle = LoomDraft.trace(mc, path, material);
            if (bundle != null) {
                pipeFault = PipeTrail.Conflict.NONE;
                pipeQuote = null;
                pipeCrossings = 0;
                track = null;
                if (!cells.equals(bundle.cells())) shown = false;
                cells = bundle.cells();
                return;
            }
        }
        var pipes = pipeTrail == null ? null : new PipeSketch(mc.level, pipeTrail, anchors, blueprint, pipeQuote);
        pipeQuote = pipes == null ? null : pipes.quote();
        pipeFault = pipes == null ? PipeTrail.Conflict.NONE : pipes.conflict();
        pipeCrossings = pipes == null ? 0 : pipes.crossings();
        track = RailSketch.accepts(material) && (path.size() > 1 || grade.blocked())
                ? new RailSketch(mc.level, path, ((BlockItem) material.getItem()).getBlock(), grade, blueprint) : null;
        if (invalidPipe() || invalidTrack() && !PlacementAck.pending()) running = false;
        int available = mc.player.hasInfiniteMaterials() ? Integer.MAX_VALUE : mc.player.getMainHandItem().getCount();
        var snapshot = new ArrayList<Cell>(path.size());
        var supports = new HashMap<BlockPos, BlockState>();
        var eye = mc.player.getEyePosition();
        boolean beltPlan = belt();
        Set<BlockPos> cables = !confirmed() && material.is(ContentRegistry.POWER_CABLE_ITEM.get())
                ? Set.copyOf(path) : Set.of();
        // 单点保留点击时的完整带型。第二个点开始，统一由整条路线决定朝向和坡度。
        var singleState = anchors.isEmpty() ? cursorState : pinnedState;
        if (beltPlan && !confirmed() && path.size() == 1 && (singleState == null || anchors.isEmpty()))
            singleState = BeltDrawing.single(mc.level, path.getFirst());
        Cell next = null;
        int remaining = 0, last = -1, junction = -1;
        for (int i = 0; i < path.size(); i++) {
            var pos = path.get(i);
            var state = track != null ? track.piece(i) : pipes != null ? pipes.at(i) : confirmed() ? blueprint.get(i).state() : path.size() == 1
                    ? (singleState != null ? singleState : PlanPlacement.preview(pos, null, null))
                    : PlanPlacement.preview(pos, axis(pos, path.get(i == 0 ? 1 : i - 1)),
                            beltPlan && !overflow ? BeltRoute.output(path, i) : null);
            // A crown or clip can have no legal pose (e.g. the cursor is
            // still on the conveyor, or the rail was just dismantled).
            // Do not manufacture a direction, reuse the last ghost or send
            // a partial line. G may still target the supporting belt itself.
            if (state == null) {
                shown = running = false;
                cells = List.of();
                return;
            }
            if (!confirmed() && beltPlan && !overflow && path.size() > 1) {
                state = state.setValue(TransportBlock.SLOPE, BeltRoute.slope(path, i));
            }
            if (beltPlan && beltShape.index() < 0 && !overflow && i > 0 && i == path.size() - 1
                    && state.getValue(TransportBlock.SLOPE) == TransportBlock.Slope.FLAT) {
                var source = snapshot.getLast();
                if (!confirmed()) state = terminalBelt(mc.level, source, pos, state);
                /// 直铺的末格总沿用来向。锁定后的正交终点只认原接收带，不能补放。
                if (state.getValue(TransportBlock.FACING).getAxis()
                        != source.state.getValue(TransportBlock.FACING).getAxis()) junction = i;
            }
            if (!cables.isEmpty()) state = PowerCableBlock.connections(mc.level, pos, state, cables);
            var status = beltShape.index() == i || pipes != null && pipes.blocked(i)
                    || track != null && track.blocked(i) ? Status.BLOCKED
                    : PlanPlacement.status(pos, state, supports);
            if (pos.equals(PlacementAck.position())) status = Status.PENDING;
            else if (status != Status.BUILT && (i == junction || attempted.contains(pos))) status = Status.BLOCKED;
            else if ((status == Status.READY || status == Status.SUPPORT_NEEDED) && available-- <= 0) {
                status = Status.MISSING;
            }
            if (status == Status.READY || status == Status.SUPPORT_NEEDED || status == Status.PENDING) {
                supports.put(pos, state);
            }
            if (pos.equals(sent) && !PlacementAck.pending()) {
                if (status == Status.BUILT) acknowledged.add(pos);
                sent = null;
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
        // An elevated pipe can also grow backwards from a fitted stand or a terminal.
        if ((beltPlan || pipes != null && !invalidPipe()) && beltShape.index() < 0 && !overflow && !supports.isEmpty()) {
            for (int i = snapshot.size() - 1; i >= 0; i--) {
                var cell = snapshot.get(i);
                if (i == junction || cell.status() != Status.BLOCKED || attempted.contains(cell.pos())) continue;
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
        cells = beltPlan ? checkedBelt(mc, snapshot) : List.copyOf(snapshot);
        // A vanilla rail is predicted from yaw first, then bends when the server
        // acknowledges the placement. Do not cancel (or advance) on that transient shape.
        if (track != null && PlacementAck.pending()) return;
        if (invalidBelt() || invalidTrack()) {
            running = false;
            return;
        }
        if (!confirmed() || PlacementAck.pending()) return;
        if (remaining == 0) {
            if (beltPlan) BeltDrawing.completed();
            completed(acknowledged.size());
        } else if (next == null) {
            running = false;
        } else if (running && cooldown == 0 && !mc.player.isUsingItem() && !mc.options.keyUse.isDown()) {
            // 每次确认对每个坐标最多发送一次交互，服务器拒绝后等待手动重试。
            attempted.add(next.pos());
            cooldown = 4;
            PlanPlacement.place(next.pos(), next.state(), siblings);
            sent = PlacementAck.position();
        }
    }

    private static List<Cell> checkedBelt(Minecraft mc, List<Cell> snapshot) {
        var issue = BeltDrawing.inspect(mc.level, snapshot, beltShape);
        proposal = suggestion(mc.level, snapshot, issue);
        if (issue.index() < 0) return List.copyOf(snapshot);
        var failed = new ArrayList<>(snapshot);
        var cell = snapshot.get(issue.index());
        failed.set(issue.index(), new Cell(cell.pos(), cell.state(), Status.BLOCKED));
        return List.copyOf(failed);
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

    /// In-place fittings occupy a live support, never the adjacent air cell.
    private static List<Cell> sleeper(Minecraft mc) {
        if (!mc.player.isSecondaryUseActive() || !CameraController.projectionReady()
                || !(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK
                || CameraController.planning() && hit.getBlockPos().getY() != CameraController.layer()) return null;
        var held = mc.player.getMainHandItem();
        var fit = RailSleeper.preview(mc.level, hit.getBlockPos(), held, mc.player);
        if (fit == null) return null;
        if (fit.installed()) return List.of();
        var valid = !fit.blocked(mc.level) && held.isComponentsPatchEmpty() && mc.level.getWorldBorder().isWithinBounds(fit.pos())
                && mc.level.isUnobstructed(fit.state(), fit.pos(), net.minecraft.world.phys.shapes.CollisionContext.empty());
        var status = !mc.player.isWithinBlockInteractionRange(fit.pos(), 0) ? Status.FAR
                : valid ? Status.READY : Status.BLOCKED;
        return List.of(new Cell(fit.pos(), fit.state(), status));
    }

    private static List<Cell> follow(Minecraft mc) {
        var inlay = sleeper(mc);
        if (inlay != null) return inlay;
        if (!CameraController.projectionReady() || !(mc.hitResult instanceof BlockHitResult hit)
                || hit.getType() != HitResult.Type.BLOCK) return List.of();
        var stack = mc.player.getMainHandItem();
        var item = (BlockItem) stack.getItem();
        var context = new BlockPlaceContext(mc.player, InteractionHand.MAIN_HAND, stack, hit);
        if (!context.canPlace()) return List.of();
        var adjusted = item.updatePlacementContext(context);
        if (adjusted == null) return List.of();
        var pos = adjusted.getClickedPos().immutable();
        var state = belt() ? BeltDrawing.single(mc.level, pos) : item.getBlock().getStateForPlacement(adjusted);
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
