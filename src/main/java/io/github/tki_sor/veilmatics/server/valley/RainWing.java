package io.github.tki_sor.veilmatics.server.valley;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

import io.github.tki_sor.veilmatics.server.BayPanelBlock;
import io.github.tki_sor.veilmatics.server.FluidPipeBlock;
import io.github.tki_sor.veilmatics.server.RainTroughBlock;
import io.github.tki_sor.veilmatics.server.WorkLampBlock;
import io.github.tki_sor.veilmatics.simulation.RainDeck;
import io.github.tki_sor.veilmatics.simulation.TowerHead;
import java.util.LinkedHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/// Four working rain bays feed the solar boiler at the west end of the
/// inspection trench. Coordinates are relative to the whole valley, not
/// this roof. Only the new demonstration world calls this installer.
public final class RainWing {
    public static final int WEST = 20, NORTH = 18, WIDTH = 2 * RainDeck.SIDE;
    public static final int COURSES = 2, ROOF = 2 + COURSES;
    public static final int MANIFOLD_Z = 22;
    private static final int[] PRIME_MB = {11_500, 19_750, 25_250, 30_500};

    private RainWing() {}

    /// West to east, then north to south. One 16 B foot and two 8 B courses.
    public static BlockPos footing(BlockPos base, int bay) {
        if (bay < 0 || bay >= PRIME_MB.length) throw new IllegalArgumentException("rain bay");
        return base.offset(WEST + RainDeck.REACH + (bay & 1) * RainDeck.SIDE, 1,
                NORTH + RainDeck.REACH + (bay >> 1) * RainDeck.SIDE);
    }

    /// No tickets and no edits while waiting for an arriving player's active
    /// footprint. A loaded but inactive riser cannot yet accept an initial fill.
    public static boolean ready(ServerLevel level, BlockPos base) {
        if (Transaction.getLifecycle() != Transaction.Lifecycle.NONE) return false;
        for (int bay = 0; bay < PRIME_MB.length; bay++) {
            var at = footing(base, bay);
            if (!level.isLoaded(at) || !level.isPositionTickingWithEntitiesLoaded(ChunkPos.pack(at))) return false;
        }
        BlockPos first = base.offset(16, -1, 13), last = base.offset(33, ROOF, 32);
        if (!level.isInWorldBounds(first) || !level.isInWorldBounds(last)
                || !level.getWorldBorder().isWithinBounds(first) || !level.getWorldBorder().isWithinBounds(last))
            return false;
        for (int x = first.getX() >> 4; x <= last.getX() >> 4; x++)
            for (int z = first.getZ() >> 4; z <= last.getZ() >> 4; z++)
                if (level.getChunkSource().getChunkNow(x, z) == null) return false;
        return true;
    }

    /// All water after the initial 87 B must enter a real machine inlet.
    /// The warm aisle and pipe inspection grilles share the workshop datum.
    public static void place(ServerLevel level, BlockPos base) {
        if (!ready(level, base)) throw new IllegalStateException("Rain wing not ready");
        for (var position : BlockPos.betweenClosed(base.offset(WEST, 1, NORTH),
                base.offset(WEST + WIDTH - 1, ROOF, NORTH + WIDTH - 1))) {
            if (!level.getBlockState(position).isAir())
                throw new IllegalStateException("Rain wing is already occupied");
        }

        paving(level, base);
        var line = new LinkedHashSet<BlockPos>();
        for (int x = 16; x <= 27; x++) line.add(base.offset(x, -1, MANIFOLD_Z));
        for (int i = 0; i < PRIME_MB.length; i++) {
            BlockPos foot = footing(base, i);
            level.setBlockAndUpdate(foot, SURGE_TANK.get().defaultBlockState());
            for (int course = 1; course <= COURSES; course++)
                level.setBlockAndUpdate(foot.above(course), RISER_GLASS.get().defaultBlockState());
            line.add(foot.below());
            int mid = base.getZ() + MANIFOLD_Z;
            int step = Integer.signum(mid - foot.getZ());
            for (int z = foot.getZ(); z != mid; z += step) {
                line.add(new BlockPos(foot.getX(), base.getY() - 1, z));
                if (z != foot.getZ()) level.setBlockAndUpdate(new BlockPos(foot.getX(), base.getY(), z),
                        SERVICE_DECK.get().defaultBlockState());
            }
            roof(level, foot.above(COURSES + 1));
        }
        var pipe = FLUID_PIPE.get().defaultBlockState();
        for (var p : line)
            level.setBlockAndUpdate(p, FluidPipeBlock.connections(level, p, pipe, line));
        prime(level, base);
    }

    private static void prime(ServerLevel level, BlockPos base) {
        try (var tx = Transaction.openRoot()) {
            for (int i = 0; i < PRIME_MB.length; i++) {
                var at = footing(base, i);
                var inlet = level.getCapability(Capabilities.Fluid.BLOCK, at, Direction.DOWN);
                int amount = Math.min(PRIME_MB[i], TowerHead.capacity(COURSES));
                if (inlet == null || inlet.insert(0, FluidResource.of(Fluids.WATER), amount, tx) != amount)
                    throw new IllegalStateException("Unable to prime tower " + i);
            }
            tx.commit();
        }
    }

    /// Each short branch falls into the wide east/west gutter. No tile
    /// changes ownership, even where four roofs share an edge.
    private static void roof(ServerLevel level, BlockPos outlet) {
        level.setBlockAndUpdate(outlet, RAIN_CROWN.get().defaultBlockState());
        BlockState trough = RAIN_TROUGH.get().defaultBlockState();
        for (int index = 0; index < RainDeck.AREA; index++) {
            if (index == RainDeck.CENTER) continue;
            int x = RainDeck.x(index), z = RainDeck.z(index);
            Direction down = z < 0 ? Direction.SOUTH : z > 0 ? Direction.NORTH
                    : x < 0 ? Direction.EAST : Direction.WEST;
            level.setBlockAndUpdate(outlet.offset(x, 0, z), trough.setValue(RainTroughBlock.FACING, down));
        }
    }

    private static void paving(ServerLevel level, BlockPos base) {
        var steel = MILL_FLOOR.get().defaultBlockState();
        var tile = BAY_PANEL.get().defaultBlockState();
        var grille = SERVICE_DECK.get().defaultBlockState();
        var lens = INSET_LAMP.get().defaultBlockState().setValue(WorkLampBlock.FACING, Direction.UP);
        for (int x = 16; x <= 33; x++) for (int z = 13; z <= 32; z++) {
            var floor = steel;
            if (x < 18 && z >= 14 && z < 32 || x >= 20 && x < 30 && (z == 16 || z == 17 || z == 28 || z == 29))
                floor = tile.setValue(BayPanelBlock.CORNER, BayPanelBlock.grid(x, z));
            if (x >= 18 && x <= 27 && z == MANIFOLD_Z) floor = grille;
            if ((x == 18 || x == 31) && (z == 15 || z == 22 || z == 30)
                    || (x == 21 || x == 28) && (z == 20 || z == 25)) floor = lens;
            if (floor != steel) level.setBlockAndUpdate(base.offset(x, 0, z), floor);
        }
    }
}
