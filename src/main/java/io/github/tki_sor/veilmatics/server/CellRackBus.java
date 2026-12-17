package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.PhaseWheel;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import org.jspecify.annotations.Nullable;

/// A continuous copper contact runs through the rack. The field travels;
/// a cell never leaves the socket the player put it in. Cache the geometry
/// of the connected rods, never a debit, a held signal or a chunk ticket.
final class CellRackBus {
    static final int REACH = 8;
    private static final Direction[] SIDES = Direction.values();
    private static final WeakHashMap<ServerLevel, CellRackBus> LEVELS = new WeakHashMap<>();
    private final Long2ObjectOpenHashMap<Contact> racks = new Long2ObjectOpenHashMap<>();
    private long layout, stock;

    /// No world or entity reference: a removed level must remain collectible.
    static final class Contact {
        final BlockPos pos;
        int seats;

        Contact(BlockPos pos) { this.pos = pos.immutable(); }
    }

    private static CellRackBus forLevel(ServerLevel level) {
        return LEVELS.computeIfAbsent(level, ignored -> new CellRackBus());
    }

    static void connect(ServerLevel level, Contact contact) {
        var bus = forLevel(level);
        if (bus.racks.put(contact.pos.asLong(), contact) != contact) bus.layout++;
    }

    static void disconnect(ServerLevel level, Contact contact) {
        var bus = LEVELS.get(level);
        if (bus != null && bus.racks.remove(contact.pos.asLong(), contact)) bus.layout++;
    }

    static void changed(ServerLevel level) { forLevel(level).stock++; }

    private record Path(Contact tap, @Nullable Path previous, int depth) {
        boolean connected(ServerLevel level) {
            for (Path p = this; p != null; p = p.previous) {
                if (!PowerCableBlock.activePosition(level, p.tap.pos)
                        || !(level.getBlockEntity(p.tap.pos) instanceof CellRackBlock.Shelf shelf)
                        || shelf.isRemoved() || shelf.contact != p.tap) return false;
            }
            return true;
        }
    }

    record Pulse(Path path, CellRackBlock.Shelf shelf, int before, int after) {
        boolean valid(ServerLevel level, boolean charging) {
            return shelf.seats() == before && path.connected(level)
                    && shelf.canExchange(level, charging);
        }
    }

    record Reading(int racks, int cells, int full, int held) {}

    /// One route list per active wheel, in order of contact distance.
    /// The same part of a bent or looped bank must only be counted once.
    static final class Tap {
        private record Border(BlockPos pos, boolean active) {}
        private final List<Border> edges = new ArrayList<>(3);
        private @Nullable CellRackBus owner;
        private long origin, shape = -1;
        private List<Path> links = List.of();
        private long noFull = -1, noSpent = -1;

        /// A shortest path can pass through an inactive chunk even when an
        /// alternative contact goes around it. Check at most three foreign
        /// chunks for the whole bank; reseat paths when any border wakes.
        private boolean changed(ServerLevel level) {
            for (int i = 0; i < edges.size(); i++) {
                var edge = edges.get(i);
                if (edge.active != PowerCableBlock.activePosition(level, edge.pos)) return true;
            }
            return false;
        }

        private boolean active(ServerLevel level, BlockPos wheel, BlockPos pos) {
            long id = ChunkPos.pack(pos);
            if (id == ChunkPos.pack(wheel)) return true;
            for (var edge : edges) if (ChunkPos.pack(edge.pos) == id) return edge.active;
            boolean active = PowerCableBlock.activePosition(level, pos);
            edges.add(new Border(pos, active));
            return active;
        }

        private void map(ServerLevel level, CellRackBus bus, BlockPos wheel) {
            if (owner == bus && origin == wheel.asLong() && shape == bus.layout && !changed(level)) return;
            owner = bus;
            origin = wheel.asLong();
            edges.clear();
            shape = bus.layout;
            noFull = noSpent = -1;
            if (bus.racks.isEmpty()) {
                links = List.of();
                return;
            }
            var paths = new ArrayList<Path>();
            var seen = new LongOpenHashSet();
            int scan = -1;
            while (scan < paths.size()) {
                var previous = scan < 0 ? null : paths.get(scan);
                var center = previous == null ? wheel : previous.tap.pos;
                int depth = previous == null ? 1 : previous.depth + 1;
                if (depth > REACH) break;
                for (var side : SIDES) {
                    long key = BlockPos.offset(center.asLong(), side);
                    var rack = bus.racks.get(key);
                    if (rack != null && seen.add(key) && active(level, wheel, rack.pos))
                        paths.add(new Path(rack, previous, depth));
                }
                scan++;
            }
            links = paths;
        }

        @Nullable Pulse prepare(ServerLevel level, BlockPos wheel, int start, boolean charging) {
            var bus = forLevel(level);
            map(level, bus, wheel);
            if (links.isEmpty() || (charging ? noSpent : noFull) == bus.stock) return null;
            boolean stockExists = false;
            for (var path : links) {
                int before = path.tap.seats;
                int after = PhaseWheel.transfer(before, start, charging);
                if (after == before) continue;
                stockExists = true;
                if (!path.connected(level)) continue;
                if (level.getBlockEntity(path.tap.pos) instanceof CellRackBlock.Shelf shelf
                        && shelf.canExchange(level, charging)) return new Pulse(path, shelf, before, after);
            }
            // A redstone release or a newly ticking chunk must wake on its
            // next request. Only a genuine empty/full bank can skip the walk.
            if (!stockExists) {
                if (charging) noSpent = bus.stock;
                else noFull = bus.stock;
            }
            return null;
        }

        Reading read(ServerLevel level, BlockPos wheel) {
            return read(level, wheel, null);
        }

        /// A station can reach the same folded bank from several rotors. Keep
        /// its counting pass local to a single, explicit meter reading.
        Reading read(ServerLevel level, BlockPos wheel, @Nullable LongOpenHashSet counted) {
            map(level, forLevel(level), wheel);
            int total = 0, cells = 0, full = 0, held = 0;
            for (var path : links) {
                long id = path.tap.pos.asLong();
                if (counted != null && counted.contains(id)) continue;
                if (!path.connected(level)) continue;
                if (counted != null) counted.add(id);
                int charged = PhaseWheel.charged(path.tap.seats);
                total++;
                cells += PhaseWheel.cells(path.tap.seats);
                full += charged;
                if (charged != 0 && level.getBlockEntity(path.tap.pos) instanceof CellRackBlock.Shelf shelf
                        && !shelf.canExchange(level, false)) held += charged;
            }
            return new Reading(total, cells, full, held);
        }
    }
}
