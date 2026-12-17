package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock.Batch;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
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
import org.jspecify.annotations.Nullable;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;

import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static io.github.tki_sor.veilmatics.server.ProcessBuffer.*;

/// A single ram serves two independent nine-pocket dies. Both inlet dishes
/// can share a face, and neither outlet can hold the other one hostage.
public final class SwageBlock extends Block implements PowerInlet, ProcessBuffer.Host, PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final int FORM_J = io.github.tki_sor.veilmatics.simulation.press.RollPass.WORK_J;
    public static final int WORK_J = 500, CYCLE = PowerWindow.TICKS, PIECES = 9;
    private static final VoxelShape BED = Block.box(0, 0, 0, 16, 14, 16);

    public SwageBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING); }

    @Override public int tankCapacity() { return 0; }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return BED;
    }

    @Override
    public boolean acceptsPower(BlockState state, Direction face) {
        return face == Direction.DOWN;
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
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel server && !old.is(this)) server.scheduleTick(pos, this, PowerWindow.TICKS);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        var tank = ProcessBuffer.get(level, pos, true);
        if (tank != null && tank.getBlockState() == state && level.isAreaLoaded(pos, 1)) {
            var ports = MachinePorts.resolve(level, pos, state);
            if (tank.hatch != null) tank.hatch.flush(level);
            if (ports.holds(level, pos, state)) {
                tank.checkingOutputs = true;
                tank.refused = null;
                try {
                    stroke(level, pos, state, tank, ports);
                } finally {
                    tank.checkingOutputs = false;
                }
            }
        }
        if (PowerCableBlock.loaded(level, pos) != null && level.getBlockState(pos).is(this))
            level.scheduleTick(pos, this, PowerWindow.TICKS);
    }

    public enum Die {
        IRON(FEED, PRODUCT, Items.IRON_NUGGET, Items.IRON_INGOT),
        COPPER(REAGENT, BYPRODUCT, Items.COPPER_NUGGET, Items.COPPER_INGOT);

        public final Role input, output;
        public final Item grain, bar;
        Die(Role input, Role output, Item grain, Item bar) {
            this.input = input;
            this.output = output;
            this.grain = grain;
            this.bar = bar;
        }

        public Item product(boolean formed) {
            if (!formed) return bar;
            return this == IRON ? io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.IRON_BLANK.get()
                    : io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.COPPER_STRIP.get();
        }

        public Die other() { return this == IRON ? COPPER : IRON; }

        public int filled(int display) { return this == IRON ? display % 10 : display / 10; }

        private int queued(ProcessBuffer unit) {
            return unit.hatch == null ? 0 : Math.clamp(unit.hatch.staged(input, grain), 0, PIECES);
        }
    }

    private static void stroke(ServerLevel level, BlockPos pos, BlockState state, ProcessBuffer unit, MachinePorts ports) {
        boolean lastCopper = unit.accelerated();
        if (level.hasNeighborSignal(pos)) {
            report(level, pos, unit, ports, PAUSED, lastCopper, false, null);
            return;
        }
        // Advance the selector only on delivery. If either casting chute is
        // blocked, check the other die before requesting a single joule.
        var first = lastCopper ? Die.IRON : Die.COPPER;
        Die ready = null;
        Role jam = null;
        for (int i = 0; i < 2; i++) {
            var die = i == 0 ? first : first.other();
            var plan = load(level, pos, ports, die);
            if (plan == null) continue;
            if (discharge(level, pos, ports, die, plan)) {
                ready = die;
                break;
            }
            if (jam == null) jam = die.output;
        }
        if (ready == null) {
            report(level, pos, unit, ports, jam != null ? JAMMED : NO_STOCK, lastCopper, false, jam);
            return;
        }
        var face = ports.side(ready.output);
        var mount = pos.relative(face);
        boolean formed = FormingDieBlock.attached(PowerCableBlock.loaded(level,mount),face);
        int work = formed ? WORK_J + FORM_J : WORK_J;
        int before = unit.joules();
        var power = GridWork.pulse(level, pos, state, work, WORK_J);
        if (!ports.holds(level, pos, state) || unit.isRemoved() || level.hasNeighborSignal(pos)) return;
        if (power != GridWork.READY) {
            boolean advanced = unit.joules() > before;
            report(level, pos, unit, ports, advanced ? RUNNING : UNPOWERED, lastCopper, false, advanced ? null : POWER);
            return;
        }

        // Rebuild the complete operation after any neighbour reaction to
        // the draw. If the load is no longer valid, retain payment, not stock.
        var live = load(level, pos, ports, ready);
        if (live == null || !discharge(level, pos, ports, ready, live)
                || !ports.holds(level, pos, state) || unit.isRemoved() || unit.joules() < work
                || formed != FormingDieBlock.attached(PowerCableBlock.loaded(level,mount),face)) return;
        GridWork.spend(level, pos, state, work);
        live.release();
        if (!ports.holds(level, pos, state) || unit.isRemoved()) return;
        WorkshopMeter.observe(unit, level.getGameTime(), ready.product(formed), 1, true);
        if (formed) FormingDieBlock.strike(level,mount,face);
        report(level, pos, unit, ports, RUNNING, ready == Die.COPPER, true, null);
    }

    private static @Nullable Batch load(ServerLevel level, BlockPos site, MachinePorts ports, Die die) {
        var input = site.relative(ports.side(die.input));
        if (!ComparatorOutput.canNotify(level, input)) return null;
        var box = WorkshopHatch.input(level, site, die.input, input);
        if (box == null) return null;
        var plan = new Batch(level);
        return plan.reserve(box, die.grain, -PIECES) ? plan : null;
    }

    private static boolean discharge(ServerLevel level, BlockPos site, MachinePorts ports, Die die, Batch plan) {
        var outlet = site.relative(ports.side(die.output));
        boolean formed = FormingDieBlock.attached(PowerCableBlock.loaded(level,outlet),ports.side(die.output));
        return ComparatorOutput.canNotify(level, outlet) && plan.publish(site, die.output, outlet, die.product(formed), 1);
    }

    private static void report(ServerLevel level, BlockPos site, ProcessBuffer unit, MachinePorts ports, int mode,
                               boolean copper, boolean minted, @Nullable Role fault) {
        // A die shows only the actual belt pockets. It does not relay the
        // contents of a chest on the other side of a factory wall.
        int display = Die.IRON.queued(unit) + 10 * Die.COPPER.queued(unit);
        ProcessBuffer.signal(level, site, mode, display, copper, CellEnvelope.outlets(ports, fault == BYPRODUCT),
                minted ? 1 : 0, fault);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer actor) MachinePortsMenu.open(actor, pos);
        return InteractionResult.SUCCESS;
    }

    @Override
    public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var unit = ProcessBuffer.get(level, pos, false);
        int display = unit == null ? 0 : unit.recipe();
        return Component.translatable("status.veilmatics.swage_mill.read",
                Die.IRON.filled(display), Die.COPPER.filled(display));
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        MachinePorts.removed(level, pos);
    }
}
