package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.client.WorkshopPlan.Cell;
import io.github.tki_sor.veilmatics.client.WorkshopPlan.Status;
import io.github.tki_sor.veilmatics.server.BeltLayout;
import io.github.tki_sor.veilmatics.server.BeltLayout.Fault;
import io.github.tki_sor.veilmatics.server.BeltLayout.Issue;
import io.github.tki_sor.veilmatics.server.BeltLayout.Step;
import io.github.tki_sor.veilmatics.server.BeltOrder;
import io.github.tki_sor.veilmatics.server.BeltSeam;
import io.github.tki_sor.veilmatics.server.ConveyorGeometry;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.simulation.BeltTransfer;
import io.github.tki_sor.veilmatics.simulation.ConveyorMotion;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;

/// A belt drawing has two kinds of direction. The whole route follows its pins.
/// Only a loose tile has a remembered compass setting. Camera and player headings
/// cease to be inputs after the first loose tile, even when switching tools.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class BeltDrawing {
    private BeltDrawing() {}

    private static Direction memory, manual, offer;
    private static BlockPos offeredAt;
    private static WeakReference<ClientLevel> session = new WeakReference<>(null);
    private static boolean backwards;
    private static Issue issue = Issue.CLEAR;
    private static List<Step> tiles = List.of();
    private static List<Step> frozen = List.of();
    // Prefix times belong to the inspected order. A kept length of moonsteel
    // belt can run twice as fast as a new segment on the very same drawing.
    private static final int[] transit = new int[BeltLayout.LIMIT + 1];
    private static BlockPos firstTrial;
    private static long departed;
    private static int inlet, outlet;
    private static int lockedIn, lockedOut;
    private static int serial, lastQuery = Integer.MIN_VALUE;
    private static final LinkedHashMap<Face,Port> PORTS = new LinkedHashMap<>();
    private record Face(BlockPos machine, Direction side) {}
    private record Port(BlockState state, int ticket, int retry, int expires, int socket) {}
    private record Receipt(int sequence, Step placed, Direction remember) {}
    private static Receipt receipt;

    static void clear() {
        firstTrial = null;
        offeredAt = null;
        manual = null;
        backwards = false;
        unlock();
        tiles = List.of();
        issue = Issue.CLEAR;
    }

    static void leave() {
        clear();
        // Returning to first person cancels the drawing, not the last paid heading.
        PORTS.clear();
        lastQuery = Integer.MIN_VALUE;
        receipt = null;
    }

    static void lock() {
        frozen = tiles;
        lockedIn = inlet;
        lockedOut = outlet;
    }

    static void unlock() { frozen = List.of(); }
    static Issue issue() { return issue; }
    static boolean backwards() { return backwards; }
    static boolean manual() { return manual != null; }

    static float trial(int i) {
        if (firstTrial == null || issue.index() >= 0 || WorkshopPlan.confirmed() || i >= tiles.size()) return -1;
        var mc = Minecraft.getInstance();
        return ConveyorMotion.trial(mc.level.getGameTime() - departed,
                mc.getDeltaTracker().getGameTimeDeltaPartialTick(false),
                transit[i], transit[i + 1], transit[tiles.size()]);
    }
    static void rehearse(List<Step> reverse, long now) {
        tiles = reverse;
        firstTrial = reverse.getFirst().pos();
        departed = now;
        for (int i = 0; i < reverse.size(); ++i)
            transit[i + 1] = transit[i] + BeltTransfer.stepTicks(reverse.get(i).fast());
    }

    static boolean single() { return tiles.size() == 1; }

    static void rotate() {
        if (!single()) return;
        manual = tiles.getFirst().exit().getClockWise();
    }

    static void reverse() {
        if (tiles.size() > 1) backwards = !backwards;
    }

    private static void checkWorld(ClientLevel level) {
        if (level != session.get()) {
            memory = null;
            offeredAt = null;
            session = new WeakReference<>(level);
        }
    }

    static BlockState single(ClientLevel level, BlockPos pos) {
        checkWorld(level);
        if (memory == null) memory = Direction.fromYRot(CameraController.yaw());
        if (manual == null && BeltLayout.present(level, pos)) {
            var old = level.getBlockState(pos);
            if (old.is(ContentRegistry.BELT.get())) return Step.read(pos, old, true).state();
        }
        Direction face = manual;
        if (face == null) {
            // A second valid neighbour arriving over the network must not
            // undo the suggestion already visible on this exact tile.
            face = BeltSeam.suggest(level, pos, memory, pos.equals(offeredAt) ? offer : memory, BeltDrawing::socket);
            offeredAt = pos.immutable();
            offer = face;
        }
        return ContentRegistry.BELT.get().defaultBlockState().setValue(TransportBlock.FACING, face);
    }

    /// No client inventory query or global wiring cache: inspect only adjacent public
    /// faces, share a pinned readout when possible, and expire unpinned answers.
    private static int socket(BlockPos machine, BlockState state, Direction side) {
        var wiring = FactoryPorts.wiring(machine);
        if (wiring != null) return BeltSeam.socket(wiring, side);
        var player = Minecraft.getInstance().player;
        if (player == null || !player.isWithinBlockInteractionRange(machine, 0)) return BeltSeam.UNKNOWN;
        var key = new Face(machine.immutable(), side);
        int tick = player.tickCount;
        var previous = PORTS.get(key);
        boolean same = previous != null && previous.state == state;
        int keep = same && tick <= previous.expires ? previous.socket : BeltSeam.UNKNOWN;
        if (same && tick <= previous.retry) return keep;
        if (tick != lastQuery) {
            lastQuery = tick;
            // Sending a query is not evidence of a usable port. Only a reply
            // renews the lease, even when the player keeps hovering a hidden side.
            PORTS.put(key, new Port(state, ++serial, tick + 6, same ? previous.expires : tick, keep));
            if (PORTS.size() > 16) PORTS.pollFirstEntry();
            ClientPacketDistributor.sendToServer(new BeltOrder.Check(machine, side, serial));
        }
        return keep;
    }

    @SubscribeEvent
    static void network(RegisterClientPayloadHandlersEvent event) {
        event.register(BeltOrder.Answer.TYPE, (reply, ctx) -> {
            for (var line : PORTS.entrySet()) {
                var old = line.getValue();
                if (old.ticket != reply.serial()) continue;
                int tick = ctx.player().tickCount;
                line.setValue(new Port(old.state, old.ticket, tick + 10, tick + 20, reply.socket()));
                return;
            }
        });
    }

    private static boolean changed(int expected, int found) {
        return expected != BeltSeam.UNKNOWN && found != BeltSeam.UNKNOWN && expected != found;
    }

    static Issue inspect(ClientLevel level, List<Cell> cells, Issue shape) {
        issue = Issue.CLEAR;
        var previousTrial = firstTrial;
        firstTrial = null;
        if (cells.isEmpty()) {
            tiles = List.of();
            return issue;
        }
        checkWorld(level);
        if (!frozen.isEmpty() && frozen.size() != cells.size()) return issue = new Issue(Fault.STALE, 0);
        var route = new ArrayList<Step>(cells.size());
        for (var c : cells) {
            var live = BeltLayout.present(level, c.pos()) ? level.getBlockState(c.pos()) : null;
            boolean built = live != null && live.is(ContentRegistry.BELT.get());
            route.add(new Step(c.pos(), TransportBlock.output(c.state()), ConveyorGeometry.slope(c.state()),
                    built, built && live.getValue(TransportBlock.UPGRADED)));
        }
        tiles = List.copyOf(route);
        if (shape.index() >= 0) return issue = shape;
        issue = BeltLayout.geometry(tiles);
        if (issue != Issue.CLEAR) return issue;
        boolean guide = route.size() > 1 && frozen.isEmpty() && route.size() <= BeltLayout.LIMIT;
        boolean fresh = false;
        for (int i = 0; i < route.size(); i++) {
            var step = route.get(i);
            var status = cells.get(i).status();
            guide &= status == Status.READY || status == Status.BUILT;
            fresh |= !step.built();
            if (guide) transit[i + 1] = transit[i] + BeltTransfer.stepTicks(step.fast());
            var fault = BeltLayout.fit(level, step);
            if (fault != Fault.NONE) return issue = new Issue(fault, i);
            if (!frozen.isEmpty() && frozen.get(i).built() && !frozen.get(i).equals(step)) {
                return issue = new Issue(Fault.STALE, i);
            }
        }
        int last = route.size()-1;
        var original = frozen.isEmpty() ? route : frozen;
        var from = BeltSeam.inspect(level, route.getFirst(), true, BeltDrawing::socket, original.getFirst().built());
        var to = BeltSeam.inspect(level, route.getLast(), false, BeltDrawing::socket, original.getLast().built());
        inlet = frozen.isEmpty() || from.stamp() != BeltSeam.UNKNOWN ? from.stamp() : lockedIn;
        outlet = frozen.isEmpty() || to.stamp() != BeltSeam.UNKNOWN ? to.stamp() : lockedOut;
        if (from.fault() != Fault.NONE) return issue = new Issue(from.fault(), 0);
        if (to.fault() != Fault.NONE) return issue = new Issue(to.fault(), last);
        if (!frozen.isEmpty()) {
            if (changed(lockedIn, inlet)) return issue = new Issue(Fault.STALE, 0);
            if (changed(lockedOut, outlet)) return issue = new Issue(Fault.STALE, last);
        }
        if (guide && fresh) {
            firstTrial = route.getFirst().pos();
            if (!firstTrial.equals(previousTrial)) departed = level.getGameTime();
        }
        return issue;
    }

    /// Called immediately before vanilla starts its prediction. A stale mouse
    /// position must not fall through to the ordinary yaw-based belt placement.
    public static boolean submit(InteractionHand hand, BlockHitResult hit, BlockPlaceContext placement) {
        var mc = Minecraft.getInstance();
        var player = mc.player;
        var target = placement.getClickedPos();
        boolean automatic = PlanPlacement.authorized(hand, hit, target);
        if (hand != InteractionHand.MAIN_HAND || player == null || mc.level == null) return false;
        var cells = WorkshopPlan.preview();
        if (issue != Issue.CLEAR || !CameraController.projectionReady() || cells.isEmpty()
                || cells.size() != tiles.size() || !automatic && (!single() || WorkshopPlan.confirmed())) return false;
        int i = 0;
        while (i < cells.size() && !cells.get(i).pos().equals(target)) i++;
        if (i == cells.size() || !tiles.get(i).pos().equals(target) || tiles.get(i).built()
                || cells.get(i).status() != Status.READY || !placement.canPlace()) return false;
        var plan = new BeltOrder.Run(tiles.getFirst().pos(), BeltLayout.encode(tiles), i, inlet, outlet);
        ClientPacketDistributor.sendToServer(plan);
        BeltOrder.expect(player, plan);
        if (!automatic) receipt = new Receipt(PlacementAck.sequence(mc.level) + 1, tiles.get(i), tiles.getLast().exit());
        return true;
    }

    static void acknowledge(ClientLevel level, int sequence) {
        if (receipt == null || sequence - receipt.sequence < 0) return;
        var step = receipt.placed;
        if (level == Minecraft.getInstance().level && BeltLayout.present(level, step.pos())) {
            var state = level.getBlockState(step.pos());
            if (state.is(ContentRegistry.BELT.get()) && TransportBlock.output(state) == step.exit()
                    && ConveyorGeometry.slope(state) == step.grade()) {
                memory = receipt.remember;
                manual = null;
                WorkshopPlan.sign(WorkshopDock.label("done", 1));
            }
        }
        receipt = null;
    }

    static void completed() {
        if (!frozen.isEmpty()) memory = frozen.getLast().exit();
    }

    public static Component problem() {
        String name = issue.reason() == Fault.NONE ? "stale" : issue.reason().name().toLowerCase(java.util.Locale.ROOT);
        return Component.translatable("belt.veilmatics." + name);
    }
}
