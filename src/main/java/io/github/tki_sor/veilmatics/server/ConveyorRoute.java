package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.TransportBlock.Slope;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/// A local trace over already visible connections, not a routing network. Never opens a
/// container or follows through a neighbouring machine. Branches are possible paths;
/// only the cargo actually received by a segment counts as an item on that path.
public final class ConveyorRoute {
    public static final int LIMIT = 64;
    private static final int RANGE = 24;
    private static final Direction[] FACES = Direction.values();

    public record Step(BlockPos pos, Direction exit, Slope rise, boolean splitter, int distance,
                       @Nullable Role lane) {}

    private @Nullable Role lane;
    private final Level level;
    private final BlockPos origin;
    private final ArrayList<Step> order = new ArrayList<>();
    private final Set<BlockPos> reached = new HashSet<>();

    private ConveyorRoute(Level level, BlockPos origin) {
        this.level = level;
        this.origin = origin;
    }

    public static List<Step> survey(Level level, BlockPos selected, @Nullable MachinePorts ports) {
        if (!level.hasChunkAt(selected)) return List.of();
        var state = level.getBlockState(selected);
        if (state.getBlock() instanceof TransportBlock) {
            var line = new ConveyorRoute(level, selected);
            line.add(selected, state, 0);
            return line.follow();
        }
        var machine = PortStencil.of(state);
        if (ports != null && ports.type() == machine && (machine == PortStencil.INFUSER || machine == PortStencil.ELECTROLYSIS
                || machine == PortStencil.ASSEMBLER || machine == PortStencil.STEAM || machine == PortStencil.FURNACE)) {
            var line = new ConveyorRoute(level, selected);
            for (var role : ports.type().roles()) {
                line.lane = role;
                switch (role) {
                    case FUEL, FEED, REAGENT, CELL -> line.input(ports.side(role));
                    case MEDIUM -> { if (machine == PortStencil.ASSEMBLER) line.input(ports.side(role)); }
                    case COOLING -> { if (machine == PortStencil.FURNACE) line.input(ports.side(role)); }
                    case PRODUCT, BYPRODUCT -> line.product(ports.side(role));
                    default -> {}
                }
            }
            return line.follow();
        }
        return List.of();
    }

    private List<Step> follow() {
        // Do not flood both ways after each hop. In reverse, a junction's other
        // outputs cannot reach the selected belt; in forward, its other sources don't belong.
        for (int i = 0; i < order.size() && order.size() < LIMIT; ++i) {
            Step step = order.get(i);
            lane = step.lane;
            if (step.distance >= 0) {
                forward(step, step.exit);
                if (step.splitter) {
                    forward(step, step.exit.getCounterClockWise());
                    forward(step, step.exit.getClockWise());
                }
            }
            if (step.distance <= 0) {
                var receiver = level.getBlockState(step.pos);
                for (Direction face : FACES) {
                    BlockPos neighbour = step.pos.relative(face);
                    Direction flow = face.getOpposite();
                    if (face.getAxis().isHorizontal()) {
                        if (step.rise == Slope.DOWN) {
                            if (step.exit != flow) continue;
                            neighbour = neighbour.above();
                        }
                        reverse(receiver, step.pos, neighbour.below(), flow, step.distance - 1);
                    }
                    reverse(receiver, step.pos, neighbour, flow, step.distance - 1);
                }
            }
        }
        return order;
    }

    private void add(BlockPos pos, BlockState state, int distance) {
        if (order.size() < LIMIT && reached.add(pos))
            order.add(new Step(pos, TransportBlock.output(state), ConveyorGeometry.slope(state),
                    state.getBlock() instanceof TransportBlock.Splitter, distance, lane));
    }

    private @Nullable BlockState segment(BlockPos pos) {
        if (!inBounds(pos) || reached.contains(pos) || order.size() >= LIMIT) return null;
        var state = level.getBlockState(pos);
        return state.getBlock() instanceof TransportBlock ? state : null;
    }

    private boolean inBounds(BlockPos pos) {
        return origin.distSqr(pos) <= RANGE * RANGE && level.hasChunkAt(pos);
    }

    private void product(Direction flow) {
        var pos = origin.relative(flow);
        if (!inBounds(pos)) return;
        if (flow.getAxis().isHorizontal() && level.isEmptyBlock(pos)) pos = pos.below();
        var state = segment(pos);
        if (state != null && ConveyorGeometry.takesFromMachine(state, pos, origin, TransportBlock.output(state).getOpposite()))
            add(pos, state, 1);
    }

    private void input(Direction side) {
        var source = origin.relative(side);
        Direction flow = side.getOpposite();
        reverse(null, origin, source, flow, -1);
        if (side.getAxis().isHorizontal()) reverse(null, origin, source.below(), flow, -1);
    }

    private void forward(Step step, Direction flow) {
        BlockPos pos = ConveyorGeometry.outlet(step.pos, flow, step.rise);
        if (!inBounds(pos)) return;
        boolean descending = flow.getAxis().isHorizontal() && level.isEmptyBlock(pos);
        if (descending) pos = pos.below();
        var state = segment(pos);
        if (state != null && ConveyorGeometry.admits(state, flow, descending, flow == Direction.UP))
            add(pos, state, step.distance + 1);
    }

    private void reverse(@Nullable BlockState receiver, BlockPos target, BlockPos from, Direction flow, int distance) {
        var state = segment(from);
        if (state == null) return;
        Direction exit = TransportBlock.output(state);
        if (exit != flow && (!(state.getBlock() instanceof TransportBlock.Splitter)
                || flow.getAxis().isVertical() || exit == flow.getOpposite())) return;
        var outlet = ConveyorGeometry.outlet(from, flow, ConveyorGeometry.slope(state));
        boolean descending = !outlet.equals(target);
        if (descending && (receiver == null || !flow.getAxis().isHorizontal()
                || !outlet.equals(target.above()) || !level.isEmptyBlock(outlet))) return;
        if (receiver == null || ConveyorGeometry.admits(receiver, flow, descending, flow == Direction.UP))
            add(from, state, distance);
    }
}
