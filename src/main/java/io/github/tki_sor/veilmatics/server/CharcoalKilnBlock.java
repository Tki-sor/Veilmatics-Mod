package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static io.github.tki_sor.veilmatics.server.ProcessBuffer.*;

import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock.Batch;
import io.github.tki_sor.veilmatics.simulation.KilnCycle;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// The furnace pays for a load when its shutters close. Connected chambers
/// are sockets, not extra inventories or tickers. The heat left over from a
/// short load is a number of future logs, not a second stack of Charcoal.
public final class CharcoalKilnBlock extends Block implements ProcessBuffer.Host, PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty SEALED = BooleanProperty.create("sealed");
    public static final BooleanProperty RECOVERY = BooleanProperty.create("recovery_only");
    public static final IntegerProperty HEAT = IntegerProperty.create("heat", 0, KilnCycle.MAX_HEAT);
    public static final String KEY = "status.veilmatics.charcoal_kiln.";
    private static final int FLAGS = UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE;
    private static final VoxelShape BODY = Shapes.or(box(0,0,0,16,4,16), box(1,4,1,15,13,15),
            box(4,13,4,12,16,12));

    public CharcoalKilnBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH)
                .setValue(RECOVERY, false).setValue(SEALED, false).setValue(HEAT, 0));
    }

    @Override public int tankCapacity() { return 0; }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, SEALED, RECOVERY, HEAT);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return BODY;
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override protected BlockState rotate(BlockState state, Rotation turn) {
        return state.setValue(FACING, turn.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel server && !old.is(this)) server.scheduleTick(pos, this, PowerWindow.TICKS);
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        MachinePorts.removed(level, pos);
        if (state.getValue(HEAT) != 0) ComparatorOutput.update(level, pos, this);
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side) {
        return state.getValue(HEAT);
    }

    static boolean timber(ItemStack log) {
        return log.is(ItemTags.LOGS_THAT_BURN) && log.getComponentsPatch().isEmpty();
    }

    private static @Nullable Item coal(@Nullable Container box) {
        if (box != null) for (int i = 0; i < box.getContainerSize(); i++) {
            var stack = box.getItem(i);
            if (FurnaceFuelPort.ordinary(stack)) return stack.getItem();
        }
        return null;
    }

    private static Item[] gather(Container stock, int room) {
        var logs = new Item[room];
        int n = 0;
        for (int i = 0; n < room && i < stock.getContainerSize(); i++) {
            var item = stock.getItem(i);
            if (!timber(item)) continue;
            int count = Math.min(item.getCount(), room - n);
            Arrays.fill(logs, n, n + count, item.getItem());
            n += count;
        }
        return n == room ? logs : Arrays.copyOf(logs, n);
    }

    /// One reservation per species, even when a double chest has mixed rows.
    private static boolean reserve(Batch plan, Container stock, Item[] logs) {
        next: for (int i = 0; i < logs.length; i++) {
            for (int j = 0; j < i; j++) if (logs[j] == logs[i]) continue next;
            int amount = 1;
            for (int j = i + 1; j < logs.length; j++) if (logs[j] == logs[i]) amount++;
            if (!plan.reserve(stock, logs[i], -amount)) return false;
        }
        return true;
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        var unit = ProcessBuffer.get(level, pos, true);
        if (unit != null && unit.getBlockState() == state && level.isAreaLoaded(pos, 2)) {
            var ports = MachinePorts.resolve(level, pos, state);
            if (unit.hatch != null) unit.hatch.flush(level);
            if (ports.holds(level, pos, state) && !unit.isRemoved()) {
                unit.checkingOutputs = true;
                unit.refused = null;
                try {
                    if (level.hasNeighborSignal(pos)) report(level, pos, unit, PAUSED, ports, null);
                    else if (unit.kiln == null) charge(level, pos, state, unit, ports);
                    else fire(level, pos, state, unit, ports, unit.kiln);
                } finally {
                    unit.checkingOutputs = false;
                }
            }
        }
        if (level.getBlockState(pos).is(this)) level.scheduleTick(pos, this, PowerWindow.TICKS);
    }

    private static void report(ServerLevel level, BlockPos pos, ProcessBuffer unit, int mode,
                               MachinePorts ports, MachinePorts.@Nullable Role fault) {
        if (unit.isRemoved()) return;
        int program = unit.kiln == null ? 0 : unit.kiln.stage();
        ProcessBuffer.signal(level, pos, mode, program, false, ports.side(PRODUCT).ordinal(), 0, fault);
    }

    private static boolean outlet(ServerLevel level, BlockPos pos, MachinePorts ports, Batch plan, int count) {
        var exit = pos.relative(ports.side(PRODUCT));
        return ComparatorOutput.canNotify(level, exit) && plan.publish(pos, PRODUCT, exit, Items.CHARCOAL, count);
    }

    private static void charge(ServerLevel level, BlockPos pos, BlockState state, ProcessBuffer unit, MachinePorts ports) {
        if (state.getValue(SEALED)) {
            level.setBlock(pos, state.setValue(SEALED, false), FLAGS);
            return;
        }
        var inlet = pos.relative(ports.side(FEED));
        var stock = WorkshopHatch.input(level, pos, FEED, inlet);
        int sockets = KilnChamberBlock.sockets(level, pos);
        var available = stock == null ? null : gather(stock, 1 + Integer.bitCount(sockets));
        if (available == null || available.length == 0) {
            report(level, pos, unit, NO_STOCK, ports, FEED);
            return;
        }
        int held = state.getValue(HEAT);
        var bridge = held >= available.length ? null : HeatBridgeBlock.kilnHeat(level, pos);
        var grate = pos.relative(ports.side(FUEL));
        var fuel = held >= available.length || bridge != null || state.getValue(RECOVERY)
                ? null : WorkshopHatch.input(level, pos, FUEL, grate);
        var kind = coal(fuel);
        var cycle = new KilnCycle(held, available.length, bridge != null, kind != null);
        if (cycle.count() == 0) {
            report(level, pos, unit, UNPOWERED, ports, state.getValue(RECOVERY) ? null : FUEL);
            return;
        }
        if (!outlet(level, pos, ports, new Batch(level), cycle.count())) {
            report(level, pos, unit, JAMMED, ports, PRODUCT);
            return;
        }
        var logs = available.length == cycle.count() ? available : Arrays.copyOf(available, cycle.count());
        var claim = new Batch(level);
        if (!ComparatorOutput.canNotify(level, inlet) || !reserve(claim, stock, logs)) return;
        if (cycle.ignite() && (fuel == null || kind == null || !ComparatorOutput.canNotify(level, grate)
                || !claim.reserve(fuel, kind, -1))) return;
        if (unit.isRemoved() || !ports.holds(level, pos, state) || level.hasNeighborSignal(pos)) return;
        var sealed = state.setValue(SEALED, true).setValue(HEAT, cycle.left());
        if (bridge != null) {
            if (!ComparatorOutput.canNotify(level, bridge.pos()) || !bridge.begin(level, pos, sealed)) return;
        } else if (!level.setBlock(pos, sealed, FLAGS)) return;
        unit.kiln = new KilnCharge(logs, cycle.occupied(sockets), cycle.recover());
        unit.setChanged();
        claim.release();
        if (bridge != null) ComparatorOutput.update(level, bridge.pos(), bridge.state().getBlock());
        if (held != cycle.left()) ComparatorOutput.update(level, pos, sealed.getBlock());
        if (!unit.isRemoved() && ports.holds(level, pos, sealed)) {
            WorkshopMeter.observe(unit, level.getGameTime(), Items.CHARCOAL, 0, false);
            report(level, pos, unit, RUNNING, ports, null);
        }
    }

    private static void fire(ServerLevel level, BlockPos pos, BlockState state, ProcessBuffer unit,
                             MachinePorts ports, KilnCharge load) {
        if (load.elapsed < KilnCycle.TICKS) {
            if ((load.sockets & ~KilnChamberBlock.sockets(level, pos)) != 0) {
                report(level, pos, unit, PAUSED, ports, null);
                return;
            }
            load.elapsed = Math.min(KilnCycle.TICKS, load.elapsed + PowerWindow.TICKS);
            unit.setChanged();
            if (load.elapsed < KilnCycle.TICKS) {
                WorkshopMeter.observe(unit, level.getGameTime(), Items.CHARCOAL, 0, false);
                report(level, pos, unit, RUNNING, ports, null);
                return;
            }
        }
        var delivery = new Batch(level);
        if (!outlet(level, pos, ports, delivery, load.timber.length)) {
            report(level, pos, unit, JAMMED, ports, PRODUCT);
            return;
        }
        if (unit.isRemoved() || !ports.holds(level, pos, state) || unit.kiln != load) return;
        var empty = state.setValue(SEALED, false);
        if (!level.setBlock(pos, empty, FLAGS)) return;
        unit.kiln = null;
        unit.setChanged();
        delivery.release();
        if (unit.isRemoved() || !ports.holds(level, pos, empty)) return;
        WorkshopMeter.observe(unit, level.getGameTime(), Items.CHARCOAL, load.timber.length, false);
        if (!level.hasNeighborSignal(pos)) charge(level, pos, empty, unit, ports);
        else report(level, pos, unit, PAUSED, ports, null);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
            BlockHitResult hit) {
        if (!(player instanceof ServerPlayer actor) || !(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        if (!actor.isSecondaryUseActive()) MachinePortsMenu.open(actor, pos);
        else {
            if (!MachinePorts.permitted(actor, server, pos) || level.getBlockState(pos) != state) return InteractionResult.FAIL;
            var next = state.cycle(RECOVERY);
            if (level.setBlock(pos, next, FLAGS))
                actor.sendOverlayMessage(Component.translatable(KEY + (next.getValue(RECOVERY) ? "only" : "backup")));
        }
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        int size = 1 + Integer.bitCount(KilnChamberBlock.sockets(level, pos));
        var unit = ProcessBuffer.get(level, pos, false);
        var load = unit == null ? null : unit.kiln;
        if (load != null && load.elapsed < KilnCycle.TICKS && (load.sockets & ~KilnChamberBlock.sockets(level, pos)) != 0)
            return Component.translatable(KEY + "restore");
        if (unit != null && unit.mode() == PAUSED) return Component.translatable(KEY + "paused");
        if (unit != null && unit.mode() == JAMMED) return Component.translatable(KEY + "jam");
        if (load != null) return Component.translatable(KEY + "active", load.timber.length, load.elapsed * 100 / KilnCycle.TICKS,
                state.getValue(HEAT));
        if (unit != null && unit.mode() == UNPOWERED)
            return Component.translatable(KEY + (state.getValue(RECOVERY) ? "bridge" : "fuel"));
        return Component.translatable(KEY + "empty", size, state.getValue(HEAT));
    }
}
