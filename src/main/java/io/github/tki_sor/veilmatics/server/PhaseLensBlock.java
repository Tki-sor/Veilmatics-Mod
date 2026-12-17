package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/// A second, contact-only optical path. The bench owns all timing, inventory and
/// paid work. Removing the lens cannot clear, duplicate or complete a sample.
public final class PhaseLensBlock extends Block {
    public static final int WATTS = 2_000;
    private static final VoxelShape HOOD = Block.box(1, 0, 1, 15, 9, 15);

    public PhaseLensBlock(Properties properties) {
        super(properties);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos,
                                            CollisionContext context) {
        return HOOD;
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
