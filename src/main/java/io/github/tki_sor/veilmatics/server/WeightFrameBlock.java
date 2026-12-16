package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.GravityRule;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// A through frame has four open uprights. Only the last section carries
/// sheaves. A pinned stop protects everything below it until released locally.
public final class WeightFrameBlock extends Block implements PowerProbeItem.LocalReadout {
    public static final BooleanProperty HEAD = BooleanProperty.create("head");
    public static final BooleanProperty CATCH = BooleanProperty.create("pinned");
    public static final BooleanProperty OPEN = BooleanProperty.create("released");
    private static final VoxelShape OPEN_FRAME = Shapes.or(
            box(0, 0, 0, 3, 16, 3), box(13, 0, 0, 16, 16, 3),
            box(0, 0, 13, 3, 16, 16), box(13, 0, 13, 16, 16, 16),
            box(0, 0, 0, 16, 2, 16));
    private static final VoxelShape CROWN = Shapes.or(OPEN_FRAME, box(0, 13, 0, 16, 16, 16));

    public WeightFrameBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(HEAD, true).setValue(CATCH, false).setValue(OPEN, false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(HEAD, CATCH, OPEN);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(HEAD) ? CROWN : OPEN_FRAME;
    }

    private static @Nullable BlockPos base(Level level, BlockPos pos) {
        var cursor = pos.mutable();
        for (int i = 1; i <= GravityRule.LEVELS; i++) {
            cursor.move(Direction.DOWN);
            var state = PowerCableBlock.loaded(level, cursor);
            if (state == null) return null;
            if (state.getBlock() instanceof GravityWinchBlock) return cursor.immutable();
            if (!(state.getBlock() instanceof WeightFrameBlock)) return null;
        }
        return null;
    }

    @Override public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        var level = context.getLevel();
        var pos = context.getClickedPos();
        if (base(level, pos) == null) return null;
        return defaultBlockState().setValue(HEAD, !level.getBlockState(pos.above()).is(this));
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
                                     Direction face, BlockPos adjacent, BlockState neighbor, RandomSource random) {
        return face == Direction.UP ? state.setValue(HEAD, !neighbor.is(this)) : state;
    }

    private static void changed(ServerLevel level, BlockPos pos) {
        var base = base(level, pos);
        if (base == null) return;
        var mass = GravityWinchBlock.at(level, base);
        if (mass != null) mass.refresh(level, mass.rack(level));
        GravityWinchBlock.wake(level, base);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel server && !old.is(this)) changed(server, pos);
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        changed(level, pos);
    }

    static boolean released(ServerLevel level, BlockPos pos) {
        return level.isAreaLoaded(pos, PowerDisconnectBlock.SIGNAL_RADIUS) && level.hasNeighborSignal(pos);
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block,
                                   @Nullable Orientation orientation, boolean movedByPiston) {
        if (level instanceof ServerLevel server && state.getValue(CATCH)
                && state.getValue(OPEN) != released(server, pos)) server.scheduleTick(pos, this, 1);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        boolean open = state.getValue(CATCH) && released(level, pos);
        if (state.getValue(OPEN) != open
                && level.setBlock(pos, state.setValue(OPEN, open), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE))
            changed(level, pos);
    }

    @Override public Component readStatus(ServerLevel server, BlockPos pos, BlockState state) {
        var foot = base(server, pos);
        if (foot == null) return Component.translatable(GravityWinchBlock.STATUS + "detached");
        int step = pos.getY() - foot.getY();
        String key = !state.getValue(CATCH) ? "rail" : state.getValue(OPEN) ? "released" : "latched";
        return Component.translatable(GravityWinchBlock.STATUS + key, step,
                EngineeringUnits.energy(step * GravityRule.LEVEL_J));
    }

    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                    Player player, InteractionHand hand, BlockHitResult hit) {
        return stack.isEmpty() ? InteractionResult.TRY_WITH_EMPTY_HAND : InteractionResult.PASS;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (!player.mayBuild() || player.isSpectator() || player.level() != level
                || !player.isWithinBlockInteractionRange(pos, 0) || !level.mayInteract(player, pos))
            return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            if (!PowerCableBlock.activePosition(server, pos) || PowerCableBlock.loaded(server, pos) != state)
                return InteractionResult.FAIL;
            boolean pin = !state.getValue(CATCH);
            var next = state.setValue(CATCH, pin).setValue(OPEN, pin && released(server, pos));
            if (!server.setBlock(pos, next, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)) return InteractionResult.FAIL;
            changed(server, pos);
            player.sendOverlayMessage(readStatus(server, pos, next));
        }
        return InteractionResult.SUCCESS;
    }
}
