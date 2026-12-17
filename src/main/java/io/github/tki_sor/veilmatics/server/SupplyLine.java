package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.TransportBlock.Slope;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jspecify.annotations.Nullable;

/// Read only a short, loaded, outgoing route. Keep live carriers only for
/// this offer, not across ticks: a slope, receiver or upstream arm can move.
record SupplyLine(@Nullable BlockEntity endpoint, Direction flow, int length, List<TransportBlockEntity> traffic) {
    static final SupplyLine MISSING = new SupplyLine(null, Direction.UP, 0, List.of());
    static final SupplyLine CLOSED = new SupplyLine(null, Direction.UP, -1, List.of());

    int count(Item part) {
        int n = 0;
        for (var held : traffic) if (held.plainCargo() == part) n++;
        return n;
    }

    static SupplyLine follow(ServerLevel level, BlockPos source, Direction flow) {
        BlockPos pos = source.relative(flow);
        List<TransportBlockEntity> traffic = List.of();
        boolean descending = false, processing = false;
        for (int n = 0; n <= DemandFeederEntity.REACH; n++) {
            if (!TransportBlockEntity.available(level, pos)) return MISSING;
            var node = TransportBlockEntity.present(level, pos);
            if (!descending && (node instanceof AssemblyBed || node instanceof SampleIntake)) {
                // A rolling or diverting head can change a sample's identity
                // or recipient. Never promise that delivery to a lab.
                if (node.isRemoved() || processing && node instanceof SampleIntake
                        || !ComparatorOutput.canNotify(level, pos)) return MISSING;
                return new SupplyLine(node, flow, n, traffic);
            }
            if (n == DemandFeederEntity.REACH || !(node instanceof TransportBlockEntity belt)
                    || belt.isRemoved()) return MISSING;
            var state = belt.getBlockState();
            if (!state.is(ContentRegistry.BELT.get())
                    || !ConveyorGeometry.admits(state, flow, descending, false)) return MISSING;
            if (belt.hasCargo()) {
                if (traffic.isEmpty()) traffic = new ArrayList<>(4);
                traffic.add(belt);
            }
            var slope = ConveyorGeometry.slope(state);
            if (slope == Slope.FLAT) processing |= BeltCrown.centered(level, pos, state);
            else if (!TransportBlockEntity.available(level, pos.above()) || !level.isEmptyBlock(pos.above()))
                return CLOSED;
            flow = TransportBlock.output(state);
            pos = ConveyorGeometry.outlet(pos, flow, slope);
            if (!TransportBlockEntity.available(level, pos)) return MISSING;
            descending = level.isEmptyBlock(pos);
            if (descending) pos = pos.below();
        }
        return MISSING;
    }
}
