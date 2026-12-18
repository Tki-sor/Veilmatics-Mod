package io.github.tki_sor.veilmatics.server;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.transfer.item.ItemResource;
import org.jspecify.annotations.Nullable;

/// No inventory is attached to this gauge. Read the actual visible layers of
/// a formed yard, not the stacker's input box, in-flight goods or lane rating.
final class BulkStockReadings {
    private BulkStockReadings() {}

    private static final Map<ServerLevel, Frame> LEVELS = new WeakHashMap<>();

    private static final class Frame {
        long tick = Long.MIN_VALUE;
        final Map<VoxelPlant.Snapshot, Totals> totals = new IdentityHashMap<>();
    }
    private record Totals(boolean available, int[] units) {}
    record Reading(boolean formed, boolean available, int amount) {}

    static boolean pickup(@Nullable BlockState s) {
        return s != null && (s.getBlock() instanceof Stockyard.Port || s.getBlock() instanceof Stockyard.Revetment);
    }

    static Reading measure(ServerLevel level, BlockPos p, Direction face, Item sample, boolean periodic) {
        var plant = VoxelPlant.read(level, p);
        if (plant.phase() == VoxelPlant.Phase.OFFLINE) return new Reading(false, false, 0);
        if (!plant.formed() || !Stockyard.FAMILY.equals(plant.family()) || plant.core() == null)
            return new Reading(false, true, 0);
        var part = plant.parts().get(p);
        if (part == null || !pickup(part.state()) || !part.exposed(face)) return new Reading(false, true, 0);
        var yard = TransportBlockEntity.present(level, plant.core());
        if (!(yard instanceof Stockyard.Ledger ledger) || ledger.isRemoved()) return new Reading(false, false, 0);
        var grain = Stockyard.Grain.find(ItemResource.of(sample));
        if (grain == null) return new Reading(true, true, 0);
        Totals sampled;
        if (periodic) {
            // Sensors sampling on the same tick share one pile walk. Live
            // player reads bypass it, including after a same-tick shovel hit.
            var frame = LEVELS.computeIfAbsent(level, unused -> new Frame());
            if (frame.tick != level.getGameTime()) {
                frame.tick = level.getGameTime();
                frame.totals.clear();
            }
            sampled = frame.totals.get(plant);
            if (sampled == null) {
                sampled = count(level, ledger.shape(plant));
                frame.totals.put(plant, sampled);
            }
        } else sampled = count(level, ledger.shape(plant));
        return new Reading(true, sampled.available(), sampled.units()[grain.ordinal()]);
    }

    private static Totals count(ServerLevel level, Stockyard.Shape shape) {
        int[] amounts = new int[Stockyard.Grain.values().length];
        for (var bed : shape.cap().keySet()) {
            if (!level.hasChunkAt(bed)) return new Totals(false, amounts);
            var column = Stockyard.column(level, bed);
            var grain = column.grain();
            // A rock over a real pile can stop loading, but cannot erase
            // the measured stock immediately underneath it.
            if (grain != null) amounts[grain.ordinal()] += column.units();
        }
        return new Totals(true, amounts);
    }
}
