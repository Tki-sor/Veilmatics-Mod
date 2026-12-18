package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock.Batch;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import org.jspecify.annotations.Nullable;

import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static io.github.tki_sor.veilmatics.server.ProcessBuffer.*;

/// Dry crushing, wet separation and copper plating share a feeder and drive.
/// Charge can wait; ingredients never leave until every product fits.
abstract sealed class MineralMillBlock extends Block implements PowerInlet, ProcessBuffer.Host, PowerProbeItem.LocalReadout
        permits OreCrusherBlock, RiffleBlock, PlatingBathBlock, MagneticSeparatorBlock, GlassKilnBlock, GearLatheBlock, TimberMillBlock, OpticalPolisherBlock, BucketDockBlock, ContinuousCasterBlock, SalvageBenchBlock {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private final int work, cycle, wash;

    MineralMillBlock(BlockBehaviour.Properties properties, int work, int cycle, int wash) {
        super(properties);
        this.work = work;
        this.cycle = cycle;
        this.wash = wash;
    }

    final int ratedWatts() { return (int) io.github.tki_sor.veilmatics.simulation.Electrical.watts(work, cycle); }

    public static final int PAID = 4;

    record Cuts(int program, Item product, int count, @Nullable Item residue, int residueCount) {}

    record Reagent(Item item, int count) {}

    @Nullable Reagent reagent() { return null; }

    Reagent reagent(ServerLevel level,BlockPos pos){return reagent();}
    final boolean reserveReagent(Batch batch, BlockPos pos, MachinePorts ports) {
        var need = reagent(batch.level(),pos);
        if (need == null) return true;
        var side = pos.relative(ports.side(REAGENT));
        var stock = WorkshopHatch.input(batch.level(), pos, REAGENT, side);
        return stock != null && ComparatorOutput.canNotify(batch.level(), side)
                && batch.reserve(stock, need.item(), -need.count());
    }

    /// Flat mills have no configurable dressing. When a mounted part changes
    /// while power is being supplied, preserve the credit and retry next stroke.
    int tooling(Level level, BlockPos pos) { return 0; }
    int idleProgram(int tooling) { return 0; }
    int rinse(int tooling) { return wash; }
    int rinse(int tooling, Cuts product) { return rinse(tooling); }
    /// Optional, physical recovery stations must be able to accept their cut
    /// in the very same transaction as the main outputs, water and ore.
    boolean reserveSideCuts(ServerLevel level, BlockPos pos, Batch batch, Cuts cuts, int tooling) { return true; }
    Cuts finish(Cuts direct, int tooling) { return direct; }
    int feedCount() { return 1; }
    abstract boolean accepts(Item material);
    abstract Cuts cuts(BlockState state, Item material);
    int program(Cuts cut, MachinePorts ports) { return cut.program(); }
    int runningProgram(int recipe, int beforeJ) { return recipe; }
    int strokeMark(int beforeJ, int endPercent) { return endPercent; }
    /// A larger fixture may need several normal passes at the same input
    /// wattage. Credit is still denominated in joules, even after a stock swap.
    int passes(int program) { return 1; }
    abstract void delivered(ServerLevel level, int program);

    /// Spent water exists only after the ore, products and water have all committed.
    void discharge(ServerLevel level, BlockPos pos, BlockState state, Cuts cuts, int wash) {
        if (WashGalleryBlock.drains(state)) RefluxStillBlock.collect(level, pos, wash);
    }

    /// Ordinary mills draw from an internal jacket. A line terminal may
    /// require a live network before charging and a fresh claim at hand-off.
    boolean connected(ServerLevel level, BlockPos pos, MachinePorts ports, int program) { return true; }

    boolean settle(ServerLevel level, BlockPos pos, BlockState state, MachinePorts ports, int program, Batch live) {
        GridWork.spend(level, pos, state, work * passes(program));
        live.release();
        return true;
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

    GridWork advance(ServerLevel level,BlockPos pos,BlockState state,int cost,int duration) {
        return GridWork.advance(level,pos,state,cost,duration);
    }

    void stroke(ServerLevel level, BlockPos pos, BlockState state, ProcessBuffer tank, MachinePorts ports) {
        if (level.hasNeighborSignal(pos)) {
            report(level, pos, ports, PAUSED, 0, 0, null);
            return;
        }
        int tooling = tooling(level, pos);
        if (tooling < 0) {
            report(level, pos, ports, PAUSED, idleProgram(tooling), progress(tank), null);
            return;
        }
        var input = pos.relative(ports.side(FEED));
        var source = WorkshopHatch.input(level, pos, FEED, input);
        var material = raw(tank, source);
        if (material == null || source == null) {
            report(level, pos, ports, NO_STOCK, idleProgram(tooling), 0, FEED);
            return;
        }
        var cuts = finish(cuts(state, material), tooling);
        int wash = rinse(tooling, cuts);
        int recipe = program(cuts, ports);
        int passes = passes(recipe);
        int required = work * passes;
        if (tank.waterMb() < wash) {
            report(level, pos, ports, DRY, recipe, progress(tank, required), WATER);
            return;
        }
        var main = pos.relative(ports.side(PRODUCT));
        var tail = pos.relative(ports.side(BYPRODUCT));
        if (!ComparatorOutput.canNotify(level, main) || !ComparatorOutput.canNotify(level, input)
                || cuts.residue() != null && !ComparatorOutput.canNotify(level, tail)) return;
        var plan = new Batch(level);
        if (!plan.reserve(source, material, -feedCount())) {
            report(level, pos, ports, NO_STOCK, recipe, progress(tank, required), FEED);
            return;
        }
        if (!reserveReagent(plan, pos, ports)) {
            report(level, pos, ports, NO_STOCK, recipe, progress(tank, required), REAGENT);
            return;
        }
        if (!plan.publish(pos, PRODUCT, main, cuts.product(), cuts.count())) {
            report(level, pos, ports, JAMMED, recipe, progress(tank, required), PRODUCT);
            return;
        }
        if (cuts.residue() != null && !plan.publish(pos, BYPRODUCT, tail, cuts.residue(), cuts.residueCount())) {
            report(level, pos, ports, JAMMED, recipe, progress(tank, required), BYPRODUCT);
            return;
        }

        if (!reserveSideCuts(level, pos, plan, cuts, tooling)) {
            report(level, pos, ports, JAMMED, recipe, progress(tank, required), BYPRODUCT);
            return;
        }
        if (!connected(level, pos, ports, recipe)) {
            report(level, pos, ports, DRY, recipe, progress(tank, required), WATER);
            return;
        }
        int before = tank.joules();
        var stage = advance(level, pos, state, required, cycle * passes);
        if (!ports.holds(level, pos, state) || tank.isRemoved()) return;
        if (stage != GridWork.READY) {
            boolean working = tank.joules() > before;
            if (working) WorkshopMeter.observe(tank, level.getGameTime(), cuts.product(), 0, true);
            report(level, pos, ports, working ? RUNNING : UNPOWERED, runningProgram(recipe, before), strokeMark(before / passes, progress(tank, required)), working ? null : POWER);
            return;
        }

        // Power transfer can synchronously change the attached inventories.
        if (level.hasNeighborSignal(pos) || tooling(level, pos) != tooling) return;
        try (var water = wash == 0 ? null : ProcessBuffer.reserveWater(level, pos, wash)) {
            if (wash != 0 && water == null) return;
            var current = WorkshopHatch.input(level, pos, FEED, input);
            var live = new Batch(level);
            if (current == null || !eligible(tank, current, material)
                    || !live.reserve(current, material, -feedCount())
                    || !reserveReagent(live, pos, ports)
                    || !live.publish(pos, PRODUCT, main, cuts.product(), cuts.count())
                    || cuts.residue() != null && !live.publish(pos, BYPRODUCT, tail, cuts.residue(), cuts.residueCount())
                    || !reserveSideCuts(level, pos, live, cuts, tooling)
                    || !ports.holds(level, pos, state) || tank.isRemoved() || tank.joules() < required) return;
            if (!settle(level, pos, state, ports, recipe, live)) return;
            if (water != null) water.commit();
        }
        if (wash > 0) discharge(level, pos, state, cuts, wash);
        delivered(level, recipe);
        if (tank.isRemoved() || !ports.holds(level, pos, state)) return;
        WorkshopMeter.observe(tank, level.getGameTime(), cuts.product(), cuts.count(), true);
        report(level, pos, ports, RUNNING, runningProgram(recipe | PAID, before), strokeMark(before / passes, 100), null);
    }

    final int progress(ProcessBuffer tank) {
        return progress(tank, work * passes(tank.recipe()));
    }

    private static int progress(ProcessBuffer tank, int required) {
        return Math.min(required, tank.joules()) * 100 / required;
    }

    boolean eligible(ProcessBuffer tank, Container source, Item item) { return true; }

    @Nullable Item raw(ProcessBuffer tank, @Nullable Container source) {
        if (source != null) for (int slot = 0; slot < source.getContainerSize(); ++slot) {
            var stack = source.getItem(slot);
            if (accepts(stack.getItem()) && ItemStack.isSameItemSameComponents(stack, stack.getItem().getDefaultInstance()))
                return stack.getItem();
        }
        return null;
    }

    static void report(ServerLevel level, BlockPos pos, MachinePorts ports, int mode,
                               int recipe, int progress, @Nullable Role fault) {
        ProcessBuffer.signal(level, pos, mode, recipe, false, CellEnvelope.outlets(ports, fault == BYPRODUCT), progress, fault);
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        MachinePorts.removed(level, pos);
    }
}
