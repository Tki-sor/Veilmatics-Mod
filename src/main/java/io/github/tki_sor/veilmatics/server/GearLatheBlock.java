package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock.Batch;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static io.github.tki_sor.veilmatics.server.ProcessBuffer.*;

/// A common drive turns a gang of up to four arbors. Each occupied arbor
/// cuts a pair of blanks; neither the empty saddles nor a jam consume power.
public final class GearLatheBlock extends MineralMillBlock {
    public static final int WORK_J = 8000, CYCLE = 80, PAIR = 2;
    static final String KEY = "status.veilmatics.gear_lathe.";
    private static final VoxelShape BED = Block.box(0, 0, 0, 16, 13, 16);

    public GearLatheBlock(BlockBehaviour.Properties properties) {
        super(properties, WORK_J, CYCLE, 0);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return BED;
    }

    @Override public int tankCapacity() { return 0; }
    @Override boolean accepts(Item material) { return material == ContentRegistry.STEEL_PLATE.get(); }
    @Override int feedCount() { return IndexingHeadBlock.MAX; }
    @Override Cuts cuts(BlockState state, Item material) {
        return new Cuts(1, ContentRegistry.STEEL_GEAR.get(), PAIR, null, 0);
    }
    @Override void delivered(ServerLevel level, int program) {}

    public static int rack(int program) { return program >>> 4 & 4095; }
    public static int seats(int program) { return IndexingHeadBlock.size(rack(program)); }
    public static int active(int program) { return Math.min(program & 7, seats(program)); }
    public static boolean delivered(int program) { return (program & 8) != 0; }
    public static int start(int program) { return program >>> 16 & 127; }

    private static int percent(int joules, int count) {
        return Math.clamp(joules * 100 / (Math.max(1, count) * WORK_J), 0, 100);
    }

    private static void show(ServerLevel level, BlockPos pos, MachinePorts ports, int mode, int rack,
                             int count, int before, int after, boolean paid, @Nullable Role fault) {
        int program = count | (paid ? 8 : 0) | (rack << 4) | (percent(before, count) << 16);
        ProcessBuffer.signal(level, pos, mode, program, false, CellEnvelope.outlets(ports, false),
                percent(after, count), fault);
    }

    private static boolean reserve(Batch draft, Container source, int count) {
        return draft.reserve(source, ContentRegistry.STEEL_PLATE.get(), -count);
    }

    private static boolean gears(Batch draft, BlockPos pos, BlockPos outlet, int count) {
        return draft.publish(pos, PRODUCT, outlet, ContentRegistry.STEEL_GEAR.get(), count * PAIR);
    }

    @Override
    void stroke(ServerLevel level, BlockPos pos, BlockState state, ProcessBuffer drive, MachinePorts ports) {
        int rack = IndexingHeadBlock.rack(level, pos);
        int width = IndexingHeadBlock.size(rack);
        int before = drive.joules();
        int booked = Math.min(width, drive.latheWidth);
        if (level.hasNeighborSignal(pos)) {
            show(level, pos, ports, PAUSED, rack, booked, before, before, false, null);
            return;
        }
        var inlet = pos.relative(ports.side(FEED));
        var outlet = pos.relative(ports.side(PRODUCT));
        var source = WorkshopHatch.input(level, pos, FEED, inlet);
        if (!ComparatorOutput.canNotify(level, inlet) || !ComparatorOutput.canNotify(level, outlet)) return;

        // The first paid window fixes this cut. Plates arriving through a
        // belt during the pass queue for the next one instead of rewinding it.
        // If a saddle or the stock disappears we may narrow, never overdraw.
        int count = booked == 0 ? width : booked;
        boolean stocked = false;
        for (; count > 0; --count) {
            var plan = new Batch(level);
            if (source == null) break;
            if (!reserve(plan, source, count)) continue;
            stocked = true;
            drive.refused = null;
            if (gears(plan, pos, outlet, count)) break;
        }
        if (source == null || count == 0) {
            show(level, pos, ports, stocked ? JAMMED : NO_STOCK, rack, stocked ? Math.max(1, booked) : 0,
                    before, before, false, stocked ? PRODUCT : FEED);
            return;
        }

        int cost = WORK_J * count;
        var work = GridWork.advance(level, pos, state, cost, CYCLE);
        if (!ports.holds(level, pos, state) || drive.isRemoved()) return;
        int now = drive.joules();
        if (now > 0 && drive.latheWidth != count) {
            drive.latheWidth = count;
            drive.setChanged();
        }
        if (work == GridWork.READY) {
            // A grid callback can alter ports, containers or the bed itself.
            if (level.hasNeighborSignal(pos) || IndexingHeadBlock.rack(level, pos) != rack) return;
            var live = new Batch(level);
            var current = WorkshopHatch.input(level, pos, FEED, inlet);
            if (current == null || !reserve(live, current, count) || !gears(live, pos, outlet, count)
                    || drive.isRemoved() || !ports.holds(level, pos, state) || drive.joules() < cost) return;
            drive.latheWidth = 0;
            GridWork.spend(level, pos, state, cost);
            live.release();
            if (drive.isRemoved() || !ports.holds(level, pos, state)) return;
            WorkshopMeter.observe(drive, level.getGameTime(), ContentRegistry.STEEL_GEAR.get(), count * PAIR, true);
            show(level, pos, ports, RUNNING, rack, count, before, cost, true, null);
        } else if (now > before) {
            WorkshopMeter.observe(drive, level.getGameTime(), ContentRegistry.STEEL_GEAR.get(), 0, true);
            show(level, pos, ports, RUNNING, rack, count, before, now, false, null);
        } else {
            show(level, pos, ports, UNPOWERED, rack, count, before, now, false, POWER);
        }
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer actor) MachinePortsMenu.open(actor, pos);
        return InteractionResult.SUCCESS;
    }

    static Component status(ServerLevel level, BlockPos pos) {
        var unit = ProcessBuffer.get(level, pos, false);
        int width = IndexingHeadBlock.size(IndexingHeadBlock.rack(level, pos));
        int active = unit == null ? 0 : Math.min(width, active(unit.recipe()));
        int done = unit == null ? 0 : unit.assemblyTicks();
        return Component.translatable(KEY + "read", active, width, done);
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return status(level, pos);
    }
}
