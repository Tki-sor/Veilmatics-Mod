package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.HotBlast;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// One refractory course. Sections carry no items, power, timer or machine data.
/// The topmost throat always lines up with the single storage block above it.
public final class BlastSectionBlock extends Block implements PowerProbeItem.LocalReadout {
    public static final IntegerProperty COURSE = IntegerProperty.create("course", 1, HotBlast.MAX);
    public static final BooleanProperty CROWN = BooleanProperty.create("crown");
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    private static final VoxelShape[] SHELL = {
            shell(1), shell(2), shell(3)
    };

    public BlastSectionBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(COURSE, 1).setValue(CROWN, true).setValue(LIT, false));
    }

    private static VoxelShape shell(int inset) {
        return Shapes.or(box(inset - 1, 0, inset - 1, 17 - inset, 2, 17 - inset),
                box(inset, 2, inset, 16 - inset, 14, 16 - inset),
                box(inset - 1, 14, inset - 1, 17 - inset, 16, 17 - inset));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(COURSE, CROWN, LIT);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return SHELL[state.getValue(COURSE) - 1];
    }

    public static @Nullable BlockPos foot(BlockGetter world, BlockPos pos) {
        for (int i = 1; i <= HotBlast.MAX; ++i) {
            var at = pos.below(i);
            var block = world.getBlockState(at).getBlock();
            if (block instanceof BlastFoundryBlock) return at;
            if (!(block instanceof BlastSectionBlock)) break;
        }
        return null;
    }

    @Override public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        return preview(context.getLevel(), context.getClickedPos());
    }

    public @Nullable BlockState preview(BlockGetter world, BlockPos pos) {
        var base = foot(world, pos);
        return base == null ? null : defaultBlockState().setValue(COURSE, pos.getY() - base.getY())
                .setValue(CROWN, !world.getBlockState(pos.above()).is(this));
    }

    @Override protected boolean canSurvive(BlockState state, LevelReader world, BlockPos pos) {
        return foot(world, pos) != null;
    }

    @Override protected BlockState updateShape(BlockState state, LevelReader world, ScheduledTickAccess ticks,
                                               BlockPos pos, Direction side, BlockPos at, BlockState other, RandomSource rng) {
        if (side == Direction.UP) return state.setValue(CROWN, !other.is(this));
        if (side != Direction.DOWN) return state;
        var base = foot(world, pos);
        if (base == null) return Blocks.AIR.defaultBlockState();
        return state.setValue(COURSE, pos.getY() - base.getY());
    }

    static void light(ServerLevel level, BlockPos base, int height, boolean running) {
        // Client-only hot seams change on the edge, not once per frame or pour.
        for (int i = 1; i <= Math.min(HotBlast.MAX, height); i++) {
            var at = base.above(i);
            var state = level.getBlockState(at);
            if (!(state.getBlock() instanceof BlastSectionBlock)) break;
            if (state.getValue(LIT) != running)
                level.setBlock(at, state.setValue(LIT, running), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
        }
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var base = foot(level, pos);
        if (base == null) return Component.translatable(BlastFoundryBlock.KEY + "missing");
        var head = level.getBlockState(base);
        return ((BlastFoundryBlock) head.getBlock()).readStatus(level, base, head);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                          BlockHitResult hit) {
        if (level instanceof ServerLevel server)
            player.sendOverlayMessage(readStatus(server, pos, state));
        return InteractionResult.SUCCESS;
    }
}
