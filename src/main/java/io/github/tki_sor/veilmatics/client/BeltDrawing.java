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

    private static Direction memory, manual;
    private static boolean backwards;
    private static Issue issue = Issue.CLEAR;
    private static List<Step> tiles = List.of();
    private static List<Step> frozen = List.of();
    private static int inlet, outlet;
    private static int lockedIn, lockedOut;
    private static int serial, lastQuery = Integer.MIN_VALUE;
    private static final LinkedHashMap<Face,Port> PORTS = new LinkedHashMap<>();
    private record Face(BlockPos machine, Direction side) {}
    private record Port(BlockState state, int ticket, int expires, int socket) {}
    private record Receipt(int sequence, Step placed, Direction remember) {}
    private static Receipt receipt;

    static void clear() {
        manual = null;
        backwards = false;
        unlock();
        tiles = List.of();
        issue = Issue.CLEAR;
    }

    static void leave() {
        clear();
        memory = null;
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
    static boolean single() { return tiles.size() == 1; }

    static void rotate() {
        if (!single()) return;
        manual = tiles.getFirst().exit().getClockWise();
    }

    static void reverse() {
        if (tiles.size() > 1) backwards = !backwards;
    }

    static BlockState single(ClientLevel level, BlockPos pos) {
        if (memory == null) memory = Direction.fromYRot(CameraController.yaw());
        if (manual == null && BeltLayout.present(level, pos)) {
            var old = level.getBlockState(pos);
            if (old.is(ContentRegistry.BELT.get())) return Step.read(pos, old, true).state();
        }
        Direction face = manual != null ? manual : BeltSeam.suggest(level, pos, memory, BeltDrawing::socket);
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
        if (previous != null && previous.state == state && tick <= previous.expires) return previous.socket;
        if (tick != lastQuery) {
            lastQuery = tick;
            int keep = previous != null && previous.state == state && tick - previous.expires <= 2
                    ? previous.socket : BeltSeam.UNKNOWN;
            PORTS.put(key, new Port(state, ++serial, tick + 6, keep));
            if (PORTS.size() > 16) PORTS.pollFirstEntry();
            ClientPacketDistributor.sendToServer(new BeltOrder.Check(machine, side, serial));
            return keep;
        }
        return BeltSeam.UNKNOWN;
    }

    @SubscribeEvent
    static void network(RegisterClientPayloadHandlersEvent event) {
        event.register(BeltOrder.Answer.TYPE, (reply, ctx) -> {
            for (var line : PORTS.entrySet()) {
                var old = line.getValue();
                if (old.ticket != reply.serial()) continue;
                line.setValue(new Port(old.state, old.ticket, ctx.player().tickCount + 12, reply.socket()));
                return;
            }
        });
    }

    private static boolean changed(int expected, int found) {
        return expected != BeltSeam.UNKNOWN && found != BeltSeam.UNKNOWN && expected != found;
    }

    static Issue inspect(ClientLevel level, List<Cell> cells, boolean steep) {
        issue = Issue.CLEAR;
        if (cells.isEmpty()) {
            tiles = List.of();
            return issue;
        }
        var route = new ArrayList<Step>(cells.size());
        for (var c : cells) {
            var live = BeltLayout.present(level, c.pos()) ? level.getBlockState(c.pos()) : null;
            boolean built = live != null && live.is(ContentRegistry.BELT.get());
            route.add(new Step(c.pos(), TransportBlock.output(c.state()), ConveyorGeometry.slope(c.state()),
                    built, built && live.getValue(TransportBlock.UPGRADED)));
        }
        tiles = List.copyOf(route);
        issue = BeltLayout.geometry(tiles);
        if (issue != Issue.CLEAR) return issue;
        if (steep) return issue = new Issue(Fault.RAMP, tiles.size()-1);
        for (int i = 0; i < route.size(); i++) {
            var step = route.get(i);
            var fault = BeltLayout.fit(level, step);
            if (fault != Fault.NONE) return issue = new Issue(fault, i);
            if (!frozen.isEmpty() && frozen.get(i).built() && !frozen.get(i).equals(step)) {
                return issue = new Issue(Fault.STALE, i);
            }
        }
        int last = route.size()-1;
        var from = BeltSeam.inspect(level, route.getFirst(), true, BeltDrawing::socket);
        var to = BeltSeam.inspect(level, route.getLast(), false, BeltDrawing::socket);
        inlet = from.stamp();
        outlet = to.stamp();
        if (from.fault() != Fault.NONE) return issue = new Issue(from.fault(), 0);
        if (to.fault() != Fault.NONE) return issue = new Issue(to.fault(), last);
        if (!frozen.isEmpty()) {
            if (!route.getFirst().built() && changed(lockedIn, inlet)) return issue = new Issue(Fault.STALE, 0);
            if (!route.getLast().built() && changed(lockedOut, outlet)) return issue = new Issue(Fault.STALE, last);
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
