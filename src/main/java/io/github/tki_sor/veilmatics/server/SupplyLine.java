package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.TransportBlock.Slope;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/// Read only a short, loaded, outgoing route. Keep live carriers only for
/// this offer, not across ticks: a slope, receiver or upstream arm can move.
record SupplyLine(@Nullable BlockEntity endpoint, Direction flow, int length, List<TransportBlockEntity> traffic,
                  StockPass pass) {
    private enum Purpose { DISPATCH, FEEDER, FUEL }

    SupplyLine(@Nullable BlockEntity endpoint, Direction flow, int length, List<TransportBlockEntity> traffic) {
        this(endpoint, flow, length, traffic, StockPass.DIRECT);
    }

    static final SupplyLine MISSING = new SupplyLine(null, Direction.UP, 0, List.of());
    static final SupplyLine UNKNOWN = new SupplyLine(null, Direction.UP, -2, List.of());
    static final SupplyLine CLOSED = new SupplyLine(null, Direction.UP, -1, List.of());

    int count(Item part) {
        int n = 0;
        for (var held : traffic) if (held.plainCargo() == part) n++;
        return n;
    }

    boolean suppliesSamples() {
        return endpoint instanceof SampleIntake || endpoint instanceof FreightHubEntity;
    }

    /// Stop at the first switchyard. The dock's own trace accepts only a
    /// physical tray, never another switchyard. No graph or recursive scan.
    @Nullable SampleIntake recipient(ServerLevel level, Item item) {
        if (endpoint instanceof SampleIntake lab) return lab;
        return endpoint instanceof FreightHubEntity hub ? hub.sampleOutlet(level, item.getDefaultInstance()) : null;
    }

    static boolean straightLift(BlockState state) {
        return state.getBlock() instanceof TransportBlock.Lift && state.getValue(TransportBlock.Lift.LANDINGS) == 0;
    }

    static SupplyLine follow(ServerLevel level, BlockPos source, Direction flow) {
        return follow(level, source, flow, null);
    }

    /// A gripper removed after dispatch stops future requests, but its
    /// intact bin can still receive a parcel already on the way.
    static SupplyLine follow(ServerLevel level, BlockPos source, Direction flow, @Nullable BlockPos booked) {
        return follow(level, source, flow, booked, Purpose.DISPATCH);
    }

    /// Only a physical feeder can quote a blank against a finished-stock order.
    static SupplyLine feeder(ServerLevel level, BlockPos source, Direction flow) {
        return follow(level, source, flow, null, Purpose.FEEDER);
    }

    /// Use exactly the same turns and slope checks as automatic picking.
    /// A normal barrel is only a fuel stop after its firebox is verified.
    static SupplyLine fuel(ServerLevel level, BlockPos source, Direction flow) {
        return follow(level, source, flow, null, Purpose.FUEL);
    }

    private static SupplyLine follow(ServerLevel level, BlockPos source, Direction flow,
                                     @Nullable BlockPos booked, Purpose purpose) {
        boolean fuel = purpose == Purpose.FUEL;
        var pass = StockPass.DIRECT;
        BlockPos pos = source.relative(flow);
        List<TransportBlockEntity> traffic = List.of();
        // The splitter may discharge straight onto the high lip of a
        // downhill belt. This must follow the same entrance as offer().
        boolean descending = fuel && flow.getAxis().isHorizontal()
                && TransportBlockEntity.available(level, pos) && level.isEmptyBlock(pos);
        if (descending) pos = pos.below();
        boolean processing = false, flat = false, tempered = false;
        for (int n = 0; n <= DemandFeederEntity.REACH; n++) {
            if (!TransportBlockEntity.available(level, pos)) return UNKNOWN;
            var node = TransportBlockEntity.present(level, pos);
            boolean rising = flow == Direction.UP;
            if (!descending && (fuel ? node != null && (node.getBlockState().getBlock() instanceof SteamGeneratorBlock
                    || node.getBlockState().getBlock() instanceof CharcoalKilnBlock
                    || node.getBlockState().is(ContentRegistry.SPLITTER.get())
                        && ConveyorGeometry.admits(node.getBlockState(), flow, false, rising)
                    || WorksCrateBlock.accepts(node.getBlockState()))
                    : !rising && node instanceof AssemblyBed || node instanceof SampleIntake
                    || flat && node instanceof FreightHubEntity || AssemblyCall.sink(level, node)
                    || purpose==Purpose.FEEDER && flat && node instanceof BarFeedTray tray && BarRackCall.port(tray,flow)
                    || purpose==Purpose.FEEDER && node instanceof ProcessBuffer port && MachiningPortBlock.open(port.getBlockState(),flow.getOpposite())
                    || pos.equals(booked) && node != null && WorksCrateBlock.accepts(node.getBlockState()))) {
                // A rolling or diverting head can change a sample's identity
                // or recipient. Never promise that delivery to a lab.
                if (processing && (tempered || !(node instanceof AssemblyBed))) {
                    if (pass == null || pass == StockPass.DIRECT || !AssemblyCall.sink(level, node)) return MISSING;
                    if (node.isRemoved() || !ComparatorOutput.canNotify(level, pos)) return UNKNOWN;
                    return new SupplyLine(node, flow, n, traffic, pass);
                }
                if (node.isRemoved() || !ComparatorOutput.canNotify(level, pos)) return UNKNOWN;
                return new SupplyLine(node, flow, n, traffic);
            }
            if (n == DemandFeederEntity.REACH) return MISSING;
            // Follow the configured charge and discharge, not the front
            // texture. Only the one-plate lane qualifies, never a firebox
            // or coolant spur. This does not enable transfers by itself.
            if (purpose == Purpose.FEEDER && !tempered && flat && !descending && pass != null
                    && node instanceof ProcessBuffer chamber && !node.isRemoved()
                    && chamber.getBlockState().getBlock() instanceof AlloyFurnaceBlock) {
                if (!level.isAreaLoaded(pos, 1)) return UNKNOWN;
                var ports = MachinePorts.resolve(level, pos, chamber.getBlockState());
                if (ports.side(Role.FEED) != flow.getOpposite()) return MISSING;
                flow = ports.side(Role.PRODUCT);
                if (!flow.getAxis().isHorizontal() || flow == ports.side(Role.FEED)) return MISSING;
                pass = pass.alloy(chamber.getBlockState(), SignalLanes.held(level, pos));
                processing = tempered = true;
                flat = false;
                pos = pos.relative(flow);
                var exit = PowerCableBlock.loaded(level, pos);
                if (exit == null) return UNKNOWN;
                if (!WorksCrateBlock.accepts(exit) && !exit.is(ContentRegistry.BELT.get())) return MISSING;
                continue;
            }
            if (!(node instanceof TransportBlockEntity belt) || belt.isRemoved()) {
                // A roof over a down-ramp occupies the exact cell where
                // we would normally look for an air gap. Do not mistake
                // that obstruction for the end of an unrestricted branch.
                if (node == null && !descending && flow.getAxis().isHorizontal() && n > 0
                        && TransportBlockEntity.present(level, pos.below()) instanceof TransportBlockEntity ramp
                        && ramp.getBlockState().is(ContentRegistry.BELT.get())
                        && ConveyorGeometry.admits(ramp.getBlockState(), flow, true, false)) return CLOSED;
                return MISSING;
            }
            var state = belt.getBlockState();
            boolean shaft = state.getBlock() instanceof TransportBlock.Lift;
            boolean chute = state.is(ContentRegistry.CHUTE.get());
            if (chute) {
                if (n == 0 || rising || descending) return MISSING;
                if (!belt.verticalIntake(level)) return CLOSED;
            } else if (shaft) {
                // A floor outlet can divert a particular item. Only quote a
                // straight shaft, entered from a belt, never a branching one.
                if (n == 0 || flow == Direction.DOWN || descending || !straightLift(state)) return MISSING;
                if (rising ? TransportBlock.Lift.base(level, pos) == null : !belt.verticalIntake(level))
                    return CLOSED;
            } else if (!state.is(ContentRegistry.BELT.get())
                    || !ConveyorGeometry.admits(state, flow, descending, rising)) return MISSING;
            if (belt.hasCargo()) {
                if (traffic.isEmpty()) traffic = new ArrayList<>(4);
                traffic.add(belt);
            }
            var slope = ConveyorGeometry.slope(state);
            flat = !shaft && !chute && slope == Slope.FLAT;
            if (flat) {
                var head = BeltCrown.head(level, pos, state);
                if (head != null) {
                    processing = true;
                    if (purpose == Purpose.FEEDER && pass != null) pass = pass.add(level, pos, head, true);
                }
            } else if (slope != Slope.FLAT && (!TransportBlockEntity.available(level, pos.above())
                    || !level.isEmptyBlock(pos.above())))
                return CLOSED;
            flow = TransportBlock.output(state);
            pos = ConveyorGeometry.outlet(pos, flow, slope);
            if (!TransportBlockEntity.available(level, pos)) return UNKNOWN;
            descending = flow.getAxis().isHorizontal() && level.isEmptyBlock(pos);
            if (descending) pos = pos.below();
        }
        return MISSING;
    }
}
