package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock.Batch;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.simulation.HydraulicLift;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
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

/// The pump sifts the lean host rock beside the selected shaft. It never
/// extracts, refills or clears the finite rich seam below the drill.
public final class HydroHoistBlock extends Block implements PowerInlet, ProcessBuffer.Host, PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final String KEY = "status.veilmatics.hydro_hoist.";
    /// The client interpolates just the last paid slice, not the nominal speed.
    public static final int LANDED = 1 << 12, DRAW_SHIFT = 13;
    public static final int DISCONNECTED = 0, IRON = 1, COPPER = 2, NO_VEIN = 3, NO_FRAME = 4, OVERHANG = 5,
            UNLOADED = 6, STOPPED = 7;

    public HydroHoistBlock(Properties properties) {
        super(properties);
    }

    @Override public boolean acceptsPower(BlockState state, Direction side) {
        return side == Direction.DOWN;
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var face = context.getClickedFace();
        var back = PowerCableBlock.loaded(context.getLevel(), context.getClickedPos().relative(face.getOpposite()));
        return defaultBlockState().setValue(FACING, face.getAxis().isHorizontal() && back != null
                && back.getBlock() instanceof PoweredMineBlock ? face : context.getHorizontalDirection().getOpposite());
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel server && !old.is(this)) {
            HoistFrameBlock.RIG.changed(server, pos);
            server.scheduleTick(pos, this, PowerWindow.TICKS);
        }
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        HoistFrameBlock.RIG.changed(level, pos);
        MachinePorts.removed(level, pos);
    }

    /// A rig can straddle a section edge. An unloaded arm must not turn a
    /// large low-water lift into a small expensive one for a single tick.
    // Keep the original 9 geometry bits, arrival flag and 10-bit draw sample
    // independent of the added weight count. Old client-side stamps decode as zero.
    static final int WEIGHT_SHIFT = DRAW_SHIFT + 10;
    public static int drawn(int program) { return program >>> DRAW_SHIFT & 1023; }

    static int survey(ServerLevel level, BlockPos pos, MachinePorts ports) {
        var rig = HoistFrameBlock.RIG.read(level, pos);
        if (rig.status() == PlantShape.Status.UNLOADED) return UNLOADED;
        if (rig.status() == PlantShape.Status.EMPTY) return NO_FRAME;
        var lift = structure(level, rig);
        if (lift == null) return OVERHANG;
        var source = pos.relative(ports.side(SHAFT));
        return program(lift, PoweredMineBlock.washSource(level, source));
    }

    public static int program(HydraulicLift lift, int source) {
        return lift.weights() << WEIGHT_SHIFT | (lift.pack() & 511) << 3 | source;
    }

    static @Nullable HydraulicLift structure(Level level, PlantShape.View rig) {
        var pos = rig.owner();
        if (pos == null || !rig.active()) return null;
        int height = 0, weights = 0;
        for (var part : rig.parts()) {
            int reach = Math.abs(part.getX() - pos.getX()) + Math.abs(part.getZ() - pos.getZ());
            if (reach > HydraulicLift.REACH) return null;
            if (reach == 0) height++;
            else if (reach == 1) {
                var state = PowerCableBlock.loaded(level, part);
                if (state == null) return null;
                if (state.getBlock() instanceof HoistFrameBlock.Balance) weights++;
            }
        }
        int trays = rig.parts().size() - height - weights;
        if (weights > height * 4 || trays > HydraulicLift.capacity(height, weights)) return null;
        return new HydraulicLift(height, trays, weights);
    }

    public static int source(int program) { return program & 7; }

    public static @Nullable HydraulicLift profile(int program) {
        int height = program >>> 3 & 7, trays = program >>> 6 & 63, weights = program >>> WEIGHT_SHIFT & 31;
        // A menu may receive the two size fields on consecutive packets.
        if (height < 1 || height > HydraulicLift.HEIGHT || weights > height * 4
                || trays > HydraulicLift.capacity(height, weights)) return null;
        return new HydraulicLift(height, trays, weights);
    }

    public static @Nullable Item ore(int program) {
        return switch (source(program)) {
            case IRON -> Items.RAW_IRON;
            case COPPER -> Items.RAW_COPPER;
            default -> null;
        };
    }

    public static Component problem(int program) {
        return Component.translatable(KEY + switch (source(program)) {
            case NO_VEIN -> "vein";
            case NO_FRAME -> "frame";
            case OVERHANG -> "long";
            case UNLOADED -> "unloaded";
            case STOPPED -> "paused";
            default -> "support";
        });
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
                    lift(level, pos, state, ports, tank);
                } finally {
                    tank.checkingOutputs = false;
                }
            }
        }
        if (level.getBlockState(pos).is(this)) level.scheduleTick(pos, this, PowerWindow.TICKS);
    }

    private static void lift(ServerLevel level, BlockPos pos, BlockState state, MachinePorts ports, ProcessBuffer tank) {
        int program = survey(level, pos, ports);
        var lift = profile(program);
        var ore = ore(program);
        int progress = lift == null ? 0 : Math.min(lift.joules(), tank.joules()) * 100 / lift.joules();
        if (source(program) == UNLOADED || !level.isAreaLoaded(pos, 1)) {
            report(level, pos, ports, IDLE, UNLOADED, 0, null);
            return;
        }
        if (SignalLanes.held(level,pos) || source(program) == STOPPED) {
            report(level, pos, ports, PAUSED, program, progress, null);
            return;
        }
        if (lift == null || ore == null) {
            report(level, pos, ports, NO_STOCK, program, progress, lift == null ? null : SHAFT);
            return;
        }
        if (tank.waterMb() < lift.waterMb()) {
            report(level, pos, ports, DRY, program, progress, WATER);
            return;
        }
        var destination = pos.relative(ports.side(PRODUCT));
        if (!ComparatorOutput.canNotify(level, destination)
                || !new Batch(level).publish(pos, PRODUCT, destination, ore, lift.tiers())) {
            report(level, pos, ports, JAMMED, program, progress, PRODUCT);
            return;
        }

        int before = tank.joules();
        var stage = GridWork.advance(level, pos, state, lift.joules(), HydraulicLift.PERIOD);
        if (!ports.holds(level, pos, state) || tank.isRemoved()) return;
        if (stage != GridWork.READY) {
            boolean wet = tank.joules() > before;
            if (wet) WorkshopMeter.observe(tank, level.getGameTime(), ore, 0, true);
            report(level, pos, ports, wet ? RUNNING : UNPOWERED, program | (tank.joules() - before) << DRAW_SHIFT,
                    tank.joules() * 100 / lift.joules(), wet ? null : POWER);
            return;
        }

        /// A synchronous power transfer may have moved a port, a frame or a receiver.
        if (SignalLanes.held(level,pos) || survey(level, pos, ports) != program) return;
        try (var water = ProcessBuffer.reserveWater(level, pos, lift.waterMb())) {
            if (water == null) return;
            var batch = new Batch(level);
            if (!batch.publish(pos, PRODUCT, destination, ore, lift.tiers())
                    || !ports.holds(level, pos, state) || tank.isRemoved() || tank.joules() < lift.joules()) return;
            GridWork.spend(level, pos, state, lift.joules());
            batch.release();
            water.commit();
            if (!tank.isRemoved() && ports.holds(level, pos, state))
                CrystalPanBlock.collect(level, pos, ports, source(program), lift.tiers());
        }
        RefluxStillBlock.collect(level, pos, lift.waterMb());
        PlantMilestone.HOIST.earn(level);
        if (tank.isRemoved() || !ports.holds(level, pos, state)) return;
        WorkshopMeter.observe(tank, level.getGameTime(), ore, lift.tiers(), true);
        int lastDraw = Math.max(0, lift.joules() - before);
        report(level, pos, ports, RUNNING, program | LANDED | lastDraw << DRAW_SHIFT, 100, null);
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
        if (SignalLanes.held(level,pos)) return Component.translatable(KEY + "held");
        int program = survey(level, pos, MachinePorts.resolve(level, pos, state));
        var lift = profile(program);
        var ore = ore(program);
        if (lift == null || ore == null) return problem(program);
        return Component.translatable(KEY + "read", ore.getDefaultInstance().getHoverName(),
                lift.perMinute(), lift.watts(), lift.waterMb());
    }
}
