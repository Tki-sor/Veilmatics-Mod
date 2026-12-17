package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/// A tool on the pickup itself, not a second assembly controller. Its bin
/// remains an ordinary pickup and is accessible after removing the head.
public final class PreassemblyHeadBlock extends KitTrussBlock implements EntityBlock {
    private static final VoxelShape PLATEN = Shapes.or(
            box(1, 3, 10, 5.5, 12, 15), box(5.5, 3, 10, 10.5, 6.25, 15), box(10.5, 3, 10, 15, 9, 15));

    public PreassemblyHeadBlock(Properties properties) { super(properties, true); }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return Shapes.or(super.getShape(state, world, pos, context), PLATEN);
    }

    @Override public PreassemblyHeadEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new PreassemblyHeadEntity(pos, state);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        super.tick(state, level, pos, random);
        if (level.getBlockEntity(pos) instanceof PreassemblyHeadEntity tool) tool.expire(level);
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var rail = SHAPE.read(level, pos);
        if (!rail.active()) return KitReach.describe(level, rail);
        if (level.hasNeighborSignal(pos)) return Component.translatable("status.veilmatics.preassembly.off");
        if (!PickSheet.stockroom(level, pos.below()))
            return Component.translatable("status.veilmatics.preassembly.bin");
        return level.getBlockEntity(pos) instanceof PreassemblyHeadEntity tool
                ? tool.read(level) : super.readStatus(level, pos, state);
    }
}
