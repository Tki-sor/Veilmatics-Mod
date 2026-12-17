package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock.Batch;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock.SlotChange;
import io.github.tki_sor.veilmatics.server.ShuttleDockEntity.State;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.vehicle.minecart.MinecartChest;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jspecify.annotations.Nullable;

import static io.github.tki_sor.veilmatics.server.BucketDockBlock.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static io.github.tki_sor.veilmatics.server.MineralMillBlock.report;
import static io.github.tki_sor.veilmatics.server.ProcessBuffer.*;

/// A water stop changes one real container aboard a stationary freight car,
/// rather than removing the cargo to an invisible station hopper. Both item
/// ports sharing a face is an explicit coupling: nearby tracks alone never
/// redirect the ordinary stock transfer.
final class RailWater {
    private RailWater() {}

    /// A new railway only owns empty shells. They can commission both
    /// ends before the first trip. This is a filter, not a free sample:
    /// the held stack is untouched and ordinary goods docks keep their
    /// literal bucket or canister filter even next to a water plant.
    static ItemStack sample(ServerLevel level, ShuttleDockEntity stop, ItemStack held) {
        if (!held.is(Items.BUCKET) && !held.is(ContentRegistry.EMPTY_CANISTER.get())) return held;
        var pos = stop.getBlockPos().relative(stop.face().getOpposite());
        var block = PowerCableBlock.loaded(level, pos);
        if (block == null || !block.is(ContentRegistry.BUCKET_DOCK.get())
                || coupled(level, pos, MachinePorts.resolve(level, pos, block)) != stop) return held;
        return new ItemStack(held.is(Items.BUCKET) ? Items.WATER_BUCKET : ContentRegistry.WATER_CANISTER.get());
    }

    static @Nullable ShuttleDockEntity attached(ServerLevel level, BlockPos pos, MachinePorts ports) {
        var stop = coupled(level, pos, ports);
        return stop != null && supported(stop.ticket()) ? stop : null;
    }

    private static @Nullable ShuttleDockEntity coupled(ServerLevel level, BlockPos pos, MachinePorts ports) {
        Direction face = ports.side(PRODUCT);
        if (face != ports.side(FEED) || face.getAxis().isVertical()) return null;
        var stop = pos.relative(face);
        if (!(TransportBlockEntity.present(level, stop) instanceof ShuttleDockEntity dock)
                || dock.face() != face) return null;
        var head = PowerCableBlock.loaded(level, stop.above());
        return head == null || head.getBlock() instanceof WaysideLoaderBlock ? null : dock;
    }

    static boolean hasReturn(ServerLevel level, BlockPos pos, BlockState state, Item article, MinecartChest car) {
        if (!supported(article) || !(state.getBlock() instanceof BucketDockBlock)
                || PowerCableBlock.loaded(level, pos) != state || level.hasNeighborSignal(pos)) return false;
        var stop = attached(level, pos, MachinePorts.resolve(level, pos, state));
        if (stop == null || stop.ticket() != article) return false;
        var shell = vessel(program(article, false), false);
        for (int i = 0; i < car.getContainerSize(); ++i)
            if (car.getItem(i).is(shell) && car.getItem(i).getComponentsPatch().isEmpty()) return true;
        return false;
    }

    private static boolean supported(@Nullable Item sample) {
        return sample == Items.WATER_BUCKET || sample == ContentRegistry.WATER_CANISTER.get();
    }

    private static int program(Item article, boolean load) {
        return ON_RAIL | (article == Items.WATER_BUCKET ? 0 : CANISTER) | (load ? FILL : POUR);
    }

    /// Conditional departures may skip a dry source or a full destination,
    /// never an absent bay, a torn pipe, a foreign fluid, or a paid stroke.
    /// The caller only asks after a service has returned WAIT.
    static boolean atCapacity(ServerLevel level, BlockPos rear, BlockState state, boolean load, Item article) {
        if (!(state.getBlock() instanceof BucketDockBlock) || !supported(article)
                || PowerCableBlock.loaded(level, rear) != state || level.hasNeighborSignal(rear)
                || Transaction.getLifecycle() != Transaction.Lifecycle.NONE) return false;
        int job = program(article, load);
        var tank = ProcessBuffer.get(level, rear, false);
        if (tank == null || tank.mode() != DRY || tank.faultPort() != WATER || tank.joules() != 0
                || (tank.recipe() & (PROGRAM | ON_RAIL)) != job) return false;
        var ports = MachinePorts.resolve(level, rear, state);
        var stop = attached(level, rear, ports);
        if (stop == null || stop.ticket() != article || !ports.holds(level, rear, state)) return false;
        var pipe = BucketDockBlock.line(level, rear, ports, job);
        int volume = volumeMb(job);
        return !pipe.exhausted() && !pipe.hot() && pipe.capacity() >= volume
                && (load ? pipe.hasReserve() && pipe.available() < volume : pipe.room() < volume);
    }

    /// A parked wagon and the bucket machine are scheduled independently.
    /// Only the station may request power for a coupled machine. Do not
    /// overwrite its pending stroke halfway through the ten-tick interval.
    static boolean parked(ServerLevel server, BlockPos pos, ProcessBuffer tank, MachinePorts ports) {
        var dock = attached(server, pos, ports);
        if (dock == null) return false;
        int job = program(dock.ticket(), dock.limit() > 0);
        if ((tank.recipe() & (PROGRAM | ON_RAIL)) == job && (server.getGameTime() - tank.sampleTick() <= PowerWindow.TICKS
                || dock.state() == State.WAIT && tank.mode() == DRY
                || dock.state() == State.LOW && tank.mode() == UNPOWERED
                || dock.state() == State.FULL && tank.mode() == JAMMED)) return true;
        boolean held = server.hasNeighborSignal(pos) || dock.state() == State.HELD;
        report(server, pos, ports, held ? PAUSED : NO_STOCK, job, percent(tank, job), held ? null : FEED);
        return true;
    }

    private static int percent(ProcessBuffer tank, int job) {
        int total = workJ(job);
        return Math.min(total, tank.joules()) * 100 / total;
    }

    /// A singleton changes in place, so a full train of individual canisters
    /// can always come home empty. Prefer a singleton to a stack when splitting
    /// the latter would strand a filled canister without a free slot.
    private static @Nullable Batch reserve(ServerLevel level, MinecartChest car, Item from, Item to) {
        var batch = new Batch(level);
        int many = -1;
        for (int i = 0; i < car.getContainerSize(); i++) {
            var stack = car.getItem(i);
            if (!stack.is(from) || !stack.isComponentsPatchEmpty()) continue;
            if (stack.getCount() == 1) {
                batch.changes().add(new SlotChange(car, i, new ItemStack(to)));
                return batch;
            }
            if (stack.getCount() > 1 && stack.getCount() <= stack.getMaxStackSize()) many = i;
        }
        if (many < 0) return null;
        var stack = car.getItem(many);
        batch.changes().add(new SlotChange(car, many, stack.copyWithCount(stack.getCount() - 1)));
        if (!batch.reserve(car, to, 1)) batch.changes().clear();
        return batch;
    }

    static @Nullable State exchange(BucketDockBlock dock, ServerLevel server, BlockPos pos, BlockState state,
                                    Direction front, MinecartChest car, Item article, boolean load,
                                    BooleanSupplier charge, BooleanSupplier intact) {
        if (!supported(article)) return null;
        var ports = MachinePorts.resolve(server, pos, state);
        if (ports.side(PRODUCT) != front || attached(server, pos, ports) == null) return null;
        var tank = ProcessBuffer.get(server, pos, false);
        if (tank == null || !ports.holds(server, pos, state)) return State.WAIT;
        int job = program(article, load);
        if (server.hasNeighborSignal(pos)) {
            report(server, pos, ports, PAUSED, job, percent(tank, job), null);
            return State.HELD;
        }
        var input = vessel(job, !load);
        var product = vessel(job, load);
        var batch = reserve(server, car, input, product);
        if (batch == null || batch.changes().isEmpty()) {
            report(server, pos, ports, batch == null ? NO_STOCK : JAMMED, job, percent(tank, job),
                    batch == null ? FEED : PRODUCT);
            return batch == null ? State.STOCK : State.FULL;
        }
        if (!dock.connected(server, pos, ports, job)) {
            report(server, pos, ports, DRY, job, percent(tank, job), WATER);
            return State.WAIT;
        }
        var before = batch.snapshot();
        BooleanSupplier safe = () -> intact.getAsBoolean() && !tank.isRemoved() && ports.holds(server, pos, state)
                && attached(server, pos, ports) != null && !server.hasNeighborSignal(pos)
                && batch.matches(before);
        if (!charge.getAsBoolean()) {
            if (safe.getAsBoolean()) report(server, pos, ports, UNPOWERED, job, percent(tank, job), POWER);
            return State.LOW;
        }
        if (!safe.getAsBoolean()) return State.WAIT;
        int paid = tank.joules();
        int first = percent(tank, job);
        var stage = GridWork.advance(server, pos, state, workJ(job), cycleTicks(job));
        if (!safe.getAsBoolean()) return State.WAIT;
        if (stage != GridWork.READY) {
            boolean running = tank.joules() > paid;
            if (running) WorkshopMeter.observe(tank, server.getGameTime(), product, 0, true);
            report(server, pos, ports, running ? RUNNING : UNPOWERED, job, first, running ? null : POWER);
            return running ? State.WAIT : State.LOW;
        }
        if (!dock.handoff(server, pos, state, ports, job, batch, safe)) return State.WAIT;
        for (var change : batch.changes()) {
            if (change.box() != car || !change.replacement().is(product)) continue;
            WagonLoad.aboard(server, pos.relative(front), car, change.slot(), product);
            break;
        }
        if (!tank.isRemoved() && ports.holds(server, pos, state)) {
            WorkshopMeter.observe(tank, server.getGameTime(), product, 1, true);
            report(server, pos, ports, RUNNING, job | MineralMillBlock.PAID, first, null);
        }
        return State.STROKE;
    }
}
