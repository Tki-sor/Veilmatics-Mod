package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.ModuleRace.Ask;
import io.github.tki_sor.veilmatics.server.ModuleRace.Op;
import io.github.tki_sor.veilmatics.server.ModuleRace.Sheet;
import io.github.tki_sor.veilmatics.server.ModuleRace.Status;
import io.github.tki_sor.veilmatics.simulation.TrialDial;
import io.github.tki_sor.veilmatics.simulation.TrialDial.Delay;
import io.github.tki_sor.veilmatics.simulation.TrialDial.Strip;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.Nullable;

/// Player-started, bounded workstation tests. No block ticker, permanent
/// factory registry or inventory snapshots. Only a registered receiver can
/// consume a receipt, and only the chosen station counts completed goods.
final class ModuleChronometer {
    record Probe(BlockPos at, Block block) {}
    record Track(BlockPos outlet, List<Probe> loads) {}
    record Pair(@Nullable Track origin, @Nullable Track copy) {}

    private static final int MAX_LOADS = 64;
    private static final int HEARTBEAT = 80;
    private static final int PERIOD = TrialDial.LOOK;

    /// One index per active level, populated only while a dial runs. Neither
    /// the access check nor this index ever asks a chunk to load.
    private static final class Hub {
        final Long2ObjectOpenHashMap<List<Listener>> listeners = new Long2ObjectOpenHashMap<>();
        final Set<Clock> running = new HashSet<>();

        void attach(Clock clock) {
            running.add(clock);
            for (var side : clock.sides()) {
                for (var probe : side.track.loads) {
                    var at = probe.at;
                    listeners.computeIfAbsent(at.asLong(), ignored -> new ArrayList<>())
                            .add(new Listener(clock, side, at.equals(side.track.outlet)));
                }
            }
        }

        void detach(Clock clock) {
            for (var side : clock.sides()) {
                for (var probe : side.track.loads) {
                    long key = probe.at.asLong();
                    var entries = listeners.get(key);
                    if (entries == null) continue;
                    entries.removeIf(listener -> listener.clock == clock);
                    if (entries.isEmpty()) listeners.remove(key);
                }
            }
        }
    }

    private record Listener(Clock clock, Lane lane, boolean outlet) {}
    private static final Map<ServerLevel, Hub> TABLES = new WeakHashMap<>();

    static void receipt(ServerLevel level, BlockPos at, @Nullable Item product, int amount) {
        if (amount <= 0 || TABLES.isEmpty()) return;
        var hub = TABLES.get(level);
        if (hub == null) return;
        var ports = hub.listeners.get(at.asLong());
        if (ports == null) return;
        for (var port : ports) {
            var dial = port.lane.dial;
            int tick = (int) (level.getGameTime() - port.clock.first);
            if (product == null ? !dial.receive(tick, amount)
                    : port.outlet && !dial.collect(tick, Item.getId(product), amount))
                port.clock.status = Status.CHANGED;
        }
    }

    static void finishTick(ServerLevel level) {
        if (TABLES.isEmpty()) return;
        var hub = TABLES.get(level);
        if (hub == null) return;
        for (var iter = hub.running.iterator(); iter.hasNext();) {
            var clock = iter.next();
            clock.endTick(level);
            if (clock.status != Status.LIVE) {
                hub.detach(clock);
                iter.remove();
            }
        }
        if (hub.running.isEmpty()) TABLES.remove(level);
    }

    private static Delay delay(ModuleBench sample) {
        return switch (sample.stop()) {
            case MATERIAL -> Delay.INPUT;
            case OUTPUT -> Delay.OUTPUT;
            case POWER -> Delay.POWER;
            case WATER -> Delay.WATER;
            case PAUSED -> Delay.PAUSED;
            case AXLE -> Delay.SHAFT;
            case IDLE -> Delay.IDLE;
            default -> Delay.NONE;
        };
    }

    private record Lane(Track track, TrialDial dial) {
        static @Nullable Lane open(ServerLevel level, @Nullable Track track, int duration) {
            if (track == null) return null;
            var initial = ModuleBench.read(level, track.outlet);
            boolean wired = track.loads.stream()
                    .anyMatch(node -> !(node.block instanceof MechanicalPressBlock)
                            && ModuleBench.read(level, node.at).watts() >= 0);
            return new Lane(track, new TrialDial(duration, initial.itemId(), wired));
        }

        boolean glance(ServerLevel level, int tick) {
            var bench = ModuleBench.read(level, track.outlet);
            dial.glance(tick, delay(bench), bench.supply());
            return dial.product(bench.itemId());
        }
    }

    private static Status validate(ServerPlayer actor, Pair pair) {
        if (pair.origin == null && pair.copy == null) return Status.STALE;
        var datum = new ModuleDatum(actor);
        var distinct = new HashSet<BlockPos>();
        for (var side : new Track[]{pair.origin, pair.copy}) {
            if (side == null) continue;
            if (side.loads.size() > MAX_LOADS) return Status.BUSY;
            for (var node : side.loads) {
                if (!distinct.add(node.at)) return Status.CHANGED;
                if (!datum.permitted(node.at)) return Status.RANGE;
                if (!actor.level().getBlockState(node.at).is(node.block)) return Status.CHANGED;
            }
        }
        return Status.LIVE;
    }

    private static final class Clock {
        final WeakReference<ServerPlayer> owner;
        final Ask ask;
        final long first;
        final Pair pair;
        final @Nullable Lane source, copy;
        private final List<Lane> sides;
        long poll;
        int elapsed, published;
        Strip firstStrip = Strip.ABSENT, secondStrip = Strip.ABSENT;
        Status status = Status.LIVE;

        Clock(ServerPlayer actor, Ask ask, Pair pair) {
            this.ask = ask;
            this.pair = pair;
            this.owner = new WeakReference<>(actor);
            var level = actor.level();
            this.first = (poll = level.getGameTime()) + 1;
            this.source = Lane.open(level, pair.origin, ask.duration());
            this.copy = Lane.open(level, pair.copy, ask.duration());
            this.sides = new ArrayList<>(2);
            if (source != null) sides.add(source);
            if (copy != null) sides.add(copy);
            publish();
        }

        List<Lane> sides() { return sides; }

        void endTick(ServerLevel level) {
            if (status != Status.LIVE) return;
            var actor = owner.get();
            if (actor == null || actor.level() != level || actor.isRemoved() || !ModuleSession.available(actor)) {
                status = Status.LOST;
                return;
            }
            long now = level.getGameTime();
            long done = now - first + 1;
            if (done == 0) return;
            if (done < elapsed || done > elapsed + 1 || now - poll > HEARTBEAT) {
                status = Status.TIMEOUT;
                return;
            }
            if (done <= elapsed) return;
            elapsed = (int) done;
            if (elapsed % PERIOD != 0) return;
            status = validate(actor, pair);
            if (status != Status.LIVE) return;
            for (var lane : sides) if (!lane.glance(level, elapsed - 1)) {
                status = Status.CHANGED;
                return;
            }
            publish();
            if (elapsed == ask.duration()) status = Status.COMPLETE;
        }

        // A network request may arrive after a receipt but before the end
        // of this tick. Never show a receipt from an unfinished interval.
        private void publish() {
            published = elapsed;
            if (source != null) firstStrip = source.dial.snapshot();
            if (copy != null) secondStrip = copy.dial.snapshot();
        }

        Sheet sheet(Strip prior) {
            if (status != Status.COMPLETE && status != Status.LIVE) return Sheet.empty(ask, status);
            return new Sheet(ask.run(), status, ask.duration(), published, firstStrip, secondStrip, prior);
        }

        void cancel() {
            var actor = owner.get();
            if (actor == null) return;
            var hub = TABLES.get(actor.level());
            if (hub == null || !hub.running.remove(this)) return;
            hub.detach(this);
            if (hub.running.isEmpty()) TABLES.remove(actor.level());
        }
    }

    /// One live measurement, one pre-expansion strip and the last complete
    /// result. None of these survive a new player's session or a world save.
    private @Nullable Clock running;
    private @Nullable Ask filed;
    private @Nullable Sheet last;
    private @Nullable Ask initial;
    private Strip before = Strip.ABSENT;
    private final int[] lastRequest = {-20, -20, -20};

    void close() {
        if (running != null) running.cancel();
        running = null;
    }

    private static boolean same(Ask a, Ask b) {
        return a.ticket() == b.ticket() && a.station() == b.station() && a.duration() == b.duration();
    }

    @Nullable Sheet command(ServerPlayer actor, Ask ask, @Nullable ModuleLogbook book) {
        if (!ask.valid()) return null;
        var operation = Op.values()[ask.op()];
        if (operation == Op.STOP) {
            if (running != null && ask.run() == running.ask.run() && same(ask, running.ask)) close();
            return null;
        }
        int delta = actor.tickCount - lastRequest[ask.op()];
        if (delta >= 0 && delta < 5) return null;
        lastRequest[ask.op()] = actor.tickCount;
        if (book == null || actor.level().dimension() != book.dimension || !ModuleSession.available(actor)) {
            close();
            return Sheet.empty(ask, Status.STALE);
        }
        var pair = book.endpoints(ask);
        if (pair == null) {
            close();
            return Sheet.empty(ask, Status.STALE);
        }
        var permitted = validate(actor, pair);
        if (permitted != Status.LIVE) {
            close();
            return Sheet.empty(ask, permitted);
        }
        var prior = initial != null && same(ask, initial) && ask.copies() > 0 ? before : Strip.ABSENT;
        if (operation == Op.RESUME) {
            if (last != null && filed != null && same(ask, filed)
                    && filed.copies() == ask.copies() && filed.previous() == ask.previous())
                return new Sheet(ask.run(), last.status(), last.duration(), last.ticks(),
                        last.source(), last.copy(), last.prior());
            return new Sheet(ask.run(), Status.EMPTY, ask.duration(), 0, Strip.ABSENT, Strip.ABSENT, prior);
        }
        if (operation == Op.START) {
            close();
            running = new Clock(actor, ask, pair);
            TABLES.computeIfAbsent(actor.level(), ignored -> new Hub()).attach(running);
        }
        var clock = running;
        if (clock == null || ask.run() != clock.ask.run() || !same(ask, clock.ask)
                || clock.ask.previous() != ask.previous() || clock.ask.copies() != ask.copies())
            return Sheet.empty(ask, Status.LOST);
        clock.poll = actor.level().getGameTime();
        var sheet = clock.sheet(prior);
        if (sheet.status() != Status.LIVE) {
            if (sheet.finished()) {
                last = sheet;
                filed = ask;
                if (ask.copies() == 0 && sheet.source().present()) {
                    initial = ask;
                    before = sheet.source();
                }
            }
            close();
        }
        return sheet;
    }
}
