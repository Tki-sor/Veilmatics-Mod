package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// A second, contact-only optical path. The bench owns all timing, inventory and
/// paid work. Removing the lens cannot clear, duplicate or complete a sample.
public final class PhaseLensBlock extends Block implements PowerProbeItem.LocalReadout {
    public static final int WATTS = 2_000;
    private static final VoxelShape HOOD = Block.box(1, 0, 1, 15, 9, 15);

    public PhaseLensBlock(Properties properties) {
        super(properties);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos,
                                            CollisionContext context) {
        return HOOD;
    }

    private static final String KEY = "status.veilmatics.phase_lens.";

    public record Reading(int mode, Component head, @Nullable Component branches) {}

    /// A bench pays first; only its unmet balance can reach the optical branch.
    /// Never test-draw from a generator just to explain a paused or partial stroke.
    public static Reading inspect(Level level, BlockPos pos) {
        var base = pos.below();
        var state = PowerCableBlock.loaded(level, base);
        if (state == null) return unloaded();
        if (!(state.getBlock() instanceof IndustrialAnalyzerBlock)) {
            return new Reading(ProcessBuffer.NO_STOCK, Component.translatable(KEY + "seat"), null);
        }
        if (!(level.getBlockEntity(base) instanceof AnalyzerEntity bench)) return unloaded();
        boolean present = false, connected = false;
        for (var face : Direction.Plane.HORIZONTAL) {
            var source = pos.relative(face);
            var neighbor = PowerCableBlock.loaded(level, source);
            if (neighbor == null) return unloaded();
            if (!(neighbor.getBlock() instanceof MoonCellGeneratorBlock)) continue;
            present = true;
            if (level instanceof ServerLevel server) {
                if (!PowerCableBlock.activePosition(server, source)) return unloaded();
                connected |= PowerCableBlock.supplyPort(level, source, neighbor, face);
            } else if (level.getBlockEntity(source) instanceof MoonArmature rotor) {
                connected |= rotor.socket() == face.getOpposite();
            } else return unloaded();
        }
        if (bench.mode() == AnalyzerEntity.Mode.UNLOADED) return unloaded();
        long now = level.getGameTime();
        int total = bench.inputAt(now), lunar = bench.phaseAt(now);
        var split = total == 0 ? null : Component.translatable(KEY + "split",
                EngineeringUnits.power(total - lunar), EngineeringUnits.power(lunar));
        if (level.hasNeighborSignal(pos))
            return new Reading(ProcessBuffer.PAUSED, Component.translatable(KEY + "signal"), split);
        if (!connected)
            return new Reading(ProcessBuffer.UNPOWERED, Component.translatable(KEY + (present ? "align" : "place")), split);
        if (bench.mode() == AnalyzerEntity.Mode.OFFLINE || bench.starvedAt(now) && lunar == 0)
            return new Reading(ProcessBuffer.UNPOWERED, Component.translatable(KEY + "supply"), split);
        if (total == 0) return new Reading(ProcessBuffer.IDLE, Component.translatable(KEY + "coupled"), null);
        String status = !bench.starvedAt(now) ? "running" : total == lunar ? "base" : "limited";
        return new Reading(ProcessBuffer.RUNNING, Component.translatable(KEY + status, bench.percentAt(now)), split);
    }

    private static Reading unloaded() {
        return new Reading(ProcessBuffer.PAUSED,
                Component.translatable("status.veilmatics.industrial_analyzer.unloaded"), null);
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var reading = inspect(level, pos);
        return reading.branches() == null ? reading.head()
                : reading.head().copy().append("　").append(reading.branches());
    }

    /// This is a moon-cell coupler, not a second unrestricted cable socket.
    /// The output still goes through the generator's normal per-window dispatch,
    /// so a spent shell, shared governor and fractional final bill are respected.
    static int draw(ServerLevel level, BlockPos pos, int balance) {
        if (balance <= 0 || !(level.getBlockState(pos).getBlock() instanceof PhaseLensBlock)
                || level.hasNeighborSignal(pos)) return 0;
        int limit = Math.min(WATTS / 2, balance);
        int drawn = 0;
        for (var face : Direction.Plane.HORIZONTAL) {
            var source = pos.relative(face);
            if (!PowerCableBlock.activePosition(level, source)) continue;
            var state = level.getBlockState(source);
            if (!(state.getBlock() instanceof MoonCellGeneratorBlock)
                    || !PowerCableBlock.supplyPort(level, source, state, face)) continue;
            drawn += PowerCableBlock.transfer(level, pos, face, limit - drawn, WATTS / 2, true);
            if (drawn == limit) break;
        }
        return drawn;
    }
}
