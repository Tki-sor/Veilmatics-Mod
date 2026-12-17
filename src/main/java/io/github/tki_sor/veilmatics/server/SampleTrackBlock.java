package io.github.tki_sor.veilmatics.server;

import static net.minecraft.world.level.block.PipeBlock.PROPERTY_BY_DIRECTION;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

import java.util.Locale;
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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/// Passive transfer shoes, not inventories. The single indexing head owns
/// each carriage, including while it travels vertically or rounds a bend.
public final class SampleTrackBlock extends Block implements PowerProbeItem.LocalReadout {
    static final int LIMIT = 16, REACH = 8;
    static final PlantShape BANK = new PlantShape(LIMIT, REACH,
            s -> s.getBlock() instanceof SampleCarouselBlock,
            s -> s.getBlock() instanceof SampleTrackBlock,
            (a, face, b) -> !(a.getBlock() instanceof SampleCarouselBlock) || face.getAxis().isHorizontal());
    private static final VoxelShape[] PROFILES = profiles();
    private static final String KEY = "status.veilmatics.sample_track.";

    private static VoxelShape[] profiles() {
        var cases = new VoxelShape[64];
        var hub = Block.box(4, 0, 4, 12, 6.25, 12);
        for (int mask = 0; mask < cases.length; mask++) {
            VoxelShape shape = hub;
            for (var d : Direction.values()) {
                if ((mask & 1 << d.get3DDataValue()) == 0) continue;
                if (d == Direction.UP) shape = Shapes.or(shape, Block.box(4, 6, 4, 12, 16, 12));
                else if (d != Direction.DOWN) {
                    int x = d.getStepX() * 4, z = d.getStepZ() * 4;
                    shape = Shapes.or(shape, Block.box(4+x, 3.25, 4+z, 12+x, 6.25, 12+z));
                }
            }
            cases[mask] = shape.optimize();
        }
        return cases;
    }

    public SampleTrackBlock(Properties properties) {
        super(properties);
        var single = defaultBlockState();
        for (var port : PROPERTY_BY_DIRECTION.values()) single = single.setValue(port, false);
        registerDefaultState(single);
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(DOWN, UP, NORTH, SOUTH, WEST, EAST);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        int mask = 0;
        for (var entry : PROPERTY_BY_DIRECTION.entrySet())
            if (state.getValue(entry.getValue())) mask |= 1 << entry.getKey().get3DDataValue();
        return PROFILES[mask];
    }

    static boolean joint(Direction side, BlockState other) {
        return other.getBlock() instanceof SampleTrackBlock
                || side.getAxis().isHorizontal() && BeltSeam.sample(other);
    }

    public static BlockState connect(Level world, BlockPos pos, BlockState state) {
        for (var entry : PROPERTY_BY_DIRECTION.entrySet()) {
            var other = PowerCableBlock.loaded(world, pos.relative(entry.getKey()));
            state = state.setValue(entry.getValue(), other != null && joint(entry.getKey(), other));
        }
        return state;
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return connect(context.getLevel(), context.getClickedPos(), defaultBlockState());
    }

    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks,
            BlockPos pos, Direction side, BlockPos other, BlockState neighbor, RandomSource random) {
        return state.setValue(PROPERTY_BY_DIRECTION.get(side), joint(side, neighbor));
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
        if (!old.is(this)) BANK.changed(level, pos);
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        BANK.changed(level, pos);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                         BlockHitResult hit) {
        if (player instanceof ServerPlayer actor && level instanceof ServerLevel server)
            actor.sendOverlayMessage(readStatus(server, pos, state));
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var view = BANK.read(level, pos);
        if (view.active() && view.owner() != null
                && TransportBlockEntity.present(level, view.owner()) instanceof SampleCarouselEntity head)
            return Component.translatable(KEY + "ready", view.parts().size(), LIMIT,
                    head.stationCount(level), head.moving());
        return Component.translatable(KEY + view.status().name().toLowerCase(Locale.ROOT));
    }
}
