package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

import io.github.tki_sor.veilmatics.simulation.FuelPriority;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// Snap onto a regular splitter. Only a piece of fuel at the fork calls for
/// a reading. No ticking controller, ghost orders or new ownership of cargo.
public final class FuelBalancerBlock extends Block implements PowerProbeItem.LocalReadout {
    private static final String KEY = "status.veilmatics.fuel_balancer.";
    private static final VoxelShape SHAPE = box(.5, 0, .5, 15.5, 5, 15.5);
    private static final Direction[] SIDES = Direction.values();
    private static final int BATCH = SteamGeneratorBlock.PULSES_PER_BATCH;
    /// No direction means a short, server-only hold for a blocked route.
    public record Stroke(@Nullable Direction side, long at) {}

    private static final int CLOSED = FuelPriority.CLOSED;

    public FuelBalancerBlock(Properties properties) { super(properties); }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return level.getBlockState(pos.below()).is(SPLITTER.get());
    }

    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
                                                Direction side, BlockPos other, BlockState neighbor, RandomSource random) {
        return side == Direction.DOWN && !neighbor.is(SPLITTER.get()) ? Blocks.AIR.defaultBlockState() : state;
    }

    private static int coal(Container box) {
        return RestockGaugeEntity.count(box, Items.COAL) + RestockGaugeEntity.count(box, Items.CHARCOAL);
    }

    /// A half-burnt charge still lasts longer than a dry firebox. Count
    /// the boiler's real fraction as a tie-breaker for equal whole pieces.
    private static int heat(ServerLevel level, ProcessBuffer tank, Direction face, ItemStack fuel) {
        if (!(tank.getBlockState().getBlock() instanceof SteamGeneratorBlock)) return CLOSED;
        var status = WorkshopHatch.admission(level, tank, face, fuel, false);
        if (status != WorkshopHatch.Admission.OPEN && status != WorkshopHatch.Admission.OCCUPIED) return CLOSED;
        var box = WorkshopHatch.firebox(level, tank.getBlockPos());
        return tank.getBlockState().getValue(SteamGeneratorBlock.CHARGE) + (box == null ? 0 : BATCH * coal(box));
    }

    /// One optional buffer bin between the fork and the firebox. Follow only
    /// real takeoffs from that bin. An adjacent passing belt is not a branch.
    private static int burner(ServerLevel level, BlockPos bin, ItemStack fuel, int span) {
        int lowest = CLOSED;
        for (var side : SIDES) {
            var pos = bin.relative(side);
            var state = PowerCableBlock.loaded(level, pos);
            if (state == null) continue;
            if (state.getBlock() instanceof SteamGeneratorBlock) {
                if (TransportBlockEntity.present(level, pos) instanceof ProcessBuffer tank)
                    lowest = Math.min(lowest, heat(level, tank, side.getOpposite(), fuel));
            } else if (span > 0 && state.is(BELT.get()) && TransportBlock.output(state) == side
                    && ConveyorGeometry.inlet(state, pos, side.getOpposite()).equals(bin)) {
                var tail = SupplyLine.fuel(level, bin, side);
                if (tail.length() > span || !(tail.endpoint() instanceof ProcessBuffer tank)) continue;
                int charge = heat(level, tank, tail.flow().getOpposite(), fuel);
                if (charge != CLOSED)
                    lowest = Math.min(lowest, charge + BATCH * (tail.count(Items.COAL) + tail.count(Items.CHARCOAL)));
            }
        }
        return lowest;
    }

    /// Count incoming coal and charcoal together; upstream deliveries to
    /// a common bin share the same stock. Never claim a slot or start a fire.
    static int reserve(ServerLevel level, BlockPos fork, Direction side, ItemStack fuel) {
        var line = SupplyLine.fuel(level, fork, side);
        int span = DemandFeederEntity.REACH - line.length();
        if (!(line.endpoint() instanceof TransportBlockEntity child))
            return leaf(level, line, fuel, span);

        // A trunk can feed one more set of counterweights. Never route
        // through a plain/overridden fork, or recurse down a loop.
        var next = child.getBlockPos();
        if (next.equals(fork) || child.filterKey() != null
                || child.splitMode(level) != TransportBlockEntity.SplitMode.ROUND_ROBIN
                || !level.getBlockState(next.above()).is(FUEL_BALANCER.get())) return CLOSED;
        var front = TransportBlock.output(child.getBlockState());
        int[] stock = new int[3];
        for (int i = 0; i < stock.length; i++) {
            var tail = SupplyLine.fuel(level, next, SplitIndex.side(front, i));
            stock[i] = leaf(level, tail, fuel, span - tail.length());
        }
        var held = child.plainCargo();
        int waiting = line.count(Items.COAL) + line.count(Items.CHARCOAL);
        if (held == Items.COAL || held == Items.CHARCOAL) waiting++;
        return FuelPriority.afterQueue(stock, waiting, BATCH);
    }

    private static int leaf(ServerLevel level, SupplyLine line, ItemStack fuel, int span) {
        if (span < 0) return CLOSED;
        var end = line.endpoint();
        if (end instanceof ProcessBuffer tank) {
            var face = line.flow().getOpposite();
            int pending = line.count(Items.COAL) + line.count(Items.CHARCOAL);
            if (tank.getBlockState().getBlock() instanceof CharcoalKilnBlock) {
                // Only a direct, empty, enabled fuel inlet can request a
                // starter. Never fill the return loop ahead of the kiln.
                return pending == 0 && WorkshopHatch.accepts(level, tank, face, fuel, false)
                        ? FuelPriority.KINDLING : CLOSED;
            }
            int charge = heat(level, tank, face, fuel);
            return charge == CLOSED ? CLOSED : charge + BATCH * pending;
        }
        if (!(end instanceof BarrelBlockEntity store)) return CLOSED;
        var bin = store.getBlockPos();
        var arrivals = new AssemblyArrivals(bin);
        if (!arrivals.inspectBin(level) || !arrivals.fits(store, fuel.getItem())) return CLOSED;
        int charge = burner(level, bin, fuel, span);
        if (charge == CLOSED) return CLOSED;
        int pieces = coal(store) + arrivals.waiting(Items.COAL) + arrivals.waiting(Items.CHARCOAL);
        return pieces * BATCH + charge;
    }

    private static final Component DASH = Component.literal("—");

    private static Component amount(ServerLevel level, BlockPos fork, Direction side, ItemStack fuel) {
        int score = reserve(level, fork, side, fuel);
        if (score == FuelPriority.KINDLING) return Component.translatable(KEY + "starter");
        return score == CLOSED ? DASH : Component.literal(Integer.toString(score / BATCH));
    }

    static Component gauge(ServerLevel level, TransportBlockEntity hub) {
        var fork = hub.getBlockPos();
        if (hub.filterKey() != null || hub.splitMode(level) != TransportBlockEntity.SplitMode.ROUND_ROBIN)
            return Component.translatable(KEY + "override");
        var front = TransportBlock.output(hub.getBlockState());
        var fuel = hub.plainCargo() == Items.CHARCOAL ? Items.CHARCOAL.getDefaultInstance() : Items.COAL.getDefaultInstance();
        var left = amount(level, fork, front.getCounterClockWise(), fuel);
        var through = amount(level, fork, front, fuel);
        var right = amount(level, fork, front.getClockWise(), fuel);
        if (left == DASH && through == DASH && right == DASH) return Component.translatable(KEY + "no_route");
        return Component.translatable(KEY + "stock", left, through, right);
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return TransportBlockEntity.present(level, pos.below()) instanceof TransportBlockEntity hub && hub.getBlockState().is(SPLITTER.get())
                ? gauge(level, hub) : Component.translatable(KEY + "mount");
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                          BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (level instanceof ServerLevel server) player.sendOverlayMessage(readStatus(server, pos, state));
        return InteractionResult.SUCCESS;
    }
}
