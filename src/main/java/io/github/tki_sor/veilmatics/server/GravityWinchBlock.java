package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.simulation.GravityRule;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.ticks.TickPriority;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// Store surplus ridge power in a visible mass. Unlike the steam accumulator
/// this drive will not ignite fuel, empty cells or discharge another store.
public final class GravityWinchBlock extends BaseEntityBlock implements PowerInlet, PowerProbeItem.LocalReadout {
    static final String STATUS = "status.veilmatics.gravity_winch.";
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape BODY = Shapes.or(
            box(0, 0, 0, 16, 6, 16), box(3, 6, 3, 13, 12.5, 13),
            box(0, 6, 0, 3, 16, 3), box(13, 6, 0, 16, 16, 3),
            box(0, 6, 13, 3, 16, 16), box(13, 6, 13, 16, 16, 16));

    public GravityWinchBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return BODY;
    }

    @Override public Counterweight newBlockEntity(BlockPos pos, BlockState state) {
        return new Counterweight(pos, state);
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    @Override public boolean acceptsPower(BlockState state, Direction face) {
        return face == state.getValue(FACING).getOpposite();
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block,
                                              @Nullable Orientation orientation, boolean movedByPiston) {
        if (level instanceof ServerLevel server) wake(server, pos);
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos,
                                                           boolean moved) {
        MachinePorts.removed(level, pos);
        ComparatorOutput.update(level, pos, this);
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        if (!(level instanceof ServerLevel server)) return 0;
        var mass = at(server, pos);
        return mass == null ? 0 : mass.rack(server).signal(mass.weight());
    }

    static @Nullable Counterweight at(ServerLevel server, BlockPos pos) {
        return TransportBlockEntity.present(server, pos) instanceof Counterweight mass ? mass : null;
    }

    static void wake(ServerLevel server, BlockPos pos) {
        var state = PowerCableBlock.loaded(server, pos);
        if (state != null && state.getBlock() instanceof GravityWinchBlock
                && !server.getBlockTicks().hasScheduledTick(pos, state.getBlock()))
            server.scheduleTick(pos, state.getBlock(), PowerWindow.TICKS, TickPriority.VERY_LOW);
    }

    static boolean free(ServerLevel level, BlockPos pos) {
        return PowerCableBlock.activePosition(level, pos)
                && level.isAreaLoaded(pos, PowerDisconnectBlock.SIGNAL_RADIUS)
                && !level.hasNeighborSignal(pos);
    }

    /// A low-priority request can take what an active workshop has not
    /// reserved. Loading the output clutch stops winding for a half second.
    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        var mass = at(level, pos);
        if (mass == null) return;
        var rack = mass.rack(level);
        mass.refresh(level, rack);
        int demand = rack.request(mass.weight());
        if (demand == 0) return;
        if (!level.isAreaLoaded(pos, PowerDisconnectBlock.SIGNAL_RADIUS)) {
            wake(level, pos);
            return;
        }
        if (!free(level, pos)) return;
        var inlet = MachinePorts.resolved(level, pos, Role.POWER, state.getValue(FACING).getOpposite());
        var lead = pos.relative(inlet);
        var neighbor = PowerCableBlock.loaded(level, lead);
        if (neighbor == null) {
            wake(level, pos);
            return;
        }
        if (!PowerCableBlock.supplyPort(level, lead, neighbor, inlet)) return;
        long now = level.getGameTime();
        if (!mass.rising(now) && !mass.falling(now)) {
            int received = PowerCableBlock.transfer(level, pos, null, demand, GravityRule.HOIST_J, true);
            if (received > 0 && !mass.isRemoved()) mass.raise(level, rack, received);
        }
        if (rack.request(mass.weight()) > 0) wake(level, pos);
    }

    /// A direct motor needs a full start; fractional loads may use the last
    /// joules down to (not through) the highest engaged safety catch.
    static int release(ServerLevel level, BlockPos pos, BlockState state, Direction output,
                       int demand, boolean whole, boolean commit) {
        if (demand <= 0 || !free(level, pos)
                || MachinePorts.resolved(level, pos, Role.POWER_OUT, state.getValue(FACING)) != output) return 0;
        var mass = at(level, pos);
        if (mass == null) return 0;
        var rack = mass.rack(level);
        int available = rack.available(mass.weight());
        if (available <= 0 || whole && available < demand) return 0;
        int paid = Math.min(demand, available);
        if (commit) mass.lower(level, rack, paid);
        return paid;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var mass = at(level, pos);
        if (mass == null) return Component.translatable(STATUS + "offline");
        var rack = mass.rack(level);
        var action = mass.state(level, rack);
        int free = action == GravityRule.Phase.LOCKED ? 0 : rack.available(mass.weight());
        return Component.translatable(STATUS + "summary", Component.translatable(STATUS + action.id()),
                EngineeringUnits.energy(mass.joules()), EngineeringUnits.energy(rack.capacity()),
                EngineeringUnits.energy(free));
    }

    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                    Player player, InteractionHand hand, BlockHitResult hit) {
        return stack.isEmpty() ? InteractionResult.TRY_WITH_EMPTY_HAND : InteractionResult.PASS;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (!(player instanceof ServerPlayer viewer) || !(level instanceof ServerLevel server))
            return InteractionResult.SUCCESS;
        if (!player.isSecondaryUseActive() && MachinePortsMenu.open(viewer, pos)) return InteractionResult.SUCCESS;
        if (!viewer.isWithinBlockInteractionRange(pos, 0) || !server.mayInteract(viewer, pos))
            return InteractionResult.FAIL;
        viewer.sendOverlayMessage(readStatus(server, pos, state));
        return InteractionResult.SUCCESS;
    }
}
