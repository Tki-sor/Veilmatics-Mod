package io.github.tki_sor.veilmatics.server;

import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.redstone.ExperimentalRedstoneUtils;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// The contact faces the observed transport. The opposite terminal rings once per completed lot.
public final class TallyCounterBlock extends BaseEntityBlock implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
    private static final String STATUS = "status.veilmatics.tally_counter.";
    private static final Map<Direction, VoxelShape> CASES = Shapes.rotateHorizontal(Shapes.or(
            box(2, 0, 3, 14, 3, 14), box(1, 3, 3, 15, 8, 14), box(1, 8, 3, 15, 10, 12),
            box(1, 10, 4, 15, 12, 10), box(5, 4, 0, 11, 9, 3), box(5, 1, 14, 11, 4, 16)));

    public TallyCounterBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(POWERED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, POWERED);
    }

    @Override
    public TallyCounterEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new TallyCounterEntity(pos, state);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return CASES.get(state.getValue(FACING));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        var side = context.getClickedFace();
        var facing = side.getAxis().isHorizontal() && !context.replacingClickedOnBlock()
                ? side.getOpposite() : context.getHorizontalDirection();
        return defaultBlockState().setValue(FACING, facing);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel server && (!old.is(this) || old.getValue(FACING) != state.getValue(FACING))) {
            TallyCounterEntity.reconnect(server, pos, state);
            if (old.is(this) && old.getValue(POWERED)) ring(server, pos, old.getValue(FACING));
        }
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!(TransportBlockEntity.present(level, pos) instanceof TallyCounterEntity meter)) return;
        boolean powered = meter.powered(level.getGameTime());
        boolean dirty = meter.consumeChange();
        if (powered) level.scheduleTick(pos, this, 1);
        if (powered != state.getValue(POWERED)) {
            if (!level.setBlock(pos, state.setValue(POWERED, powered), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)) return;
            ring(level, pos, state.getValue(FACING));
        } else if (dirty) {
            level.sendBlockUpdated(pos, state, state, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
        } else return;
        ComparatorOutput.updateTransport(level, pos, this);
    }

    private void ring(ServerLevel level, BlockPos pos, Direction contact) {
        var back = contact.getOpposite();
        var output = pos.relative(back);
        if (!level.isLoaded(output)) return;
        var orientation = ExperimentalRedstoneUtils.initialOrientation(level, back, null);
        level.neighborChanged(output, this, orientation);
        if (level.isAreaLoaded(output, 1)) level.updateNeighborsAtExceptFromFacing(output, this, contact, orientation);
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        super.affectNeighborsAfterRemoval(state, level, pos, moved);
        if (state.getValue(POWERED)) ring(level, pos, state.getValue(FACING));
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        return level.getBlockEntity(pos) instanceof TallyCounterEntity meter ? meter.signal() : 0;
    }

    @Override
    protected boolean isSignalSource(BlockState state) { return true; }

    @Override
    protected boolean shouldRedstoneWireConnectTo(BlockState state, BlockGetter level, BlockPos pos,
                                                  @Nullable Direction direction) {
        return direction == state.getValue(FACING);
    }

    @Override
    protected int ownSignal(BlockState state, BlockGetter level, BlockPos pos) {
        return state.getValue(POWERED) ? 15 : 0;
    }

    @Override
    protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return direction == state.getValue(FACING) ? ownSignal(state, level, pos) : 0;
    }

    @Override
    protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return getSignal(state, level, pos, direction);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                          Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || stack.getItem() instanceof PowerProbeItem) return InteractionResult.PASS;
        boolean top = hit.getDirection() == Direction.UP;
        if (!stack.isEmpty() && (!top || player.isSecondaryUseActive())) return InteractionResult.PASS;
        boolean reset = top && player.isSecondaryUseActive() && stack.isEmpty() && player.getOffhandItem().isEmpty();
        if (player.isSecondaryUseActive() && !reset) return InteractionResult.PASS;
        if (!player.isAlive() || player.isSpectator() || !player.isWithinBlockInteractionRange(pos, 0)
                || !level.mayInteract(player, pos) || top && !player.mayBuild()) return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            if (player.level() != server || !PowerCableBlock.activePosition(server, pos)
                    || PowerCableBlock.loaded(server, pos) != state
                    || !(TransportBlockEntity.present(server, pos) instanceof TallyCounterEntity meter))
                return InteractionResult.FAIL;
            if (top) meter.adjust(server, player.getMainHandItem(), reset);
            player.sendOverlayMessage(readStatus(server, pos, state));
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        if (!(TransportBlockEntity.present(level, pos) instanceof TallyCounterEntity meter))
            return Component.translatable(STATUS + "detached");
        boolean connected = TransportBlockEntity.present(level, pos.relative(state.getValue(FACING)))
                instanceof TransportBlockEntity;
        var id = meter.sample();
        var item = id == null ? null : BuiltInRegistries.ITEM.getValue(id);
        var filter = id == null ? Component.translatable(STATUS + "all")
                : item == null || item == Items.AIR ? Component.literal(id.toString())
                : item.getDefaultInstance().getHoverName();
        var progress = meter.lot() == 0 ? Component.translatable(STATUS + "free")
                : Component.translatable(STATUS + "lot", meter.position(), meter.lot());
        return Component.translatable(STATUS + (connected ? "count" : "offline"), filter, meter.total(), progress);
    }
}
