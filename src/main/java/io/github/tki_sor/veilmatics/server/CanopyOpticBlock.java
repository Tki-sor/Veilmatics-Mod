package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.Coppice;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/// A matching pair of fittings: the prism above a cutter takes a moon
/// generator's output, and hoods over individual beds draw through that
/// cutter's real root joints. Neither fitting has a ticker or energy store.
public final class CanopyOpticBlock extends Block implements PowerProbeItem.LocalReadout {
    public static final BooleanProperty HUB = BlockStateProperties.ATTACHED;
    private static final VoxelShape PRISM = Block.box(1, 0, 1, 15, 10, 15);
    private static final VoxelShape SHADE = Block.box(1, 0, 1, 15, 5, 15);

    public CanopyOpticBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(HUB, false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(HUB);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(HUB) ? PRISM : SHADE;
    }

    @Override protected boolean propagatesSkylightDown(BlockState state) { return true; }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var below = context.getLevel().getBlockState(context.getClickedPos().below());
        return defaultBlockState().setValue(HUB, below.getBlock() instanceof CoppiceMillBlock);
    }

    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks,
            BlockPos pos, Direction side, BlockPos other, BlockState neighbor, RandomSource random) {
        return side == Direction.DOWN ? state.setValue(HUB, neighbor.getBlock() instanceof CoppiceMillBlock) : state;
    }

    static boolean fitted(Level level, BlockPos seat, boolean hub) {
        var state = PowerCableBlock.loaded(level, seat);
        return state != null && state.getBlock() instanceof CanopyOpticBlock && state.getValue(HUB) == hub;
    }

    /// Resolve orientation without simulating a draw: a meter never ejects a
    /// cell and a full outlet may sit through a whole night without payment.
    static boolean linked(ServerLevel level, BlockPos driver) {
        if (!fitted(level, driver, true) || !level.isAreaLoaded(driver, 1) || level.hasNeighborSignal(driver))
            return false;
        for (var face : Direction.Plane.HORIZONTAL) if (socket(level, driver, face)) return true;
        return false;
    }

    private static boolean socket(ServerLevel level, BlockPos driver, Direction face) {
        var source = driver.relative(face);
        if (!PowerCableBlock.activePosition(level, source)) return false;
        var state = level.getBlockState(source);
        return state.getBlock() instanceof MoonCellGeneratorBlock
                && PowerCableBlock.supplyPort(level, source, state, face);
    }

    /// A shaded bed replaces one ordinary window, never a second copy
    /// of it. The final window may cost less than one bed's normal pulse.
    static int draw(ServerLevel level, BlockPos driver, int count, int balance) {
        if (count <= 0 || balance <= 0 || !linked(level, driver)) return 0;
        int rate = count * Coppice.WINDOW_J;
        int limit = Math.min(balance, rate);
        int supplied = 0;
        for (var face : Direction.Plane.HORIZONTAL) {
            if (!socket(level, driver, face)) continue;
            supplied += PowerCableBlock.transfer(level, driver, face, limit - supplied, rate, true);
            if (supplied >= limit || !fitted(level, driver, true)) break;
        }
        return supplied;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var base = pos.below();
        var seat = PowerCableBlock.loaded(level, base);
        if (seat != null && seat.getBlock() instanceof CoppiceMillBlock) {
            if (level.hasNeighborSignal(pos)) return Component.translatable(CoppiceMillBlock.KEY + "optic.paused");
            if (!linked(level, pos)) return Component.translatable(CoppiceMillBlock.KEY + "optic.socket");
            return CoppiceMillBlock.detail(CoppiceMillBlock.exposure(level, base));
        }
        if (seat != null && seat.getBlock() instanceof CoppiceBedBlock) {
            var grove = CoppiceBedBlock.ORCHARD.read(level, base);
            if (grove.active() && grove.owner() != null)
                return Component.translatable(CoppiceMillBlock.KEY +
                        (linked(level, grove.owner().above()) ? "optic.joined" : "optic.missing"));
        }
        return Component.translatable(CoppiceMillBlock.KEY + "optic.mount");
    }
}
