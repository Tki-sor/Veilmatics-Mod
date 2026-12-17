package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/// A rail terminus with a real drop well, never a pickup jaw.
public final class AssemblyOutfeedBlock extends KitTrussBlock implements EntityBlock {
    public static final BooleanProperty AWAY = BooleanProperty.create("away"), BELT = BooleanProperty.create("belt");
    private static final VoxelShape COLLAR = Shapes.or(box(1, 2, 2, 4, 10, 14),
            box(12, 2, 2, 15, 10, 14), box(4, 2, 2, 12, 5, 4), box(4, 2, 12, 12, 5, 14));
    public AssemblyOutfeedBlock(Properties p) {
        super(p, true);
        registerDefaultState(defaultBlockState().setValue(AWAY, false).setValue(BELT,false));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(AWAY,BELT);
    }
    @Override public AssemblyOutfeedEntity newBlockEntity(BlockPos p, BlockState s) { return new AssemblyOutfeedEntity(p, s); }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos p, CollisionContext c) {
        return Shapes.or(super.getShape(s, level, p, c), COLLAR);
    }
    @Override protected void tick(BlockState s, ServerLevel level, BlockPos p, RandomSource r) {
        super.tick(s, level, p, r);
        if (level.getBlockEntity(p) instanceof AssemblyOutfeedEntity end) end.advance(level);
    }
    @Override public Component readStatus(ServerLevel l, BlockPos p, BlockState s) {
        if (l.getBlockEntity(p) instanceof AssemblyOutfeedEntity end) return end.read(l);
        return super.readStatus(l, p, s);
    }
}
