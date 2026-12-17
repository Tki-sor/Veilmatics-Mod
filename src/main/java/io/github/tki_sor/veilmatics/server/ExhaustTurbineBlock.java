package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.Expansion;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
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
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// The low-pressure stage between two existing turbine heads. It never
/// requests a new fire: only admission at one of the heads can turn it.
public final class ExhaustTurbineBlock extends Block implements PowerPlant, ProcessBuffer.Host, PowerProbeItem.LocalReadout {
    public static final int RATED_W = Expansion.RATED_W / 2;
    public static final int CAPACITY_J = 2 * Electrical.STORAGE_STEP_J;
    public static final int RECOVERED_J = Expansion.EXPANDED_J / 4;
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final String KEY = "status.veilmatics.exhaust_turbine.";
    private static final Map<Direction,VoxelShape> BODY = Shapes.rotateHorizontal(Shapes.or(
            box(0,0,0,16,3,16), box(2,3,1,14,11,15), box(0,5,5,16,10,11),
            box(4,11,4,12,16,12), box(6,6,0,10,10,1)));

    public ExhaustTurbineBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return BODY.get(state.getValue(FACING));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var support = context.getClickedPos().relative(context.getClickedFace().getOpposite());
        var head = context.getLevel().getBlockState(support);
        var facing = context.getHorizontalDirection().getOpposite();
        if (!context.isSecondaryUseActive() && head.getBlock() instanceof ImpulseTurbineBlock
                && context.getClickedFace().getAxis() == head.getValue(FACING).getClockWise().getAxis())
            facing = head.getValue(FACING);
        return defaultBlockState().setValue(FACING, facing);
    }

    @Override protected BlockState rotate(BlockState state, Rotation turn) {
        return state.setValue(FACING, turn.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror turn) {
        return state.setValue(FACING, turn.mirror(state.getValue(FACING)));
    }

    @Override public int tankCapacity() { return 0; }
    @Override public boolean steamDriven() { return true; }
    @Override public int ratedW() { return RATED_W; }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        MachinePorts.removed(level, pos);
        ComparatorOutput.update(level, pos, this);
    }

    private static int gauge(int joules) { return Math.clamp(Math.ceilDiv(joules * 15, CAPACITY_J), 0, 15); }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        return level instanceof ServerLevel server ? gauge(EnergyBuffer.storedJ(server, pos, state)) : 0;
    }

    public enum Stage {
        COLD, LEFT, RIGHT, ALIGN, SHARED, CAP, BLOCKED, HELD, HALF, READY;

        private static final Stage[] STATES = values();

        public static Stage read(int id) {
            return id >= 0 && id < STATES.length ? STATES[id] : COLD;
        }

        public Component label() { return Component.translatable(KEY + name().toLowerCase(Locale.ROOT)); }
        public int vents() { return this == READY ? 2 : this == HALF ? 1 : 0; }
    }

    private static boolean core(@Nullable BlockState state, Direction front) {
        return state != null && state.getBlock() instanceof ExhaustTurbineBlock && state.getValue(FACING) == front;
    }

    private static @Nullable Stage checkHead(ServerLevel level, BlockPos pos, Direction side, Direction front, Stage missing) {
        var head = pos.relative(side);
        var rotor = PowerCableBlock.loaded(level, head);
        if (rotor == null || !PowerCableBlock.activePosition(level, head)) return Stage.COLD;
        if (!(rotor.getBlock() instanceof ImpulseTurbineBlock)) return missing;
        if (rotor.getValue(FACING) != front) return Stage.ALIGN;
        if (core(PowerCableBlock.loaded(level, head.relative(side)), front)) return Stage.SHARED;
        return null;
    }

    static Stage inspect(ServerLevel level, BlockPos pos, BlockState state) {
        if (!PowerCableBlock.activePosition(level, pos)) return Stage.COLD;
        if (!PowerDispatch.terminalOpen(level, pos)) return Stage.HELD;
        var front = state.getValue(FACING);
        var left = checkHead(level, pos, front.getCounterClockWise(), front, Stage.LEFT);
        if (left != null) return left;
        var right = checkHead(level, pos, front.getClockWise(), front, Stage.RIGHT);
        if (right != null) return right;
        var crown = pos.above();
        if (!FinBankBlock.seated(PowerCableBlock.loaded(level, crown), Direction.DOWN)) return Stage.CAP;
        return switch (FinBankBlock.ducts(level, crown, Direction.DOWN)) {
            case 2 -> Stage.READY;
            case 1 -> Stage.HALF;
            default -> Stage.BLOCKED;
        };
    }

    /// One hot admission, not one electrical consumer. A partially drawn
    /// high-pressure stroke can feed many motors but releases exhaust once.
    static void recover(ServerLevel level, BlockPos head, Direction front) {
        var side = front.getClockWise();
        var hub = head.relative(side);
        var state = PowerCableBlock.loaded(level, hub);
        if (!core(state, front)) {
            hub = head.relative(side.getOpposite());
            state = PowerCableBlock.loaded(level, hub);
            if (!core(state, front)) return;
        }
        var wheel = ProcessBuffer.get(level, hub, false);
        if (wheel == null || wheel.getBlockState() != state) return;
        int before = wheel.joules();
        if (before >= CAPACITY_J) return;
        int vents = inspect(level, hub, state).vents();
        int gain = Math.min(CAPACITY_J - before, RECOVERED_J * vents / 2);
        if (gain <= 0) return;
        wheel.store(before + gain);
        wheel.deliverSteam(level.getGameTime(), gain);
        ProcessBuffer.signal(level, hub, ProcessBuffer.RUNNING, (wheel.recipe() + gain) % Electrical.STEAM_W, vents == 2);
        FinBankBlock.warm(level, hub.above());
        if (gauge(before) != gauge(before + gain)) ComparatorOutput.update(level, hub, state.getBlock());
    }

    @Override
    public int generate(ServerLevel level, BlockPos pos, BlockState state, Direction output,
                        int joules, boolean exact, boolean commit) {
        var wheel = ProcessBuffer.get(level, pos, false);
        if (wheel == null || wheel.getBlockState() != state || joules <= 0) return 0;
        int before = wheel.joules();
        int paid = Math.min(Math.min(before, ceilingJ()), joules);
        if (paid <= 0 || exact && paid < joules || inspect(level, pos, state).vents() == 0) return 0;
        if (commit) {
            wheel.store(before - paid);
            level.sendBlockUpdated(pos, state, state, UPDATE_CLIENTS);
            PlantMilestone.TURBINE.earn(level);
            if (gauge(before) != gauge(before - paid)) ComparatorOutput.update(level, pos, this);
        }
        return paid;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return Component.translatable(KEY + "summary", inspect(level, pos, state).label(),
                EngineeringUnits.power(PowerCircuit.actualW(level, pos)),
                EngineeringUnits.energy(EnergyBuffer.storedJ(level, pos, state)));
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
