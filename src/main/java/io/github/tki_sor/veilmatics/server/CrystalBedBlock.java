package io.github.tki_sor.veilmatics.server;

import static net.minecraft.world.level.block.PipeBlock.PROPERTY_BY_DIRECTION;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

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

/// Each sealed bed contains a permanent seed. The retort owns the liquid,
/// the energy credit and the harvest. Detached beds carry no inventory.
public final class CrystalBedBlock extends Block implements PowerProbeItem.LocalReadout {
    public static final int LIMIT = 16, REACH = 8;
    public static final PlantShape GARDEN = new PlantShape(LIMIT, REACH,
            state -> state.getBlock() instanceof CrystalRetortBlock,
            state -> state.getBlock() instanceof CrystalBedBlock, (from, face, to) -> true);
    private static final VoxelShape CASE = Shapes.or(
            Block.box(1, 0, 1, 15, 4, 15), Block.box(2, 4, 2, 14, 13, 14),
            Block.box(5, 13, 5, 11, 15, 11));

    public CrystalBedBlock(BlockBehaviour.Properties properties) {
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
        return other.getBlock() instanceof CrystalBedBlock || other.getBlock() instanceof CrystalRetortBlock;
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
        if (!old.is(this)) GARDEN.changed(level, pos);
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        GARDEN.changed(level, pos);
    }

    /// The lower three bits belong to the condenser and the cut stroke.
    static int layout(Level level, BlockPos pos) {
        var garden = GARDEN.read(level, pos);
        int size = switch (garden.status()) {
            case EMPTY -> 0;
            case READY -> garden.parts().size();
            case UNBOUND -> LIMIT + 1;
            case CONFLICT -> LIMIT + 2;
            case UNLOADED -> LIMIT + 3;
            case TOO_LARGE -> LIMIT + 4;
        };
        return size << 3;
    }

    public static int count(int program) {
        int size = program >>> 3;
        return size <= LIMIT ? size : 0;
    }

    public static boolean broken(int program) { return program >>> 3 > LIMIT; }

    public static Component problem(int program) {
        return Component.translatable("status.veilmatics.crystal_bed.fault." + ((program >>> 3) - LIMIT));
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                         BlockHitResult hit) {
        if (player instanceof ServerPlayer actor && level instanceof ServerLevel server) {
            var owner = GARDEN.read(level, pos).owner();
            if (player.isSecondaryUseActive() || owner == null || !MachinePortsMenu.open(actor, owner))
                actor.sendOverlayMessage(readStatus(server, pos, state));
        }
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var garden = GARDEN.read(level, pos);
        if (!garden.active() || garden.owner() == null) return problem(layout(level, pos));
        var core = level.getBlockState(garden.owner());
        return ((CrystalRetortBlock) core.getBlock()).readStatus(level, garden.owner(), core);
    }
}
