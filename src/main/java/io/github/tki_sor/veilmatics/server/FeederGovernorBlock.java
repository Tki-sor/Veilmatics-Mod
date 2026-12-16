package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.FeederShare;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// Inline bus governor. The copper shoe sets the branch ceiling, the four blue
/// shutters indicate power that really crossed the device. No block entity.
public final class FeederGovernorBlock extends RotatedPillarBlock implements PowerProbeItem.LocalReadout {
    public static final IntegerProperty LIMIT = IntegerProperty.create("kw", 1, FeederShare.LAST);
    public static final BooleanProperty BYPASS = BooleanProperty.create("bypass");
    public static final IntegerProperty LOAD = IntegerProperty.create("load", 0, FeederShare.DIAL);
    private static final String STATUS = "status.veilmatics.feeder_governor.";
    private static final Map<Direction.Axis, VoxelShape> SHAPES = Shapes.rotateAllAxis(
            Shapes.or(box(2, 3, 3, 14, 12, 13), box(2, 12, 4, 14, 14.375, 12),
                    box(5, 5, 1, 11, 11, 15), box(6, 6, 0, 10, 10, 16)));

    public FeederGovernorBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(LIMIT, 2).setValue(BYPASS, false).setValue(LOAD, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(LIMIT, BYPASS, LOAD);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(AXIS));
    }

    static boolean regulates(BlockState state) {
        return state.getBlock() instanceof FeederGovernorBlock && !state.getValue(BYPASS);
    }

    static int limit(BlockState state) {
        return regulates(state) ? FeederShare.limitJ(state.getValue(LIMIT)) : PowerWindow.LINE_J;
    }

    private static int notch(BlockState state) {
        return state.getValue(BYPASS) ? FeederShare.LAST : state.getValue(LIMIT);
    }

    @Override
    protected boolean shouldRedstoneWireConnectTo(BlockState state, BlockGetter level, BlockPos pos,
                                                  @Nullable Direction direction) {
        return direction != null && direction.getAxis() != state.getValue(AXIS);
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        return FeederShare.signal(state.getValue(LOAD));
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        if (state.getValue(LOAD) != 0) ComparatorOutput.update(level, pos, this);
    }

    /// The scheduled tick drives the local ammeter. It is not a cable cooldown.
    /// Re-arm only while power flows. One sample one tick after the first payment
    /// includes other machines scheduled later in the same server tick.
    static void paid(ServerLevel level, BlockPos pos, BlockState state) {
        if (!level.getBlockTicks().hasScheduledTick(pos, state.getBlock())) {
            level.scheduleTick(pos, state.getBlock(), 1);
        }
    }

    static void refresh(ServerLevel level, BlockPos pos, BlockState state) {
        BlockState next = state;
        if (level.isAreaLoaded(pos, PowerDisconnectBlock.SIGNAL_RADIUS)) {
            next = state.setValue(BYPASS, level.hasNeighborSignal(pos));
        }
        update(level, pos, state, next, PowerCircuit.actualW(level, pos));
    }

    private static void update(ServerLevel level, BlockPos pos, BlockState original, BlockState next, int watts) {
        int load = FeederShare.load(watts, notch(next));
        next = next.setValue(LOAD, load);
        if (next != original && level.setBlock(pos, next, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)
                && original.getValue(LOAD) != load) {
            level.updateNeighbourForOutputSignal(pos, original.getBlock());
        }
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        int watts = PowerCircuit.actualW(level, pos);
        update(level, pos, state, state, watts);
        if (watts > 0) level.scheduleTick(pos, this, PowerWindow.TICKS);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (!old.is(this) && level instanceof ServerLevel server) refresh(server, pos, state);
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block,
                                   @Nullable Orientation orientation, boolean movedByPiston) {
        if (level instanceof ServerLevel server && level.isAreaLoaded(pos, PowerDisconnectBlock.SIGNAL_RADIUS)
                && state.getValue(BYPASS) != level.hasNeighborSignal(pos)) refresh(server, pos, state);
    }

    @Override
    public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        int watts = PowerCircuit.actualW(level, pos);
        return Component.translatable(STATUS + (state.getValue(BYPASS) ? "bypass" : "active"),
                EngineeringUnits.power(watts), EngineeringUnits.power(state.getValue(LIMIT) * FeederShare.NOTCH_W));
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
            int setting = FeederShare.setting(state.getValue(LIMIT), player.isSecondaryUseActive());
            update(server, pos, state, state.setValue(LIMIT, setting), PowerCircuit.actualW(server, pos));
            var current = server.getBlockState(pos);
            if (current.is(this)) player.sendOverlayMessage(readStatus(server, pos, current));
        }
        return InteractionResult.SUCCESS;
    }
}
