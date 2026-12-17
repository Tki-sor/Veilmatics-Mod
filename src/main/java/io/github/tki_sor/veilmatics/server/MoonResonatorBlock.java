package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.MoonCycle;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock.Drive;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock.DriveIntent;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock.SlotChange;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.ticks.TickPriority;
import org.jspecify.annotations.Nullable;

/// 顶箱里的晶片是可取回的调制板。最后一步才交换空匣和满匣。
public final class MoonResonatorBlock extends Block implements PowerProbeItem.LocalReadout, EnergyBuffer.Host {
    private static final int STEPS = MoonCycle.RESONANCE_STEPS;
    private static final int INTERVAL = MoonCycle.RESONANCE_TICKS;
    private static final int STEPS_PER_PULSE = MoonCycle.STEPS_PER_PULSE;
    private static final String STATUS = "status.veilmatics.moon_resonator.";
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static int requiredSteps() { return STEPS; }
    public static int stepIntervalTicks() { return INTERVAL; }
    public static int stepsPerPulse() { return STEPS_PER_PULSE; }

    public static final IntegerProperty PROGRESS = IntegerProperty.create("progress", 0, STEPS - 1);

    @Override public ResonatorSlide newBlockEntity(BlockPos pos, BlockState state) {
        return new ResonatorSlide(pos, state);
    }

    public MoonResonatorBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(PROGRESS, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, PROGRESS);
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
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    private static int signal(int progress) {
        return Math.ceilDiv(progress * 15, STEPS - 1);
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        return signal(state.getValue(PROGRESS));
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        if (state.getValue(PROGRESS) > 0) ComparatorOutput.update(level, pos, this);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel server && !old.is(this)) server.scheduleTick(pos, this, PowerWindow.TICKS);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        int coils = SurplusCoilBlock.mounts(level, pos);
        Cycle cycle = evaluate(level, pos, state, DriveIntent.RUN, coils != 0);
        if (coils != 0) SurplusCoilBlock.indicate(level, pos, coils);
        if (TransportBlockEntity.present(level, pos) instanceof ResonatorSlide slide)
            slide.observe(level, cycle.phase, cycle.reservation != null);
        int delay = cycle.reservation != null || cycle.phase.equals("power") || cycle.phase.equals("staged")
                ? PowerWindow.TICKS : INTERVAL;
        var priority = coils != 0 ? TickPriority.VERY_LOW
                : cycle.steps == STEPS_PER_PULSE ? TickPriority.LOW : TickPriority.NORMAL;
        level.scheduleTick(pos, this, delay, priority);
        if (cycle.reservation == null) return;
        boolean electric = cycle.steps == STEPS_PER_PULSE && cycle.bridge == null;
        if (!electric && (!(level.getBlockEntity(pos) instanceof EnergyBuffer work)
                || !work.paced(PowerWindow.TICKS, INTERVAL))) return;

        int current = state.getValue(PROGRESS);
        int total = current + cycle.steps;
        boolean completed = total >= STEPS;
        Runnable exchange = completed ? cycle.reservation.confirm() : null;
        if (completed && exchange == null) return;
        /// 水力与热、电交替时，余下的 1–4 步留在机器里，不预扣下一只空匣。
        int next = completed ? total - STEPS : total;
        BlockState updated = state.setValue(PROGRESS, next);
        if (PowerCableBlock.loaded(level, pos) != state) return;
        if (cycle.bridge != null) {
            if (!cycle.bridge.begin(level, pos, updated)) return;
        } else if (!level.setBlock(pos, updated, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)) return;
        if (electric) GridWork.spend(level, pos, updated, MoonCycle.PULSE_J);
        if (exchange != null) {
            exchange.run();
            FrontierOrders.chargeCell(level);
        }
        if (cycle.bridge != null)
            level.updateNeighbourForOutputSignal(cycle.bridge.pos(), cycle.bridge.state().getBlock());
        if (signal(current) != signal(next)) level.updateNeighbourForOutputSignal(pos, this);
    }

    /// 末步取力后复核本次选中的箱、槽和接法，再提交进度与换匣。
    private interface Reservation {
        @Nullable Runnable confirm();
    }

    private record Cycle(String phase, int steps, @Nullable Reservation reservation, HeatBridgeBlock.@Nullable Link bridge) {
        Cycle(String phase, int steps, Reservation reservation) { this(phase, steps, reservation, null); }
        Cycle(String phase) { this(phase, 0, null, null); }
    }

    static boolean tuned(ServerLevel level, BlockPos pos) {
        return tuning(level, pos) != Tuning.WATER_ONLY || SurplusCoilBlock.mounts(level, pos) != 0;
    }

    private enum Tuning { WATER_ONLY, ELECTRIC_FIRST, WATER_FIRST }

    /// 蚀刻晶片接通电路，额外的魔导芯片只改变优先级。两件均留在顶箱。
    private static Tuning tuning(ServerLevel level, BlockPos pos) {
        var box = MechanicalPressBlock.inventory(level, pos.above());
        if (box == null) return Tuning.WATER_ONLY;
        var crystal = ContentRegistry.ETCHED_CRYSTAL.get().getDefaultInstance();
        var chip = ContentRegistry.ARCANE_CHIP.get().getDefaultInstance();
        boolean tuned = false;
        boolean preferWater = false;
        for (int i = 0; i < box.getContainerSize(); i++) {
            ItemStack stack = box.getItem(i);
            if (stack.isEmpty()) continue;
            if (ItemStack.isSameItemSameComponents(stack, crystal)) tuned = true;
            else if (ItemStack.isSameItemSameComponents(stack, chip)) preferWater = true;
            if (tuned && preferWater) return Tuning.WATER_FIRST;
        }
        return tuned ? Tuning.ELECTRIC_FIRST : Tuning.WATER_ONLY;
    }

    private static Cycle evaluate(ServerLevel level, BlockPos pos, BlockState state, DriveIntent intent, boolean surplus) {
        if (!PowerCableBlock.activePosition(level, pos)) return new Cycle("unloaded");
        Direction front = state.getValue(FACING);
        var rear = pos.relative(front.getOpposite());
        var outlet = pos.relative(front);
        var box = MechanicalPressBlock.inventory(level, rear);
        boolean wheel = box == null && MoonCarouselBlock.fitted(level, rear);
        if (box == null && !wheel && intent == DriveIntent.RUN) return new Cycle("missing");
        if (!level.isAreaLoaded(pos, 2)) return new Cycle("unloaded");
        if (level.hasNeighborSignal(pos)) return new Cycle("paused");
        if (box == null && !wheel) return new Cycle("missing");
        int remaining = STEPS - state.getValue(PROGRESS);
        boolean mayFinish = intent != DriveIntent.LOCAL && remaining <= STEPS_PER_PULSE;
        boolean canFinish;
        Reservation reservation;
        if (wheel) {
            var stroke = MoonCarouselBlock.prepare(level, rear, pos, true);
            if (stroke == null) return new Cycle("wheel_space");
            canFinish = true;
            reservation = () -> stroke.valid() ? stroke : null;
        } else if (box instanceof BarrelBlockEntity && MoonCellBarrel.chargingPort(level, rear, outlet)) {
            var plan = MoonCellBarrel.charge(level, rear, box);
            if (plan.exchange() == null) return new Cycle(plan.phase());
            canFinish = !mayFinish || ComparatorOutput.canNotify(level, rear);
            reservation = () -> {
                if (MechanicalPressBlock.inventory(level, rear) != box || !MoonCellBarrel.chargingPort(level, rear, outlet)) return null;
                var live = MoonCellBarrel.charge(level, rear, box);
                return live.from() == plan.from() && live.to() == plan.to() ? live.exchange() : null;
            };
        } else {
            var input = MechanicalPressBlock.findInput(box, ContentRegistry.MOON_CELL.get().getDefaultInstance());
            if (input == null) return new Cycle("missing");
            var output = MechanicalPressBlock.findOutput(level, outlet,
                    ContentRegistry.CHARGED_MOON_CELL.get().getDefaultInstance());
            if (output == null) return new Cycle("full");
            canFinish = !mayFinish || ComparatorOutput.canMarkChanged(level, rear, box)
                    && ComparatorOutput.canSetItem(level, outlet, output.box(), output.slot());
            reservation = () -> confirmPorts(level, rear, outlet, input, output);
        }
        if (remaining == 1 && !canFinish) return new Cycle("unloaded");

        Tuning mode = tuning(level, pos);
        if (surplus && mode == Tuning.WATER_ONLY) mode = Tuning.ELECTRIC_FIRST;
        boolean waterFirst = mode == Tuning.WATER_FIRST;
        if (mode != Tuning.ELECTRIC_FIRST) {
            Drive drive = MechanicalPressBlock.drive(level, pos, front);
            if (drive == Drive.RUNNING) return new Cycle(waterFirst ? "water_first" : "running", 1, reservation);
            if (!waterFirst) return new Cycle(drive.message);
        }

        /// 余热桥在谐振器侧口只接受纯炉热。整桥替代一次调制脉冲，不再向线路取电。
        var bridge = HeatBridgeBlock.preheat(level, pos, front);
        if (bridge != null) return canFinish ? new Cycle("thermal", STEPS_PER_PULSE, reservation, bridge)
                : new Cycle("unloaded");
        if (intent == DriveIntent.LOCAL) return new Cycle(waterFirst ? "water_local" : "staged");
        /// 余下 2–5 步时，电力能完成本匣，备用水力只能推进一步。出口未就绪时只查电，不扣电。
        boolean draw = intent == DriveIntent.RUN && canFinish;
        GridWork work = draw ? GridWork.advance(level, pos, state, MoonCycle.PULSE_J, INTERVAL) : null;
        if (work == GridWork.RUNNING) return new Cycle("staged");
        if (draw ? work == GridWork.READY : GridWork.available(level, pos, state, MoonCycle.PULSE_J, INTERVAL)) {
            if (!canFinish) return new Cycle("unloaded");
            return new Cycle(waterFirst ? "electric_backup" : "electric", STEPS_PER_PULSE, reservation);
        }
        if (!waterFirst && MechanicalPressBlock.drive(level, pos, front) == Drive.RUNNING)
            return new Cycle("backup", 1, reservation);
        return new Cycle("power");
    }

    private static @Nullable Runnable confirmPorts(ServerLevel level, BlockPos rear, BlockPos outlet,
                                                    SlotChange input, SlotChange output) {
        if (!sameBox(level, rear, input.box()) || !sameBox(level, outlet, output.box())) return null;
        var empty = input.box().getItem(input.slot());
        if (!ItemStack.isSameItemSameComponents(empty, ContentRegistry.MOON_CELL.get().getDefaultInstance())) return null;
        var target = output.box().getItem(output.slot());
        var replacement = output.replacement();
        if (target.getCount() + 1 != replacement.getCount()
                || !target.isEmpty() && !ItemStack.isSameItemSameComponents(target, replacement)) return null;
        return () -> input.exchangeOne(output);
    }

    /// 原生大箱每次读取都会重新组合，比较实际的两半。
    private static boolean sameBox(ServerLevel level, BlockPos port, Container expected) {
        var current = MechanicalPressBlock.inventory(level, port);
        if (current == expected) return true;
        if (!(current instanceof CompoundContainer) || !(expected instanceof CompoundContainer pair)) return false;
        var other = ChestBlock.getConnectedBlockPos(port, level.getBlockState(port));
        return TransportBlockEntity.present(level, port) instanceof Container first && pair.contains(first)
                && TransportBlockEntity.present(level, other) instanceof Container second && pair.contains(second);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                          Player player, InteractionHand hand, BlockHitResult hit) {
        return stack.getItem() instanceof BlockItem ? InteractionResult.PASS : InteractionResult.TRY_WITH_EMPTY_HAND;
    }

    /// 冷却中的线仍是已接线。看不到邻格时也不要建议玩家拆接。
    private static boolean disconnected(ServerLevel level, BlockPos pos) {
        for (Direction side : Direction.values()) {
            BlockState neighbor = PowerCableBlock.loaded(level, pos.relative(side));
            if (neighbor == null || PowerCableBlock.supplyPort(level, pos.relative(side), neighbor, side)
                    || neighbor.is(ContentRegistry.SHAFT.get())
                    || neighbor.is(ContentRegistry.HEAT_BRIDGE.get())
                    && neighbor.getValue(HeatBridgeBlock.FACING) == side.getOpposite()) return false;
        }
        return true;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel server)
            player.sendOverlayMessage(summary(server, pos, state, DriveIntent.PREVIEW));
        return InteractionResult.SUCCESS;
    }

    @Override
    public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return summary(level, pos, state, DriveIntent.LOCAL);
    }

    private static Component summary(ServerLevel level, BlockPos pos, BlockState state, DriveIntent intent) {
        Direction front = state.getValue(FACING);
        boolean surplus = SurplusCoilBlock.mounts(level, pos) != 0;
        String phase = evaluate(level, pos, state, intent, surplus).phase;
        if (phase.equals("full") && MechanicalPressBlock.inventory(level, pos.relative(front)) == null) {
            phase = "outlet";
        } else if (phase.equals("power") && disconnected(level, pos)) {
            phase = "disconnected";
        } else if (surplus && (phase.equals("power") || phase.equals("staged"))) {
            phase = PowerCircuit.actualW(level, pos) > 0 ? "surplus" : "waiting_surplus";
        }
        return Component.translatable(STATUS + "status", state.getValue(PROGRESS), Component.translatable(STATUS + phase));
    }
}
