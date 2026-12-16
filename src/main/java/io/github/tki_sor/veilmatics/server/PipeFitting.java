package io.github.tki_sor.veilmatics.server;

import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;

/// Shared seat geometry for the static chunk model and the optional, separately
/// placed supports. Never changes a pipe's block state, hydraulic capacity or route.
public enum PipeFitting implements StringRepresentable {
    NONE, SPAN, BAND, FITTING;

    /// Only external seats may be woken by a change two joints away.
    public interface Support {}

    @Override public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }

    public static PipeFitting metal(BlockGetter world, BlockPos pos, BlockState state) {
        if (!(state.getBlock() instanceof FluidPipeBlock)) return NONE;
        int count = 0;
        Direction end = Direction.DOWN;
        for (Direction side : FluidPipeBlock.SIDES) if (state.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side))) {
            end = side;
            count++;
        }
        if (count != 2) return FITTING;
        if (!site(pos, state, end)) return SPAN;
        // Resolve only the adjacent cached span bits. A bend, junction, machine
        // face or a disconnected pipe on either side leaves room for its sleeve.
        return straight(world, pos, end) && straight(world, pos, end.getOpposite()) ? BAND : SPAN;
    }

    private static boolean site(BlockPos pos, BlockState state, Direction end) {
        return state.getValue(FluidPipeBlock.SPAN)
                && (end.getAxis().choose(pos.getX(), pos.getY(), pos.getZ()) & 3) == 2;
    }

    private static boolean straight(BlockGetter world, BlockPos pos, Direction side) {
        var next = pos.relative(side);
        var other = world instanceof Level level ? PowerCableBlock.loaded(level, next) : world.getBlockState(next);
        return other != null && other.getBlock() instanceof FluidPipeBlock && other.getValue(FluidPipeBlock.SPAN)
                && other.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side.getOpposite()));
    }

    /// Adjacent SPAN changes can alter the clamp without changing this block.
    /// Wake only real seats at such sites, never repeat a tick on the pipes.
    static void revisit(Level world, BlockPos pos, BlockState state, Direction side, ScheduledTickAccess ticks) {
        if (world.isClientSide() || !state.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side))
                || !site(pos, state, side)) return;
        for (var radial : FluidPipeBlock.SIDES) {
            if (radial.getAxis() == side.getAxis()) continue;
            var at = pos.relative(radial);
            var other = PowerCableBlock.loaded(world, at);
            if (other != null && other.getBlock() instanceof Support) ticks.scheduleTick(at, other.getBlock(), 1);
        }
    }
}
