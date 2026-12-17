package io.github.tki_sor.veilmatics.server;

import static net.minecraft.world.level.block.PipeBlock.PROPERTY_BY_DIRECTION;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

import io.github.tki_sor.veilmatics.simulation.Coppice;
import java.util.function.UnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/// A passive root tray, made with the sapling already planted. All six
/// joints follow the player-built profile. Only the mill schedules work.
public final class CoppiceBedBlock extends Block implements PowerProbeItem.LocalReadout {
    public static final PlantShape ORCHARD = new PlantShape(Coppice.LIMIT, Coppice.REACH,
            state -> state.getBlock() instanceof CoppiceMillBlock,
            state -> state.getBlock() instanceof CoppiceBedBlock, (from, face, to) -> true);
    private static final VoxelShape CASE = Shapes.or(
            Block.box(0, 0, 0, 16, 4, 16), Block.box(4, 4, 4, 12, 8, 12),
            Block.box(1, 8, 1, 15, 14, 15));

    public CoppiceBedBlock(BlockBehaviour.Properties properties) {
        super(properties);
        var single = defaultBlockState();
        for (var port : PROPERTY_BY_DIRECTION.values()) single = single.setValue(port, false);
        registerDefaultState(single);
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(DOWN, UP, NORTH, SOUTH, WEST, EAST);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return CASE;
    }

    private static boolean joint(BlockState other) {
        return other.getBlock() instanceof CoppiceBedBlock || other.getBlock() instanceof CoppiceMillBlock;
    }

    public static BlockState connect(Level world, BlockPos pos, BlockState state) {
        for (var entry : PROPERTY_BY_DIRECTION.entrySet()) {
            var other = PowerCableBlock.loaded(world, pos.relative(entry.getKey()));
            state = state.setValue(entry.getValue(), other != null && joint(other));
        }
        return state;
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return connect(context.getLevel(), context.getClickedPos(), defaultBlockState());
    }

    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks,
            BlockPos pos, Direction side, BlockPos other, BlockState neighbor, RandomSource random) {
        return state.setValue(PROPERTY_BY_DIRECTION.get(side), joint(neighbor));
    }

    @Override protected BlockState rotate(BlockState state, Rotation turn) {
        return transformed(state, turn::rotate);
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return transformed(state, mirror::mirror);
    }

    private static BlockState transformed(BlockState state, UnaryOperator<Direction> turn) {
        var rotated = state;
        for (var side : Direction.Plane.HORIZONTAL)
            rotated = rotated.setValue(PROPERTY_BY_DIRECTION.get(turn.apply(side)), state.getValue(PROPERTY_BY_DIRECTION.get(side)));
        return rotated;
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (!old.is(this)) ORCHARD.changed(level, pos);
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        ORCHARD.changed(level, pos);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                         BlockHitResult hit) {
        if (player instanceof ServerPlayer actor && level instanceof ServerLevel server) {
            var owner = ORCHARD.read(level, pos).owner();
            if (player.isSecondaryUseActive() || owner == null || !MachinePortsMenu.open(actor, owner))
                actor.sendOverlayMessage(readStatus(server, pos, state));
        }
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return CoppiceMillBlock.detail(CoppiceMillBlock.exposure(level, pos));
    }
}
