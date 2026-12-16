package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.TransferContacts;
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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// Two unidirectional supplies on the shoulders, one load on the nose. There
/// is no charge store: the yoke merely delays searching the fallback circuit.
/// It cannot turn an isolated battery into a source for the other input.
public final class SupplyYokeBlock extends Block implements EnergyBuffer.Host, PowerProbeItem.LocalReadout {
    private static final String STATUS = "status.veilmatics.supply_yoke.";
    private static final java.util.Map<Direction, VoxelShape> SHAPES = Shapes.rotateHorizontal(Shapes.or(
            box(1, 0, 1, 15, 3, 15), box(2, 3, 2, 14, 9, 14),
            box(0, 5, 7, 16, 10, 13), box(5, 5, 0, 11, 10, 3),
            box(2, 9, 3, 14, 12, 13), box(5, 9, 12, 11, 13, 15),
            box(3, 12, 4, 6, 14, 6), box(10, 12, 4, 13, 14, 6)));
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty SECOND = BooleanProperty.create("second");
    public static final BooleanProperty LOCK = BooleanProperty.create("locked");
    public static final IntegerProperty LIVE = IntegerProperty.create("live", 0, 3);

    public SupplyYokeBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH)
                .setValue(SECOND, false).setValue(LOCK, false).setValue(LIVE, 0));
    }

    public static final class ContactSet extends EnergyBuffer {
        private @Nullable TransferContacts meter;
        private TransferContacts.@Nullable Blade first, second;

        ContactSet(BlockPos pos, BlockState state) {
            super(pos, state);
        }

        @Override public void onLoad() {
            super.onLoad();
            if (getLevel() instanceof ServerLevel level && getBlockState().getValue(LIVE) != 0)
                level.scheduleTick(getBlockPos(), getBlockState().getBlock(), 1);
        }

        @Override public void setBlockState(BlockState state) {
            var before = getBlockState();
            super.setBlockState(state);
            if (level == null || !level.isClientSide() || before == state || before.getBlock() != state.getBlock()
                    || !(state.getBlock() instanceof SupplyYokeBlock)) return;
            int live = state.getValue(LIVE);
            int changed = before.getValue(LIVE) ^ live;
            long now = level.getGameTime();
            if ((changed & 1) != 0) first = move(first, now, (live & 1) != 0);
            if ((changed & 2) != 0) second = move(second, now, (live & 2) != 0);
        }

        /// Actuate at the paid contact change, not when the camera next sees it.
        private static TransferContacts.Blade move(TransferContacts.@Nullable Blade blade, long now, boolean closed) {
            if (blade == null) {
                blade = new TransferContacts.Blade();
                blade.sample(now, 0, !closed);
            }
            blade.sample(now, 0, closed);
            return blade;
        }

        public float angle(long tick, float partial, int mask, boolean side) {
            var blade = side ? second : first;
            boolean active = (mask & (side ? 2 : 1)) != 0;
            if (blade == null) return active ? 1 : 0;
            return blade.sample(tick, partial, active);
        }
    }

    @Override public ContactSet newBlockEntity(BlockPos pos, BlockState state) {
        return new ContactSet(pos, state);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, SECOND, LOCK, LIVE);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        if (mirror == Mirror.NONE) return state;
        int mask = state.getValue(LIVE);
        return rotate(state, mirror.getRotation(state.getValue(FACING))).cycle(SECOND)
                .setValue(LIVE, (mask & 1) << 1 | (mask & 2) >> 1);
    }

    static boolean port(BlockState state, Direction face) {
        return face.getAxis().isHorizontal() && face != state.getValue(FACING).getOpposite();
    }

    static Direction inlet(BlockState state, boolean spare) {
        var front = state.getValue(FACING);
        return state.getValue(SECOND) != spare ? front.getClockWise() : front.getCounterClockWise();
    }

    /// Collect only after the generator and all line quotas have committed.
    /// A preview, a failed charge and an idle fallback do not touch the meter.
    static void paid(ServerLevel level, BlockPos pos, BlockState state, BlockPos from, int amount) {
        if (!(TransportBlockEntity.present(level, pos) instanceof ContactSet set)) return;
        if (set.meter == null) set.meter = new TransferContacts();
        boolean second = pos.relative(state.getValue(FACING).getClockWise()).equals(from);
        set.meter.deliver(level.getGameTime(), second, amount);
        if (!level.getBlockTicks().hasScheduledTick(pos, state.getBlock()))
            level.scheduleTick(pos, state.getBlock(), 1);
    }

    private static int read(ServerLevel level, BlockPos pos) {
        return TransportBlockEntity.present(level, pos) instanceof ContactSet set && set.meter != null
                ? set.meter.read(level.getGameTime()) : 0;
    }

    private static int signal(BlockState state) {
        return TransferContacts.signal(state.getValue(LIVE), state.getValue(SECOND));
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        return signal(state);
    }

    @Override
    protected boolean shouldRedstoneWireConnectTo(BlockState state, BlockGetter level, BlockPos pos,
                                                  @Nullable Direction direction) {
        return direction != null && direction.getAxis() == state.getValue(FACING).getAxis();
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        if (signal(state) != 0) ComparatorOutput.update(level, pos, this);
    }

    private static void set(ServerLevel level, BlockPos pos, BlockState state, BlockState next) {
        if (next != state && level.setBlock(pos, next, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)
                && signal(state) != signal(next)) {
            ComparatorOutput.update(level, pos, state.getBlock());
        }
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        int live = TransportBlockEntity.present(level, pos) instanceof ContactSet set && set.meter != null
                ? set.meter.settled(level.getGameTime()) : 0;
        set(level, pos, state, state.setValue(LIVE, live));
        if (live != 0) level.scheduleTick(pos, this, 1);
    }

    static void refresh(ServerLevel level, BlockPos pos, BlockState state) {
        if (level.isAreaLoaded(pos, PowerDisconnectBlock.SIGNAL_RADIUS))
            set(level, pos, state, state.setValue(LOCK, level.hasNeighborSignal(pos)));
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (!old.is(this) && level instanceof ServerLevel server) refresh(server, pos, state);
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block,
                                   @Nullable Orientation orientation, boolean movedByPiston) {
        if (level instanceof ServerLevel server) refresh(server, pos, state);
    }

    @Override
    public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        int packed = read(level, pos);
        boolean second = state.getValue(SECOND);
        return Component.translatable(STATUS + (state.getValue(LOCK) ? "locked" : "auto"),
                second ? "Ⅱ" : "Ⅰ", EngineeringUnits.power(TransferContacts.watts(packed, second)),
                second ? "Ⅰ" : "Ⅱ", EngineeringUnits.power(TransferContacts.watts(packed, !second)));
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                          Player player, InteractionHand hand, BlockHitResult hit) {
        return stack.isEmpty() ? InteractionResult.TRY_WITH_EMPTY_HAND : InteractionResult.PASS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty() || !player.getOffhandItem().isEmpty() && player.isSecondaryUseActive())
            return InteractionResult.PASS;
        if (player.level() != level || !player.mayBuild() || player.isSpectator()
                || !player.isWithinBlockInteractionRange(pos, 0.0) || !level.mayInteract(player, pos))
            return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            if (!PowerCableBlock.activePosition(server, pos) || PowerCableBlock.loaded(server, pos) != state)
                return InteractionResult.FAIL;
            set(server, pos, state, state.cycle(SECOND));
            var current = server.getBlockState(pos);
            if (current.is(this)) player.sendOverlayMessage(readStatus(server, pos, current));
        }
        return InteractionResult.SUCCESS;
    }
}
