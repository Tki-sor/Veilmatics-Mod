package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.Thermopile;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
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
import net.minecraft.world.item.Items;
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
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// Only a load across the junction draws fluid. Two independent inlets
/// keep the cold return distinct from the hot glass line. The movable
/// index is an ammeter, not a turbine with a fictional free-running speed.
public final class ThermopileBlock extends Block implements PowerPlant, ProcessBuffer.Host, PowerProbeItem.LocalReadout {
    static final String STATUS = "status.veilmatics.thermopile.";
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape BODY = Shapes.or(
            box(0,0,0,16,3,16), box(1,3,1,15,13,15), box(4,13,3,12,15,13));

    public ThermopileBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return BODY;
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

    @Override public boolean hasCore() { return true; }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        MachinePorts.removed(level, pos);
        ComparatorOutput.update(level, pos, this);
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        if (!(level instanceof ServerLevel server)) return 0;
        var tank = ProcessBuffer.get(server, pos, false);
        return tank == null ? 0 : gauge(tank);
    }

    private static int gauge(ProcessBuffer tank) {
        return Thermopile.gauge(tank.waterMb(), tank.lavaMb(), tank.joules());
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block,
                                              @Nullable Orientation orientation, boolean moved) {
        if (level instanceof ServerLevel server) wake(server, pos);
    }

    void wake(ServerLevel server, BlockPos pos) {
        if (!server.getBlockTicks().hasScheduledTick(pos, this)) server.scheduleTick(pos, this, 1);
    }

    /// Read the bus after all buyers have paid. This is event-driven: a
    /// parked, unchanged pair of tanks has no scheduled poll or network timer.
    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        var tank = ProcessBuffer.get(level, pos, false);
        if (tank == null || tank.getBlockState() != state) return;
        int before = tank.recipe() >>> 4;
        int charge = gauge(tank);
        int load = Math.clamp(Math.ceilDiv(15 * PowerCircuit.actualW(level, pos), ratedW()), 0, 15);
        int mode;
        Role fault = null;
        if (!PowerDispatch.terminalOpen(level, pos)) mode = ProcessBuffer.PAUSED;
        else if (load > 0) mode = ProcessBuffer.RUNNING;
        else if (charge > 0) mode = ProcessBuffer.IDLE;
        else if (tank.lavaMb() == 0) {
            mode = ProcessBuffer.NO_STOCK;
            fault = Role.MEDIUM;
        } else {
            mode = ProcessBuffer.DRY;
            fault = Role.WATER;
        }
        ProcessBuffer.signal(level, pos, mode, charge << 4 | load, false, fault);
        if (before != charge) ComparatorOutput.update(level, pos, this);
        if (load > 0) level.scheduleTick(pos, this, PowerWindow.TICKS);
    }

    @Override public int ratedW() { return Thermopile.RATED_W; }

    @Override
    public int generate(ServerLevel level, BlockPos pos, BlockState state, Direction output,
                        int joules, boolean exact, boolean commit) {
        var tank = ProcessBuffer.get(level, pos, false);
        if (tank == null || tank.getBlockState() != state || !tank.pairReady()) return 0;
        var draw = Thermopile.draw(tank.waterMb(), tank.lavaMb(), tank.joules(), joules, exact);
        if (!commit || draw.deliveredJ() == 0) return draw.deliveredJ();
        if (draw.lavaMb() == 0) {
            // Only a fraction of a previous charge is needed.
            tank.store(draw.reserveJ());
        } else {
            try (var pair = tank.reservePair(draw.waterMb(), draw.lavaMb())) {
                if (pair == null) return 0;
                tank.store(draw.reserveJ());
                pair.commit();
            }
        }
        wake(level, pos);
        return draw.deliveredJ();
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var tank = ProcessBuffer.get(level, pos, false);
        if (tank == null) return Component.translatable(STATUS + "feed");
        return Component.translatable(STATUS + "summary", EngineeringUnits.power(PowerCircuit.actualW(level, pos)),
                EngineeringUnits.volume(tank.lavaMb()), EngineeringUnits.volume(tank.waterMb()));
    }

    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                    Player player, InteractionHand hand, BlockHitResult hit) {
        if (ProcessBuffer.bucket(stack) || stack.is(Items.LAVA_BUCKET))
            return ProcessBuffer.interact(stack, state, level, pos, player, hand, hit.getDirection());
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
