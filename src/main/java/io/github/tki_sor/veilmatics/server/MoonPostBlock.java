package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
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
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/// One reversible optical terminal. Boxes sit directly behind the lens, so a
/// vertical skylight or a beam through a wall needs no horizontal surrogate.
public final class MoonPostBlock extends BaseEntityBlock implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;
    public static final BooleanProperty RECEIVING = BooleanProperty.create("receiving");
    private static final VoxelShape[] BODY = new VoxelShape[6];

    static {
        for (var face : Direction.values()) {
            int x = face.getStepX(), y = face.getStepY(), z = face.getStepZ();
            BODY[face.ordinal()] = Shapes.or(box(1, 1, 1, 15, 15, 15),
                    box(4 - 4 * x, 4 - 4 * y, 4 - 4 * z, 12 - 4 * x, 12 - 4 * y, 12 - 4 * z),
                    box(4 + 4 * x, 4 + 4 * y, 4 + 4 * z, 12 + 4 * x, 12 + 4 * y, 12 + 4 * z));
        }
    }

    public MoonPostBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(RECEIVING, false));
    }

    public static boolean store(BlockState state) {
        return WorksCrateBlock.accepts(state) || state.is(ContentRegistry.PALLET_RACK.get());
    }

    @Override public MoonPostEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new MoonPostEntity(pos, state);
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, RECEIVING);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return BODY[state.getValue(FACING).ordinal()];
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var pos = context.getClickedPos();
        var face = context.getClickedFace();
        var path = MoonPath.follow(context.getLevel(), pos, face);
        return defaultBlockState().setValue(FACING, face).setValue(RECEIVING, path.result() == MoonPath.Result.SEND);
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!(TransportBlockEntity.present(level, pos) instanceof MoonPostEntity post)) return;
        int delay = post.step(level);
        if (delay > 0 && !post.isRemoved()) level.scheduleTick(pos, this, delay);
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return TransportBlockEntity.present(level, pos) instanceof MoonPostEntity post
                ? post.readout(level) : Component.translatable("status.veilmatics.power_probe.unloaded");
    }

    @Override protected InteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos,
                                                    Player player, InteractionHand hand, BlockHitResult hit) {
        boolean cell = held.is(ContentRegistry.MOON_CELL.get()) || held.is(ContentRegistry.CHARGED_MOON_CELL.get());
        if (hand != InteractionHand.MAIN_HAND || !held.isEmpty() && !cell) return InteractionResult.PASS;
        boolean edit = player.isSecondaryUseActive();
        if (!TransportBlock.canUseTransport(level, pos, player, cell || edit) || !pos.equals(hit.getBlockPos()))
            return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            if (!(TransportBlockEntity.present(server, pos) instanceof MoonPostEntity post)
                    || post.getBlockState() != state || !level.isAreaLoaded(pos, 2))
                return InteractionResult.FAIL;
            var face = hit.getDirection();
            if (cell) {
                player.sendOverlayMessage(post.aimCell(server, face));
            } else if (edit && post.laden()) {
                player.sendOverlayMessage(post.recall(server));
            } else {
                if (edit) {
                    var next = face == state.getValue(FACING) ? state.cycle(RECEIVING) : state.setValue(FACING, face);
                    if (!level.setBlock(pos, next, UPDATE_ALL)) return InteractionResult.FAIL;
                    post.adjusted(server);
                }
                player.sendOverlayMessage(post.readout(server));
            }
        }
        return InteractionResult.SUCCESS;
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction face) {
        return level.getBlockEntity(pos) instanceof MoonPostEntity post ? post.signal(level.getGameTime()) : 0;
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        ComparatorOutput.updateTransport(level, pos, this);
    }
}
