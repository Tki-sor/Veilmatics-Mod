package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.Electrical;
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

/// A low-pressure hub for direct heads or cast return galleries. It never
/// requests a new fire: only admission at one of the heads can turn it.
public final class ExhaustTurbineBlock extends Block implements PowerPlant, ProcessBuffer.Host, PowerProbeItem.LocalReadout {
    public static final int RATED_W = Expansion.RATED_W / 2;
    public static final int CAPACITY_J = 2 * Electrical.STORAGE_STEP_J;
    /// One extra pressure pocket holds the work difference between a compact
    /// and an expanded stroke. A pocket adds headroom, never another admission.
    static final int POCKET_J = Expansion.EXPANDED_J - Expansion.STANDARD_J;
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
    @Override public int ratedW() { return Electrical.CABLE_W; }

    public static int outputW(int rotors, int air) {
        return Math.min(Electrical.CABLE_W, Math.min(rotors, air) * RECOVERED_J * Expansion.RATED_W / Expansion.EXPANDED_J);
    }

    static int limitJ(ServerLevel level, BlockPos p) {
        var wheel = ProcessBuffer.get(level, p, false);
        return wheel == null || wheel.joules() == 0 ? 0 : ExhaustBank.inspect(level, p).ratedW() / 2;
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        MachinePorts.removed(level, pos);
        ComparatorOutput.update(level, pos, this);
    }

    /// Preserve the core's comparator threshold for existing control wiring.
    /// A saturated core can still recharge any connected pressure pockets.
    private static int gauge(int joules) { return Math.clamp(Math.ceilDiv(joules * 15, CAPACITY_J), 0, 15); }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        return level instanceof ServerLevel server ? gauge(EnergyBuffer.storedJ(server, pos, state)) : 0;
    }

    public enum Stage {
        COLD, LEFT, RIGHT, ALIGN, SHARED, CAP, BLOCKED, HELD, HALF, READY, CORE, LONG;

        private static final Stage[] STATES = values();

        public static Stage read(int id) {
            return (id & 15) < STATES.length ? STATES[id & 15] : COLD;
        }

        public Component label() { return Component.translatable(KEY + name().toLowerCase(Locale.ROOT)); }
        public int vents() { return this == READY ? 2 : this == HALF ? 1 : 0; }
    }

    static Stage inspect(ServerLevel level, BlockPos pos, BlockState state) {
        return ExhaustBank.inspect(level, pos).stage;
    }

    public static int condensateMb(int acceptedJ) {
        return Expansion.FEED_MB * Math.clamp(acceptedJ, 0, RECOVERED_J) / RECOVERED_J;
    }

    /// One hot admission, not one electrical consumer. A partially drawn
    /// high-pressure stroke can feed many motors but releases exhaust once.
    static void recover(ServerLevel level, BlockPos head, Direction front, boolean wet) {
        accept(level,ExhaustBank.fromHead(level, head, front),wet,Integer.MAX_VALUE);
    }

    static int acceptTrain(ServerLevel level,SteamTrainLayout.Terminal terminal,int residual){
        if(residual<=0)return 0;
        var tap=terminal.pos().relative(terminal.outside());var neighbor=PowerCableBlock.loaded(level,tap);
        if(neighbor==null||!ExhaustBank.body(neighbor)||!ReturnCasingBlock.open(neighbor,terminal.outside().getOpposite()))return 0;
        // Liquid return was already allocated at the train; the recovery wheel can only take residual work.
        return accept(level,ExhaustBank.inspect(level,tap),false,residual);
    }
    private static int accept(ServerLevel level,ExhaustBank bank,boolean wet,int remaining){
        if (bank == null || bank.hub == null || bank.gainJ() == 0) return 0;
        var hub = bank.hub;
        var state = PowerCableBlock.loaded(level, hub);
        var wheel = ProcessBuffer.get(level, hub, false);
        if (wheel == null || wheel.getBlockState() != state) return 0;
        int before = wheel.joules();
        // Unbolting a section never forfeits paid pressure. The remaining
        // reserve must be drawn down before fresh exhaust can be admitted.
        int capacity = bank.capacityJ();
        if (before >= capacity) return 0;
        int gain = Math.min(remaining,Math.min(capacity - before, bank.gainJ()));
        if (gain <= 0) return 0;
        wheel.store(before + gain);
        wheel.deliverSteam(level.getGameTime(), gain);
        ProcessBuffer.signal(level, hub, ProcessBuffer.RUNNING, (wheel.recipe() + gain) % Electrical.STEAM_W, bank.stage == Stage.READY);
        bank.warm(level);
        // Only the portion accepted by the recovery wheel has condensed.
        // Neither a second outlet nor a second head can claim it again.
        if (wet && !wheel.isRemoved() && PowerCableBlock.loaded(level,hub) == state) {
            int available = condensateMb(gain);
            int captured = CondenserBody.collect(level,hub,available);
            if (available>captured) RefluxStillBlock.collect(level,hub,available-captured);
        }
        if (gauge(before) != gauge(before + gain)) ComparatorOutput.update(level, hub, state.getBlock());
        return gain;
    }

    @Override
    public int generate(ServerLevel level, BlockPos pos, BlockState state, Direction output,
                        int joules, boolean exact, boolean commit) {
        var wheel = ProcessBuffer.get(level, pos, false);
        if (wheel == null || wheel.getBlockState() != state || joules <= 0) return 0;
        int before = wheel.joules();
        int paid = Math.min(Math.min(before, limitJ(level, pos)), joules);
        if (paid <= 0 || exact && paid < joules) return 0;
        if (commit) {
            wheel.store(before - paid);
            level.sendBlockUpdated(pos, state, state, UPDATE_CLIENTS);
            PlantMilestone.TURBINE.earn(level);
            if (gauge(before) != gauge(before - paid)) ComparatorOutput.update(level, pos, this);
        }
        return paid;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return ExhaustBank.inspect(level, pos).reading(level);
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
