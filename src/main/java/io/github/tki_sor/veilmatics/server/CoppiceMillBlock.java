package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock.Batch;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.simulation.Coppice;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static io.github.tki_sor.veilmatics.server.ProcessBuffer.*;

/// A powered cutter shared by connected coppice trays. New beds alter only
/// future energy requests. Removing them never turns a partial stem into a log.
public final class CoppiceMillBlock extends Block implements PowerInlet, ProcessBuffer.Host, PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final String KEY = "status.veilmatics.coppice.";

    public CoppiceMillBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override public boolean acceptsPower(BlockState state, Direction side) {
        return side == Direction.DOWN;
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
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel server && !old.is(this)) {
            CoppiceBedBlock.ORCHARD.changed(server, pos);
            server.scheduleTick(pos, this, PowerWindow.TICKS);
        }
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        CoppiceBedBlock.ORCHARD.changed(level, pos);
        MachinePorts.removed(level, pos);
    }

    static int exposure(ServerLevel level, BlockPos pos) {
        return exposure(level, pos, null);
    }

    static int exposure(ServerLevel level, BlockPos pos, @Nullable CanopySurvey map) {
        var grove = CoppiceBedBlock.ORCHARD.read(level, pos);
        if (!grove.active()) {
            int fault = switch (grove.status()) {
                case EMPTY -> Coppice.EMPTY;
                case UNBOUND -> Coppice.ORPHAN;
                case CONFLICT -> Coppice.SHARED;
                case UNLOADED -> Coppice.UNSEEN;
                case TOO_LARGE -> Coppice.WIDE;
                default -> throw new IllegalStateException();
            };
            return Coppice.pack(0, 0, fault);
        }
        int count = grove.parts().size();
        boolean sky = level.dimensionType().hasSkyLight() && !level.dimensionType().hasCeiling();
        boolean night = sky && level.isDarkOutside();
        // Even after dark an open inspection map distinguishes a roof from a
        // clear bed waiting for dawn. Closed machines skip the entire scan.
        var mill = grove.owner();
        boolean receiver = mill != null && CanopyOpticBlock.linked(level, mill.above());
        if (map == null && !receiver && (!sky || night))
            return Coppice.pack(count, 0, night ? Coppice.NIGHT : Coppice.ROOF);
        int exposed = 0, optics = 0, index = 0;
        for (var bed : grove.parts()) {
            // With translucent leaf models two beds in one sun column still
            // share one crown. The shape is bounded; no search for trees.
            boolean top = uppermost(grove, bed);
            boolean clear = sky && top && SkyExposure.above(level, bed);
            boolean served = receiver && (!clear || night) && CanopyOpticBlock.fitted(level, bed.above(), false);
            if (clear && !night) exposed++;
            else if (served) optics++;
            if (map != null) map.set(index++, Coppice.crown(bed.getX() - pos.getX(), bed.getY() - pos.getY(),
                    bed.getZ() - pos.getZ(), top, clear) | (served ? Coppice.HOOD : 0));
        }
        return Coppice.profile(count, exposed, optics, night);
    }

    /// A module quote assumes full daylight, never two crowns in one shaft.
    static int canopies(PlantShape.View grove) {
        int count = 0;
        for (var bed : grove.parts()) if (uppermost(grove, bed)) count++;
        return count;
    }

    private static boolean uppermost(PlantShape.View grove, BlockPos bed) {
        for (var other : grove.parts()) {
            if (other.getY() > bed.getY() && other.getX() == bed.getX() && other.getZ() == bed.getZ()) return false;
        }
        return true;
    }

    public static Component detail(int program) {
        int lit = Coppice.lit(program);
        if (lit == 0) return Component.translatable(KEY + "fault." + Coppice.fault(program));
        if (Coppice.lenses(program) > 0)
            return Component.translatable(KEY + "optic.read", Coppice.sun(program), Coppice.lenses(program),
                    Coppice.watts(lit), Coppice.cycle(lit) / 20.0);
        return Component.translatable(KEY + "read", lit, Coppice.beds(program), Coppice.watts(lit),
                Coppice.cycle(lit) / 20.0, Coppice.WATER_MB);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        var tank = ProcessBuffer.get(level, pos, true);
        if (tank != null && tank.getBlockState() == state) {
            var ports = MachinePorts.resolve(level, pos, state);
            if (tank.hatch != null && level.isAreaLoaded(pos, 1)) tank.hatch.flush(level);
            if (ports.holds(level, pos, state)) {
                tank.checkingOutputs = true;
                tank.refused = null;
                try {
                    prune(level, pos, state, ports, tank);
                } finally {
                    tank.checkingOutputs = false;
                }
            }
        }
        if (level.getBlockState(pos).is(this)) level.scheduleTick(pos, this, PowerWindow.TICKS);
    }

    private static void prune(ServerLevel level, BlockPos pos, BlockState state, MachinePorts ports, ProcessBuffer tank) {
        int program = exposure(level, pos);
        int lit = Coppice.lit(program);
        int progress = Math.min(Coppice.JOULES, tank.joules()) * 100 / Coppice.JOULES;
        if (Coppice.fault(program) == Coppice.UNSEEN || !level.isAreaLoaded(pos, 1)) {
            report(level, pos, ports, IDLE, Coppice.pack(0, 0, Coppice.UNSEEN), progress, null);
            return;
        }
        if (level.hasNeighborSignal(pos)) {
            report(level, pos, ports, PAUSED, program, progress, null);
            return;
        }
        if (lit == 0) {
            report(level, pos, ports, NO_STOCK, program, progress, null);
            return;
        }
        var log = Items.OAK_LOG;
        if (tank.waterMb() < Coppice.WATER_MB) {
            report(level, pos, ports, DRY, program, progress, WATER);
            return;
        }
        var destination = pos.relative(ports.side(PRODUCT));
        if (!ComparatorOutput.canNotify(level, destination)
                || !new Batch(level).publish(pos, PRODUCT, destination, log, 1)) {
            report(level, pos, ports, JAMMED, program, progress, PRODUCT);
            return;
        }

        int before = tank.joules();
        int sunlight = Coppice.sun(program), hoods = Coppice.lenses(program);
        if (sunlight > 0)
            GridWork.pulse(level, pos, state, Coppice.JOULES, sunlight * Coppice.WINDOW_J);
        if (!ports.holds(level, pos, state) || tank.isRemoved()) return;
        int optical = 0;
        if (hoods > 0 && tank.joules() < Coppice.JOULES && !level.hasNeighborSignal(pos)) {
            // A transfer may trigger a redstone change. Never pre-buy the
            // next log and never write payment into a replacement machine.
            optical = CanopyOpticBlock.draw(level, pos.above(), hoods, Coppice.JOULES - tank.joules());
            if (tank.isRemoved() || level.getBlockState(pos) != state) return;
            if (optical > 0) tank.store(tank.joules() + optical);
            if (!ports.holds(level, pos, state)) return;
        }
        int receipt = optical > 0 ? program | Coppice.LENS_ACTIVE : program;
        if (tank.joules() < Coppice.JOULES) {
            boolean wet = tank.joules() > before;
            if (wet) WorkshopMeter.observe(tank, level.getGameTime(), log, 0, true);
            report(level, pos, ports, wet ? RUNNING : UNPOWERED, receipt | (tank.joules() - before) << Coppice.DRAW,
                    tank.joules() * 100 / Coppice.JOULES, wet ? null : POWER);
            return;
        }

        /// A synchronous power transfer may have moved a port, a bed or a receiver.
        if (level.hasNeighborSignal(pos) || exposure(level, pos) != program) return;
        try (var water = ProcessBuffer.reserveWater(level, pos, Coppice.WATER_MB)) {
            if (water == null) return;
            var batch = new Batch(level);
            if (!batch.publish(pos, PRODUCT, destination, log, 1)
                    || !ports.holds(level, pos, state) || tank.isRemoved() || tank.joules() < Coppice.JOULES) return;
            GridWork.spend(level, pos, state, Coppice.JOULES);
            batch.release();
            water.commit();
        }
        if (tank.isRemoved() || !ports.holds(level, pos, state)) return;
        WorkshopMeter.observe(tank, level.getGameTime(), log, 1, true);
        int lastDraw = Math.max(0, Coppice.JOULES - before);
        report(level, pos, ports, RUNNING, receipt | Coppice.CUT | lastDraw << Coppice.DRAW, 100, null);
    }

    private static void report(ServerLevel level, BlockPos pos, MachinePorts ports, int mode,
                               int program, int progress, @Nullable Role fault) {
        ProcessBuffer.signal(level, pos, mode, program, false, CellEnvelope.outlets(ports, false), progress, fault);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                         BlockHitResult hit) {
        if (player instanceof ServerPlayer actor) MachinePortsMenu.open(actor, pos);
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return detail(exposure(level, pos));
    }
}
