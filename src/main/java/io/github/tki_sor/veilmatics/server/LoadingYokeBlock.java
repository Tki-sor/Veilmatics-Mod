package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/// Two half-beams on opposing arms lock their brakes and let one train
/// handle two manifests on the same detector. No new block entity or clock.
public final class LoadingYokeBlock extends Block implements PowerProbeItem.LocalReadout {
    private static final String KEY = "status.veilmatics.loading_yoke.";
    private static final VoxelShape SEAT = box(1, 0, 1, 15, 10, 15);

    public LoadingYokeBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(WaysideLoaderBlock.FACING, Direction.NORTH));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(WaysideLoaderBlock.FACING);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SEAT;
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var lower = context.getLevel().getBlockState(context.getClickedPos().below());
        var f = WaysideLoaderBlock.FACING;
        return defaultBlockState().setValue(f, lower.getBlock() instanceof WaysideLoaderBlock
                ? lower.getValue(f) : context.getHorizontalDirection().getOpposite());
    }

    @Override protected BlockState rotate(BlockState state, Rotation r) {
        return state.setValue(WaysideLoaderBlock.FACING, r.rotate(state.getValue(WaysideLoaderBlock.FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror m) {
        return state.setValue(WaysideLoaderBlock.FACING, m.mirror(state.getValue(WaysideLoaderBlock.FACING)));
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel server) WaysideLoaderBlock.wake(server, pos.below(), 1);
    }

    static boolean coupled(ServerLevel level, BlockPos from, Direction facing) {
        var there = from.relative(facing, 2);
        var a = PowerCableBlock.loaded(level, from.above(2));
        var b = PowerCableBlock.loaded(level, there.above(2));
        var h = PowerCableBlock.loaded(level, there.above());
        var mid = from.relative(facing).above(2);
        var air = PowerCableBlock.loaded(level, mid);
        var f = WaysideLoaderBlock.FACING;
        return a != null && b != null && h != null && air != null
                && a.getBlock() instanceof LoadingYokeBlock && a.getValue(f) == facing
                && b.getBlock() instanceof LoadingYokeBlock && b.getValue(f) == facing.getOpposite()
                && h.getBlock() instanceof WaysideLoaderBlock && h.getValue(f) == facing.getOpposite()
                && air.isAir();
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var base = pos.below(2);
        var f = state.getValue(WaysideLoaderBlock.FACING);
        var head = PowerCableBlock.loaded(level, pos.below());
        if (head == null || !(head.getBlock() instanceof WaysideLoaderBlock) || head.getValue(WaysideLoaderBlock.FACING) != f
                || !(TransportBlockEntity.present(level, base) instanceof ShuttleDockEntity a) || a.face() != f)
            return Component.translatable(KEY + "mount");
        if (!coupled(level, base, f)
                || !(TransportBlockEntity.present(level, base.relative(f, 2)) instanceof ShuttleDockEntity b)
                || b.face() != f.getOpposite())
            return Component.translatable(KEY + "span");
        if (!distinct(a, b)) return Component.translatable(KEY + "filters");
        return Component.translatable(KEY + "paired", a.readout(), b.readout());
    }

    static boolean distinct(ShuttleDockEntity a, ShuttleDockEntity b) {
        return a.ticket() != null && b.ticket() != null && a.ticket() != b.ticket();
    }
}
