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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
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
                       @Nullable Role lane, @Nullable BlockState head) {}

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
        if (!loaded(level, selected)) return List.of();
        var state = level.getBlockState(selected);
        if (overhead(state)) {
            selected = selected.below();
            var bed = level.getBlockState(selected);
            if (!BeltCrown.fits(state, bed)) return List.of();
            state = bed;
        }
        if (state.getBlock() instanceof TransportBlock) {
            var line = new ConveyorRoute(level, selected);
            line.add(selected, state, 0);
            return line.follow();
        }
        if (state.getBlock() instanceof DemandFeederBlock) {
            var line = new ConveyorRoute(level, selected);
            line.picker(state.getValue(DemandFeederBlock.FACING));
            return line.follow();
        }
        if (dock(state)) {
            var line = new ConveyorRoute(level, selected);
            if (TransportBlockEntity.paired(state)) {
                var partner = ChestBlock.getConnectedBlockPos(selected, state);
                if (!line.inBounds(partner)) return List.of();
                var pair = level.getBlockState(partner);
                if (!TransportBlockEntity.paired(pair) || pair.getValue(ChestBlock.FACING) != state.getValue(ChestBlock.FACING)
                        || !ChestBlock.getConnectedBlockPos(partner, pair).equals(selected)) return List.of();
                line.store(partner);
            }
            line.store(selected);
            return line.follow();
        }
        var machine = PortStencil.of(state);
        if (machine == PortStencil.LOCATOR && ports != null && ports.type() == machine) {
            var line = new ConveyorRoute(level, selected);
            for (var role : new Role[] {Role.FEED, Role.REAGENT, Role.MEDIUM}) {
                line.lane = role;
                line.input(selected, ports.side(role));
            }
            return line.follow();
        }
        if (machine == PortStencil.JIG && ports != null && ports.type() == machine) {
            var line = new ConveyorRoute(level, selected);
            // Every face can take a part. The finish slide, however, has
            // exactly one direction and sits level with its receiving belt.
            for (var side : FACES) line.input(selected, side);
            line.lane = Role.PRODUCT;
            line.picker(ports.side(Role.PRODUCT));
            return line.follow();
        }
        if (machine == PortStencil.PRESS && ports != null && ports.type() == machine) {
            var line = new ConveyorRoute(level, selected);
            line.press(ports.side(Role.FEED), Role.FEED);
            line.press(ports.side(Role.PRODUCT), Role.PRODUCT);
            return line.follow();
        }
        if (ports != null && ports.type() == machine && (machine == PortStencil.INFUSER || machine == PortStencil.ELECTROLYSIS
                || machine == PortStencil.ASSEMBLER || machine == PortStencil.STEAM || machine == PortStencil.FURNACE)) {
            var line = new ConveyorRoute(level, selected);
            for (var role : ports.type().roles()) {
                line.lane = role;
                switch (role) {
                    case FUEL, FEED, REAGENT, CELL -> line.input(selected, ports.side(role));
                    case MEDIUM -> { if (machine == PortStencil.ASSEMBLER) line.input(selected, ports.side(role)); }
                    case COOLING -> { if (machine == PortStencil.FURNACE) line.input(selected, ports.side(role)); }
                    case PRODUCT, BYPRODUCT -> line.product(ports.side(role));
                    default -> {}
                }
            }
            return line.follow();
        }
        return List.of();
    }

    public static boolean overhead(BlockState state) {
        return state.getBlock() instanceof SpurArmBlock || state.getBlock() instanceof RollStandBlock
                || state.getBlock() instanceof CasingPressBlock || state.getBlock() instanceof MergeGateBlock;
    }

    /// This is a survey of the physical dock, not of what the box contains.
    /// It works with the public block state alone; a locked chest stays shut.
    public static boolean dock(BlockState state) {
        return WorksCrateBlock.dock(state) || state.is(Blocks.CHEST);
    }

    /// Both the demand nose and the jig slide use receivePick: a true
    /// horizontal belt touching the nose, not a splitter or a lower ramp.
    private void picker(Direction face) {
        if (!face.getAxis().isHorizontal()) return;
        var pos = origin.relative(face);
        var state = segment(pos);
        if (state != null && state.getBlock() instanceof TransportBlock.Belt
                && ConveyorGeometry.admits(state, face, false, false)) add(pos, state, 1);
    }

    private void store(BlockPos dock) {
        for (Direction side : FACES) {
            input(dock, side);
            BlockPos pos = dock.relative(side);
            if (!inBounds(pos)) continue;
            if (side.getAxis().isHorizontal() && level.isEmptyBlock(pos)) pos = pos.below();
            var state = segment(pos);
            if (state != null && ConveyorGeometry.inlet(state, pos, TransportBlock.output(state).getOpposite()).equals(dock))
                add(pos, state, 1);
        }
    }

    /// The billet bed and ejection guides seat belts only. A splitter, chute or
    /// lift touching a casting is not interchangeable with a horizontal table.
    private void press(Direction side, Role port) {
        if (side.getAxis().isVertical()) return;
        BlockPos pos = origin.relative(side);
        if (!inBounds(pos)) return;
        if (level.isEmptyBlock(pos)) pos = pos.below();
        var state = segment(pos);
        if (state == null || !(state.getBlock() instanceof TransportBlock.Belt)) return;
        var exit = TransportBlock.output(state);
        lane = port;
        if (port == Role.FEED) {
            if (ConveyorGeometry.outlet(pos, exit, ConveyorGeometry.slope(state)).equals(origin)) add(pos, state, -1);
        } else if (ConveyorGeometry.takesFromMachine(state, pos, origin, exit.getOpposite())) {
            add(pos, state, 1);
        }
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
                } else if (step.head != null && step.head.getBlock() instanceof SpurArmBlock) {
                    var side = step.head.getValue(SpurArmBlock.FACING);
                    var target = step.pos.relative(side);
                    var bed = segment(target);
                    if (bed != null && SpurArmBlock.connected(bed, side)) add(target, bed, step.distance + 1);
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
                    state.getBlock() instanceof TransportBlock.Splitter, distance, lane, BeltCrown.head(level, pos, state)));
    }

    private @Nullable BlockState segment(BlockPos pos) {
        if (!inBounds(pos) || reached.contains(pos) || order.size() >= LIMIT) return null;
        var state = level.getBlockState(pos);
        return state.getBlock() instanceof TransportBlock ? state : null;
    }

    private boolean inBounds(BlockPos pos) {
        return origin.distSqr(pos) <= RANGE * RANGE && loaded(level, pos);
    }

    private static boolean loaded(Level level, BlockPos pos) {
        return level.isInWorldBounds(pos) && level.getChunkSource().hasChunk(pos.getX() >> 4, pos.getZ() >> 4);
    }

    private void product(Direction flow) {
        var pos = origin.relative(flow);
        if (!inBounds(pos)) return;
        if (flow.getAxis().isHorizontal() && level.isEmptyBlock(pos)) pos = pos.below();
        var state = segment(pos);
        if (state != null && ConveyorGeometry.takesFromMachine(state, pos, origin, TransportBlock.output(state).getOpposite()))
            add(pos, state, 1);
    }

    private void input(BlockPos mouth, Direction side) {
        var source = mouth.relative(side);
        Direction flow = side.getOpposite();
        reverse(null, mouth, source, flow, -1);
        if (side.getAxis().isHorizontal()) reverse(null, mouth, source.below(), flow, -1);
    }

    private boolean lockedOut(BlockPos pivot, Direction front, Direction flow) {
        return level.getBlockEntity(pivot) instanceof TransportBlockEntity hub
                && !SplitIndex.opens(hub.indexMask(), front, flow);
    }

    private void forward(Step step, Direction flow) {
        if (step.splitter && lockedOut(step.pos, step.exit, flow)) return;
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
        if (state.getBlock() instanceof TransportBlock.Splitter && lockedOut(from, exit, flow)) return;
        if (exit != flow) {
            if (state.getBlock() instanceof TransportBlock.Splitter) {
                if (flow.getAxis().isVertical() || exit == flow.getOpposite()) return;
            } else if (!SpurArmBlock.connected(receiver, flow) || !target.equals(from.relative(flow))
                    || !SpurArmBlock.opens(level, from, state, flow)) return;
        }
        var outlet = ConveyorGeometry.outlet(from, flow, ConveyorGeometry.slope(state));
        boolean descending = !outlet.equals(target);
        if (descending && (receiver == null || !flow.getAxis().isHorizontal()
                || !outlet.equals(target.above()) || !level.isEmptyBlock(outlet))) return;
        if (receiver == null || ConveyorGeometry.admits(receiver, flow, descending, flow == Direction.UP))
            add(from, state, distance);
    }
}
