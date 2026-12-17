package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.PowerCableBlock.Finding;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.ticks.TickPriority;
import org.jspecify.annotations.Nullable;

/// 进线只接受蒸汽电源，前端按需放电。红石锁定时保留余电。
public final class PowerAccumulatorBlock extends BaseEntityBlock implements PowerProbeItem.LocalReadout {
    public static final int CAPACITY = 8;
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty CHARGE = IntegerProperty.create("charge", 0, CAPACITY);
    private static final EnumProperty<ChargeTarget> TARGET = EnumProperty.create("charge_target", ChargeTarget.class);
    private static final int CHARGE_INTERVAL = PowerWindow.TICKS;
    private static final int BUSY_RETRY = CHARGE_INTERVAL + SteamGeneratorBlock.INTERVAL + 1;
    private static final String STATUS = "status.veilmatics.power_accumulator.";

    private enum ChargeTarget implements StringRepresentable {
        FULL(CAPACITY), TWO(2), FOUR(4);

        final int pulses;

        ChargeTarget(int pulses) { this.pulses = pulses; }

        @Override
        public String getSerializedName() { return Integer.toString(pulses); }
    }

    public PowerAccumulatorBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(CHARGE, 0)
                .setValue(TARGET, ChargeTarget.FULL));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, CHARGE, TARGET);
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
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    public OutputClock newBlockEntity(BlockPos pos, BlockState state) {
        return new OutputClock(pos, state);
    }

    /// 计划刻留给充电。放电只记上次成功交付的游戏刻，不需要方块实体轮询。
    public static final class OutputClock extends EnergyBuffer {
        private long lastOutput = -1;
        /// Intake is a momentary indication, never stored energy or a reason
        /// to schedule another charge. Output and inter-card transfers do not count.
        private long intakeUntil;
        private int intakeJ;

        public OutputClock(BlockPos pos, BlockState state) {
            super(ContentRegistry.ACCUMULATOR_CLOCK.get(), pos, state);
        }

        private int inputTicks(long now) {
            long left = intakeUntil - now;
            return left > 0 && left <= CHARGE_INTERVAL ? (int) left : 0;
        }

        boolean ready(long now) {
            return now >= 0 && (lastOutput < 0 || now < lastOutput || now - lastOutput >= SteamGeneratorBlock.INTERVAL);
        }

        @Override
        public void onLoad() {
            super.onLoad();
            if (level instanceof ServerLevel server && getBlockState().getBlock() instanceof PowerAccumulatorBlock) {
                requestCharge(server, worldPosition, getBlockState());
            }
        }

        @Override
        protected void loadAdditional(ValueInput input) {
            super.loadAdditional(input);
            lastOutput = input.getLongOr("last_output", -1);
        }

        @Override
        protected void saveAdditional(ValueOutput output) {
            super.saveAdditional(output);
            if (lastOutput >= 0) output.putLong("last_output", lastOutput);
        }
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side) {
        return state.getValue(CHARGE);
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        CapacitorBankBlock.seat(level, pos, CapacitorBankBlock.joins(level.getBlockState(pos)));
        MachinePorts.removed(level, pos);
        if (state.getValue(CHARGE) != 0) ComparatorOutput.update(level, pos, this);
    }

    private static @Nullable OutputClock clock(ServerLevel level, BlockPos pos, boolean commit) {
        if (!PowerCableBlock.activePosition(level, pos) || !level.isAreaLoaded(pos, 2)) return null;
        /// 读表不补建方块实体，避免触发 onLoad 的充电调度。
        var chunk = level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(pos.getX()),
                SectionPos.blockToSectionCoord(pos.getZ()));
        if (chunk == null) return null;
        var entity = commit ? level.getBlockEntity(pos) : chunk.getBlockEntities().get(pos);
        return entity instanceof OutputClock clock && !clock.isRemoved() ? clock : null;
    }

    static int inputTicks(ServerLevel level, BlockPos pos) {
        var clock = clock(level, pos, false);
        if (clock == null) return 0;
        return clock.inputTicks(level.getGameTime());
    }

    static int inputW(ServerLevel level, BlockPos pos) {
        var clock = clock(level, pos, false);
        return clock != null && clock.inputTicks(level.getGameTime()) > 0 ? clock.intakeJ * 20 / CHARGE_INTERVAL : 0;
    }

    static BlockState layout(BlockState live) {
        return ModuleRule.keep(live, FACING, TARGET);
    }

    /// Public set point, in complete cells. Not the current amount of charge.
    public static int target(BlockState state) {
        return state.getValue(TARGET).pulses;
    }

    static void requestCharge(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.getValue(CHARGE) < target(state) || CapacitorBus.adjacent(level, pos)) {
            level.scheduleTick(pos, state.getBlock(), CHARGE_INTERVAL, TickPriority.VERY_LOW);
        }
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel server && !old.is(this)) {
            CapacitorBankBlock.seat(server, pos, true);
            requestCharge(server, pos, state);
        }
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block,
                                   @Nullable Orientation orientation, boolean movedByPiston) {
        if (level instanceof ServerLevel server) requestCharge(server, pos, state);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        /// A detached, ordinary accumulator retains its original cadence.
        int goal = target(state) * Electrical.STORAGE_STEP_J;
        var bank = CapacitorBus.attached(level, pos);
        if (bank == null && state.getValue(CHARGE) >= target(state)) return;
        var clock = clock(level, pos, true);
        if (clock == null) {
            requestCharge(level, pos, state);
            return;
        }
        if (level.hasNeighborSignal(pos)) return;
        int local = clock.joules();
        /// Newly connected charged cabinets can prime even a dead head
        /// without a live incoming wire. After that a paid draw tops it up.
        if (bank != null && local + Electrical.STORAGE_STEP_J <= goal && bank.chargeJ() > 0) {
            bank.move(level, local, false, j -> update(level, pos, state, clock, j));
            return;
        }
        int room = goal - local;
        if (bank != null) room += bank.size() * goal - bank.chargeJ();
        if (room <= 0) {
            if (bank != null && bank.partial()) level.scheduleTick(pos, this, 80, TickPriority.VERY_LOW);
            return;
        }
        Direction rear = MachinePorts.resolved(level, pos, Role.POWER, state.getValue(FACING).getOpposite());
        BlockPos inlet = pos.relative(rear);
        if (!PowerCableBlock.activePosition(level, inlet)) {
            requestCharge(level, pos, state);
            return;
        }
        /// A broken wire sleeps until a neighbour wakes it. A connected
        /// line can be waiting on a remote fuel delivery or switch.
        if (!PowerCableBlock.supplyPort(level, inlet, level.getBlockState(inlet), rear)) return;
        int nominal = Electrical.CHARGE_W / 2;
        var flow = PowerCableBlock.dispatch(level, pos, rear, Math.min(room, nominal), nominal, true);
        int amount = flow.finish();
        if (amount <= 0) {
            level.scheduleTick(pos, this, BUSY_RETRY, TickPriority.VERY_LOW);
            return;
        }
        var live = level.getBlockState(pos);
        if (clock.isRemoved() || !live.is(this)) return;
        int paid = clock.joules() + amount;
        boolean stored = paid > goal && bank != null
                && bank.move(level, paid, true, j -> update(level, pos, live, clock, j));
        if (!stored && !update(level, pos, live, clock, paid)) return;
        if (flow.coilMask != 0) {
            clock.intakeJ = amount;
            clock.intakeUntil = level.getGameTime() + CHARGE_INTERVAL;
            SurplusCoilBlock.charged(level, pos, flow.coilMask, CHARGE_INTERVAL);
        } else clock.intakeUntil = 0;
    }

    /// The accumulator keeps the fractional tail. A single burst is at
    /// most one card; only an actual discharge can move that card.
    private static boolean discharge(ServerLevel level, BlockPos pos, BlockState state, OutputClock clock, int left) {
        if (left + Electrical.STORAGE_STEP_J <= target(state) * Electrical.STORAGE_STEP_J) {
            var bank = CapacitorBus.attached(level, pos);
            if (bank != null && bank.move(level, left, false, j -> update(level, pos, state, clock, j))) return true;
        }
        return update(level, pos, state, clock, left);
    }

    private static boolean update(ServerLevel level, BlockPos pos, BlockState state, OutputClock clock, int energy) {
        if (energy < 0 || energy > Electrical.ACCUMULATOR_J || clock.isRemoved()) return false;
        var next = state.setValue(CHARGE, energy / Electrical.STORAGE_STEP_J);
        if (next != state && !level.setBlock(pos, next, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)) return false;
        clock.store(energy);
        requestCharge(level, pos, next);
        if (next != state) level.updateNeighbourForOutputSignal(pos, state.getBlock());
        return true;
    }

    static int release(ServerLevel level, BlockPos pos, BlockState state, Direction output, int requestJ, boolean commit) {
        var clock = clock(level, pos, commit);
        if (clock == null || !clock.ready(level.getGameTime()) || level.hasNeighborSignal(pos)
                || MachinePorts.resolved(level, pos, Role.POWER_OUT, state.getValue(FACING)) != output) return 0;
        int available = clock.joules();
        int delivered = Math.min(requestJ, available);
        if (!commit || delivered <= 0) return delivered;
        return discharge(level, pos, state, clock, available - delivered) ? delivered : 0;
    }

    public static boolean canDraw(ServerLevel level, BlockPos pos, Direction output) {
        return supply(level, pos, output, false);
    }

    public static boolean draw(ServerLevel level, BlockPos pos, Direction output) {
        return supply(level, pos, output, true);
    }

    /// 直连负载查的是放电时钟，不是背口的补电计划刻。
    static Finding inspectOutput(ServerLevel level, BlockPos pos, BlockState state, Direction output, boolean partial) {
        if (MachinePorts.resolved(level, pos, Role.POWER_OUT, state.getValue(FACING)) != output) return Finding.UNAVAILABLE;
        var clock = clock(level, pos, false);
        int required = partial ? 1 : Electrical.STORAGE_STEP_J;
        if (clock == null || clock.joules() < required || level.hasNeighborSignal(pos)) return Finding.UNAVAILABLE;
        return clock.ready(level.getGameTime()) ? Finding.READY : Finding.SOURCE_COOLING;
    }

    private static boolean supply(ServerLevel level, BlockPos pos, Direction output, boolean commit) {
        var clock = clock(level, pos, commit);
        if (clock == null || !clock.ready(level.getGameTime())) return false;
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof PowerAccumulatorBlock) || MachinePorts.resolved(level, pos, Role.POWER_OUT, state.getValue(FACING)) != output
                || state.getValue(CHARGE) == 0 || level.hasNeighborSignal(pos)) return false;
        if (!commit) return true;

        long previous = clock.lastOutput;
        clock.lastOutput = level.getGameTime();
        if (discharge(level, pos, state, clock, clock.joules() - Electrical.STORAGE_STEP_J)) return true;
        clock.lastOutput = previous;
        return false;
    }

    record Reserve(int held, int goal, int limit, boolean partial) {
        String refill() { return EngineeringUnits.energy(goal); }
    }

    static Reserve reserve(ServerLevel level, BlockPos pos, BlockState state) {
        var bank = CapacitorBus.attached(level, pos);
        int units = 1 + (bank == null ? 0 : bank.size());
        return new Reserve(EnergyBuffer.storedJ(level, pos, state) + (bank == null ? 0 : bank.chargeJ()),
                units * target(state) * Electrical.STORAGE_STEP_J, Electrical.ACCUMULATOR_J * units,
                bank != null && bank.partial());
    }

    private static String phase(ServerLevel level, BlockPos pos, BlockState state, Reserve reserve, boolean traceInput) {
        var clock = clock(level, pos, false);
        if (clock == null) return "unloaded";
        if (level.hasNeighborSignal(pos)) return "paused";
        if (clock.joules() > 0 && !clock.ready(level.getGameTime())) return "cooling";
        if (reserve.held > reserve.goal) return "above_target";
        if (reserve.held == reserve.limit) return "full";
        if (reserve.held == reserve.goal) return "target";
        if (!traceInput) return reserve.held == 0 ? "local_empty" : "local_ready";
        Direction rear = MachinePorts.resolved(level, pos, Role.POWER, state.getValue(FACING).getOpposite());
        if (!PowerCableBlock.activePosition(level, pos.relative(rear))) return reserve.held == 0 ? "unloaded" : "ready";
        if (PowerCableBlock.transfer(level, pos, rear, 1, Electrical.CHARGE_W / 2, false) > 0) return "charging";
        return reserve.held == 0 ? "empty" : "ready";
    }

    static Component inletStatus(ServerLevel level, BlockPos pos, BlockState state, Component reading) {
        var reserve = reserve(level, pos, state);
        return reserve.held < reserve.goal ? reading
                : Component.translatable(STATUS + "inlet", EngineeringUnits.energy(reserve.held), reserve.refill(), reading);
    }

    @Override
    public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var reserve = reserve(level, pos, state);
        var status = Component.translatable(STATUS + phase(level, pos, state, reserve, false));
        var outlet = MachinePorts.resolved(level, pos, Role.POWER_OUT, state.getValue(FACING));
        var direction = Component.translatable("hud.veilmatics." + outlet.getSerializedName());
        return Component.translatable(STATUS + "summary", status, EngineeringUnits.energy(reserve.held),
                EngineeringUnits.energy(reserve.limit), direction, reserve.refill());
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                           Player player, InteractionHand hand, BlockHitResult hit) {
        return stack.isEmpty() ? InteractionResult.TRY_WITH_EMPTY_HAND : InteractionResult.PASS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (player.isSecondaryUseActive()) {
            if (player.level() != level || player.isSpectator() || !player.mayBuild()
                    || !player.isWithinBlockInteractionRange(pos, 0.0) || !level.mayInteract(player, pos))
                return InteractionResult.FAIL;
            if (level instanceof ServerLevel server) {
                var clock = clock(server, pos, false);
                if (clock == null) return InteractionResult.FAIL;
                var current = clock.getBlockState();
                if (!current.is(this) || PowerCableBlock.loaded(server, pos) != current) return InteractionResult.FAIL;
                var next = current.cycle(TARGET);
                if (!server.setBlock(pos, next, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)) return InteractionResult.FAIL;
                if (target(next) > target(current)) requestCharge(server, pos, next);
                player.sendOverlayMessage(Component.translatable(STATUS + "action_target_set", reserve(server, pos, next).refill()));
            }
            return InteractionResult.SUCCESS;
        }
        if (player instanceof ServerPlayer viewer && MachinePortsMenu.open(viewer, pos)) return InteractionResult.SUCCESS;
        if (level instanceof ServerLevel server) {
            String phase = phase(server, pos, state, reserve(server, pos, state), true);
            String key = switch (phase) {
                case "paused" -> "action_paused";
                case "empty" -> "action_empty";
                default -> phase;
            };
            player.sendOverlayMessage(Component.translatable(STATUS + key));
        }
        return InteractionResult.SUCCESS;
    }
}
