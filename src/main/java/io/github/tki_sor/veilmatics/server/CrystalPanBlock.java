package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock.Batch;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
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
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static io.github.tki_sor.veilmatics.server.ProcessBuffer.*;

/// The hoist carries lean rock from any working column. Only a spent bore
/// sheds dissolved minerals. These are not another draw on the water main.
public final class CrystalPanBlock extends Block implements PowerInlet, ProcessBuffer.Host, PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final String KEY = "status.veilmatics.crystal_pan.";
    public static final int CAPACITY = 8, COST = 6000, CYCLE = 100, WATTS = COST * 20 / CYCLE;
    public static final int IRON = HydroHoistBlock.IRON, COPPER = HydroHoistBlock.COPPER;
    public static final int LANDED = 1 << 6, DRAW_SHIFT = 7;
    private static final int INLET = 0, NO_SHAFT = 1, RICH = 2, WAITING = 3, ASLEEP = 4;
    private static final Direction[] FACES = Direction.values();
    private static final VoxelShape SHELL = Shapes.or(Block.box(1, 0, 1, 15, 8, 15),
            Block.box(0, 2, 0, 16, 6, 16), Block.box(2, 8, 2, 14, 10, 14));

    public CrystalPanBlock(Properties properties) { super(properties); }

    @Override public int tankCapacity() { return 0; }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHELL;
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
                && back.getBlock() instanceof HydroHoistBlock ? face : context.getHorizontalDirection().getOpposite());
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    // Two bits per charge, oldest first. Keep the original mineral when a
    // second rig connects, even across a save, a rotation or a power outage.
    static int restore(int brine) {
        if ((brine >>> (CAPACITY * 2)) != 0) return 0;
        for (int n = brine; n != 0; n >>>= 2) if (product(n) == null) return 0;
        return brine;
    }

    private static int size(int brine) {
        return Integer.SIZE / 2 - Integer.numberOfLeadingZeros(brine) / 2;
    }

    private static int snapshot(int brine) { return brine & 3 | size(brine) << 2; }

    public static int stored(int program) { return program >> 2 & 15; }
    public static int yieldSize(int program) { return (program & 3) == IRON ? 2 : (program & 3) == COPPER ? 4 : 0; }
    public static @Nullable Item product(int program) {
        return switch (program & 3) {
            case IRON -> Items.QUARTZ;
            case COPPER -> Items.AMETHYST_SHARD;
            default -> null;
        };
    }

    private static int condition(ServerLevel level, BlockPos head, int expected) {
        if (!level.isAreaLoaded(head, 1) || !PowerCableBlock.activePosition(level, head)) return ASLEEP;
        var state = level.getBlockState(head);
        if (!(state.getBlock() instanceof PoweredMineBlock)) return NO_SHAFT;
        var info = PoweredMineBlock.mountedReading(level, head, state);
        if (info == null || !info.lode().present()) return NO_SHAFT;
        int actual = switch (info.lode().material()) {
            case IRON -> IRON;
            case COPPER -> COPPER;
            default -> 0;
        };
        if (actual == 0 || expected != 0 && expected != actual) return NO_SHAFT;
        return info.remaining() == 0 ? WAITING : RICH;
    }

    /// Called once at the hoist's commit point, after the precise shaft
    /// and all receivers have been rechecked. Multiple pans share one batch.
    static void collect(ServerLevel level, BlockPos hoist, MachinePorts ports, int kind, int count) {
        boolean checked = false;
        for (var side : FACES) {
            var site = hoist.relative(side);
            var state = PowerCableBlock.loaded(level, site);
            if (state == null || !(state.getBlock() instanceof CrystalPanBlock pan)
                    || !PowerCableBlock.activePosition(level, site) || !level.isAreaLoaded(site, 1)
                    || MachinePorts.resolve(level, site, state).side(SHAFT) != side.getOpposite()
                    || level.hasNeighborSignal(site)) continue;
            if (!checked) {
                if (condition(level, hoist.relative(ports.side(SHAFT)), kind) != WAITING) return;
                checked = true;
            }
            var tank = ProcessBuffer.get(level, site, false);
            if (tank == null || tank.isRemoved()) continue;
            int first = size(tank.brine);
            int take = Math.min(CAPACITY - first, count);
            if (take <= 0) continue;
            for (int i = 0; i < take; i++) tank.brine |= kind << (2 * (first + i));
            tank.setChanged();
            level.scheduleTick(site, pan, PowerWindow.TICKS);
            count -= take;
            if (count == 0) return;
        }
        // Existing pans keep their intake priority. Only the real remainder of
        // this paid, depleted-shaft lift is available to the larger plant.
        for (var side : FACES) {
            var site=hoist.relative(side);var state=PowerCableBlock.loaded(level,site);
            if(state==null || !(state.getBlock() instanceof BrineWorksBlock.Port)
                    || state.getValue(BrineWorksBlock.Port.MODE)!=0 || state.getValue(BrineWorksBlock.Port.FACING)!=side.getOpposite()
                    || !PowerCableBlock.activePosition(level,site))continue;
            if(!checked){if(condition(level,hoist.relative(ports.side(SHAFT)),kind)!=WAITING)return;checked=true;}
            count-=BrineWorksEntity.admit(level,site,side.getOpposite(),kind,count);
            if(count==0)return;
        }
    }

    /// No polling of other machines while dormant. The gauge alone asks
    /// why a dry pan has not received any brine.
    static int sample(ServerLevel level, BlockPos pos, MachinePorts ports, @Nullable ProcessBuffer tank) {
        if (tank != null && tank.brine != 0) return snapshot(tank.brine);
        var site = pos.relative(ports.side(SHAFT));
        var state = PowerCableBlock.loaded(level, site);
        if (state == null || !PowerCableBlock.activePosition(level, site)) return ASLEEP << DRAW_SHIFT;
        if (!(state.getBlock() instanceof HydroHoistBlock)) return INLET;
        var shaft = site.relative(MachinePorts.resolve(level, site, state).side(SHAFT));
        return condition(level, shaft, 0) << DRAW_SHIFT;
    }

    public static Component idle(int program) {
        return Component.translatable(KEY + switch (program >>> DRAW_SHIFT) {
            case NO_SHAFT -> "shaft";
            case RICH -> "rich";
            case WAITING -> "wait";
            case ASLEEP -> "unloaded";
            default -> "inlet";
        });
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        var tank = ProcessBuffer.get(level, pos, false);
        if (tank == null || tank.isRemoved() || tank.getBlockState() != state) return;
        var ports = MachinePorts.resolve(level, pos, state);
        if (tank.hatch != null && level.isAreaLoaded(pos, 1)) tank.hatch.flush(level);
        if (!tank.isRemoved() && ports.holds(level, pos, state)) {
            tank.checkingOutputs = true;
            tank.refused = null;
            try {
                crystallize(level, pos, state, ports, tank);
            } finally {
                tank.checkingOutputs = false;
            }
        }
        if (!tank.isRemoved() && (tank.brine != 0 || tank.hatch != null && tank.hatch.loadedProduct()
                || (tank.recipe() & LANDED) != 0)) level.scheduleTick(pos, this, PowerWindow.TICKS);
    }

    private static void crystallize(ServerLevel level, BlockPos pos, BlockState state, MachinePorts ports, ProcessBuffer tank) {
        int program = snapshot(tank.brine);
        int before = tank.joules();
        int progress = Math.min(before, COST) * 100 / COST;
        var item = product(program);
        if (item == null || !level.isAreaLoaded(pos, 1)) {
            report(level, pos, ports, item == null ? NO_STOCK : IDLE, program, progress, null);
            return;
        }
        if (level.hasNeighborSignal(pos)) {
            report(level, pos, ports, PAUSED, program, progress, null);
            return;
        }
        var dest = pos.relative(ports.side(PRODUCT));
        int units = yieldSize(program);
        if (!ComparatorOutput.canNotify(level, dest) || !new Batch(level).publish(pos, PRODUCT, dest, item, units)) {
            report(level, pos, ports, JAMMED, program, progress, PRODUCT);
            return;
        }
        var stage = GridWork.advance(level, pos, state, COST, CYCLE);
        if (tank.isRemoved() || !ports.holds(level, pos, state) || product(tank.brine) != item) return;
        int drawn = Math.max(0, tank.joules() - before);
        if (stage != GridWork.READY) {
            if (drawn > 0) WorkshopMeter.observe(tank, level.getGameTime(), item, 0, true);
            report(level, pos, ports, drawn > 0 ? RUNNING : UNPOWERED, program | drawn << DRAW_SHIFT,
                    tank.joules() * 100 / COST, drawn > 0 ? null : POWER);
            return;
        }
        var order = new Batch(level);
        if (level.hasNeighborSignal(pos) || !order.publish(pos, PRODUCT, dest, item, units)
                || tank.isRemoved() || !ports.holds(level, pos, state)
                || tank.joules() < COST || product(tank.brine) != item) return;
        tank.brine >>>= 2;
        GridWork.spend(level, pos, state, COST);
        tank.setChanged();
        order.release();
        if (tank.isRemoved() || !ports.holds(level, pos, state)) return;
        WorkshopMeter.observe(tank, level.getGameTime(), item, units, true);
        report(level, pos, ports, RUNNING, program | LANDED | drawn << DRAW_SHIFT, 100, null);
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
        var tank = ProcessBuffer.get(level, pos, false);
        int program = sample(level, pos, MachinePorts.resolve(level, pos, state), tank);
        var product = product(program);
        return product == null ? idle(program) : Component.translatable(KEY + "read", stored(program),
                CAPACITY, yieldSize(program), product.getDefaultInstance().getHoverName(), WATTS);
    }
}
