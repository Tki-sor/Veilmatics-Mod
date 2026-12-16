package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.CamScore;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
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
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// A count-driven sequencer. Facing the clock lug, the turquoise follower is on the
/// left, brass on the right. The rear terminal is a separate, dominant home switch.
public final class CamDrumBlock extends BaseEntityBlock implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty JADE = BooleanProperty.create("jade");
    public static final BooleanProperty BRASS = BooleanProperty.create("brass");
    private static final Map<Direction, VoxelShape> CASES = Shapes.rotateHorizontal(Shapes.or(
            box(1, 0, 1.5, 15, 5, 14.5), box(1, 5, 3, 15, 11, 13),
            box(0, 3, 5, 16, 9, 11), box(5, 1, 0, 11, 5, 16)));

    public CamDrumBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH)
                .setValue(JADE, false).setValue(BRASS, false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, JADE, BRASS);
    }

    @Override public CamDrumEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CamDrumEntity(pos, state);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return CASES.get(state.getValue(FACING));
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var side = context.getClickedFace();
        return defaultBlockState().setValue(FACING, side.getAxis().isHorizontal() && !context.replacingClickedOnBlock()
                ? side.getOpposite() : context.getHorizontalDirection());
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block changed,
                                               @Nullable Orientation orientation, boolean moved) {
        if (level instanceof ServerLevel server && TransportBlockEntity.present(server, pos) instanceof CamDrumEntity unit)
            unit.sample(server);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (TransportBlockEntity.present(level, pos) instanceof CamDrumEntity unit) unit.tick(level);
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState previous, boolean moved) {
        if (level instanceof ServerLevel server && (!previous.is(this)
                || previous.getValue(FACING) != state.getValue(FACING))) {
            server.scheduleTick(pos, this, 1);
            if (previous.is(this)) notifyPowered(server, pos, previous);
        }
    }

    @Override protected InteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos,
                                                      Player player, InteractionHand hand, BlockHitResult hit) {
        boolean strip = held.is(ContentRegistry.PUNCHED_STRIP.get());
        if (!strip && !(held.is(Items.PAPER) && held.getComponentsPatch().isEmpty()))
            return super.useItemOn(held, state, level, pos, player, hand, hit);
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer actor) || !actor.isAlive() || actor.level() != server
                || !actor.isWithinBlockInteractionRange(pos, 0) || !PowerCableBlock.activePosition(server, pos)
                || !(TransportBlockEntity.present(server, pos) instanceof CamDrumEntity drum)
                || !MachinePorts.permitted(actor, server, pos)) return InteractionResult.FAIL;
        ItemStack actual = actor.getItemInHand(hand);
        if (actual.isEmpty() || !ItemStack.isSameItemSameComponents(actual, held)) return InteractionResult.FAIL;
        if (strip) {
            // This never touches the drive. The receiving player must explicitly fit the
            // drawing in a normal owner-bound menu, with the usual revision check.
            return CamDrumMenu.open(actor, drum, PunchedStripItem.read(actual))
                    ? InteractionResult.SUCCESS : InteractionResult.FAIL;
        }

        var copy = PunchedStripItem.punch(drum.score());
        if (actual.getCount() == 1 && !actor.hasInfiniteMaterials()) {
            actor.setItemInHand(hand, copy);
        } else {
            // Never consume paper if the completed single strip cannot be stowed.
            var inventory = actor.getInventory();
            if ((inventory.getFreeSlot() == -1 && inventory.getSlotWithRemainingSpace(copy) == -1)
                    || !actor.addItem(copy)) {
                actor.sendOverlayMessage(Component.translatable("cam_drum.veilmatics.no_room"));
                return InteractionResult.FAIL;
            }
            actual.consume(1, actor);
        }
        server.playSound(null, pos, SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, SoundSource.BLOCKS, .6f, 1.3f);
        actor.sendOverlayMessage(Component.translatable("cam_drum.veilmatics.copied", drum.score().span()));
        return InteractionResult.SUCCESS;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                          Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (level instanceof ServerLevel server && player instanceof ServerPlayer actor) {
            if (!actor.isAlive() || !actor.isWithinBlockInteractionRange(pos, 0)
                    || !(TransportBlockEntity.present(server, pos) instanceof CamDrumEntity unit))
                return InteractionResult.FAIL;
            if (actor.isSecondaryUseActive()) {
                if (!MachinePorts.permitted(actor, server, pos) || !unit.turn(server)) return InteractionResult.FAIL;
                actor.sendOverlayMessage(readStatus(server, pos, unit.getBlockState()));
            } else if (!CamDrumMenu.open(actor, unit)) return InteractionResult.FAIL;
        }
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        if (!(TransportBlockEntity.present(level, pos) instanceof CamDrumEntity drum)) return getName();
        String kind = drum.reset() ? "hold" : !drum.linked() ? "sleep" : drum.step() < 0 ? "park" : "run";
        int out = (state.getValue(JADE) ? CamScore.LEFT : 0) | (state.getValue(BRASS) ? CamScore.RIGHT : 0);
        return Component.translatable("status.veilmatics.cam_drum." + kind, drum.step() + 1, drum.score().span(),
                Component.translatable("status.veilmatics.cam_drum.drive." + out));
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        return level.getBlockEntity(pos) instanceof CamDrumEntity drum ? drum.step() + 1 : 0;
    }

    @Override protected boolean isSignalSource(BlockState state) { return true; }
    @Override protected boolean shouldRedstoneWireConnectTo(BlockState state, BlockGetter level, BlockPos pos,
                                                            @Nullable Direction direction) {
        return direction != null && direction.getAxis().isHorizontal();
    }

    @Override protected int ownSignal(BlockState state, BlockGetter level, BlockPos pos) {
        return state.getValue(JADE) || state.getValue(BRASS) ? 15 : 0;
    }

    @Override protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        var front = state.getValue(FACING);
        // Direction is the receiving neighbour's look direction, not the output normal.
        if (direction == front.getClockWise() && state.getValue(JADE)) return 15;
        if (direction == front.getCounterClockWise() && state.getValue(BRASS)) return 15;
        return 0;
    }

    @Override protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return getSignal(state, level, pos, direction);
    }

    void publish(ServerLevel level, BlockPos pos, BlockState previous, int driven, boolean moved) {
        var next = previous.setValue(JADE, (driven & CamScore.LEFT) != 0)
                .setValue(BRASS, (driven & CamScore.RIGHT) != 0);
        if (next != previous) {
            if (!level.setBlock(pos, next, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)) return;
            var face = next.getValue(FACING);
            if (previous.getValue(JADE) != next.getValue(JADE)) ring(level, pos, face.getCounterClockWise());
            if (previous.getValue(BRASS) != next.getValue(BRASS)) ring(level, pos, face.getClockWise());
        } else if (moved) level.sendBlockUpdated(pos, previous, next, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
        if (moved) ComparatorOutput.updateTransport(level, pos, this);
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        super.affectNeighborsAfterRemoval(state, level, pos, moved);
        notifyPowered(level, pos, state);
        ComparatorOutput.updateTransport(level, pos, this);
    }

    private void notifyPowered(ServerLevel level, BlockPos pos, BlockState state) {
        var front = state.getValue(FACING);
        if (state.getValue(JADE)) ring(level, pos, front.getCounterClockWise());
        if (state.getValue(BRASS)) ring(level, pos, front.getClockWise());
    }

    private void ring(ServerLevel level, BlockPos pos, Direction side) {
        var output = pos.relative(side);
        if (!level.isLoaded(output)) return;
        var orientation = ExperimentalRedstoneUtils.initialOrientation(level, side, null);
        level.neighborChanged(output, this, orientation);
        if (level.isAreaLoaded(output, 1)) level.updateNeighborsAtExceptFromFacing(output, this, side.getOpposite(), orientation);
    }
}
