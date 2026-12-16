package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static net.minecraft.core.Direction.*;

import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jspecify.annotations.Nullable;

/// Relative construction drawing for one cable circuit. Its coordinates are blocks, not
/// view-space pixels. Loading bays and the river cut are deliberately outside the bill.
public final class CrystalBank {
    public record Setup(int count, boolean boosted, boolean condense, boolean stacked) {
        public Setup {
            if (!fits(count, boosted)) throw new IllegalArgumentException("Too many cells for one cable");
        }

        public static int capacity(boolean boosted) {
            return Math.min(Electrical.STEAM_W, Electrical.CABLE_W) / Electrical.workshopWatts(boosted);
        }

        public static boolean fits(int count, boolean boosted) {
            return count > 0 && count <= capacity(boosted);
        }

        public int ticks() { return Electrical.workshopTicks(boosted); }
    }

    public enum Circuit { CORE, WATER, POWER, BELT, FRAME }

    public record Part(BlockPos at, BlockState state, Circuit circuit) {}

    private final Setup setup;
    private final WorkshopCircuit.Meters meters;
    private final Map<BlockPos, Part> parts;
    private final Map<Item, Integer> equipment;
    private final Map<BlockPos, MachinePorts> ports = new LinkedHashMap<>();
    private final List<BlockPos> cells = new ArrayList<>();
    private final List<BlockPos> pumps = new ArrayList<>();
    private final Map<BlockPos, Direction> inlets = new LinkedHashMap<>();
    private final Map<BlockPos, Integer> water = new LinkedHashMap<>();
    private final Map<BlockPos, Integer> power = new LinkedHashMap<>();

    public CrystalBank(Setup setup) {
        this.setup = setup;
        meters = WorkshopCircuit.crystalBank(setup.count, setup.boosted, setup.condense);
        parts = new LinkedHashMap<>();
        placeBoiler();
        int intakes = (int) Math.ceil(meters.freshMb() * Electrical.seconds(ProcessWater.PUMP_TICKS)
                / ProcessWater.PUMP_MB - 1e-9);
        for (int i = 0; i < intakes; i++) placePump(3 * i - (3 * (intakes - 1)) / 2);
        for (int i = 0; i < setup.count; i++) {
            // Reserve one clear square past every feed belt, including the
            // lower bank whose rising water main already occupies z=0.
            int z = setup.stacked ? (i / 2 == 0 ? -3 : 3) : 4 * i - 2 * (setup.count - 1);
            int y = setup.stacked && ((i & 1) == 1 || setup.count == 1) ? 3 : 0;
            placeCell(new BlockPos(3, y, z));
        }
        // Resolve the arms after all branches have been laid. Isolated ends never masquerade
        // as sockets. Every machine connection is given explicitly below.
        lay(water, Circuit.WATER, FLUID_PIPE.get().defaultBlockState());
        lay(power, Circuit.POWER, POWER_CABLE.get().defaultBlockState());
        // Count occupied coordinates after resolving junctions. Wire and
        // pipe visits overlap at branches; path lengths would count twice.
        Map<Item, Integer> bill = new LinkedHashMap<>();
        for (var part : parts.values()) bill.merge(part.state().getBlock().asItem(), 1, Integer::sum);
        equipment = Collections.unmodifiableMap(bill);
    }

    public Map<Item, Integer> equipment() { return equipment; }
    public Setup setup() { return setup; }
    public WorkshopCircuit.Meters meters() { return meters; }
    public Map<BlockPos, Part> parts() { return Collections.unmodifiableMap(parts); }
    public Map<BlockPos, MachinePorts> ports() { return Collections.unmodifiableMap(ports); }
    public List<BlockPos> cells() { return Collections.unmodifiableList(cells); }
    public List<BlockPos> pumps() { return Collections.unmodifiableList(pumps); }
    public Set<BlockPos> pipes() { return Collections.unmodifiableSet(water.keySet()); }
    public Set<BlockPos> cables() { return Collections.unmodifiableSet(power.keySet()); }
    public Direction inlet(BlockPos at) { return inlets.get(at); }

    /// A single-click fitting is safe only when every machine of this kind in
    /// the drawing has the same layout relative to its own front.
    public @Nullable PortPlan profile(PortStencil kind) {
        PortPlan example = null;
        for (var machine : ports.values()) {
            if (machine.type() != kind) continue;
            var fitting = PortPlan.of(machine);
            if (example != null && !example.equals(fitting)) return null;
            example = fitting;
        }
        return example;
    }

    private void put(BlockPos at, BlockState state, Circuit circuit) {
        var part = new Part(at, state, circuit);
        var old = parts.putIfAbsent(at, part);
        if (old != null && !old.equals(part)) throw new IllegalStateException("Occupied: " + at);
    }

    private static void path(Map<BlockPos, Integer> line, BlockPos pos, Direction direction, int distance) {
        for (int i = 0; i <= distance; i++) line.putIfAbsent(pos.relative(direction, i), 0);
    }

    private static void tap(Map<BlockPos, Integer> line, BlockPos socket, Direction direction) {
        line.merge(socket, 1 << direction.ordinal(), (first, second) -> first | second);
    }

    private void placeBoiler() {
        var origin = BlockPos.ZERO;
        put(origin, STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING, EAST), Circuit.CORE);
        ports.put(origin, new MachinePorts(PortStencil.STEAM, EAST, 0)
                .with(FUEL, WEST).with(WATER, DOWN).with(COOLING, NORTH));
        if (setup.condense) {
            put(origin.north(), SURGE_TANK.get().defaultBlockState(), Circuit.WATER);
            ports.put(origin.north(), new MachinePorts(PortStencil.TANK, NORTH, 0));
        }
        belt(origin.west(), EAST, SOUTH, false);
        belt(origin.west().south(), NORTH, SOUTH, false);
        path(power, origin.east(), EAST, 1);
        tap(power, origin.east(), WEST);
        path(water, origin.west(2).below(), EAST, 5);
        tap(water, origin.below(), UP);
    }

    private void placePump(int z) {
        var pump = new BlockPos(-3, 0, z);
        pumps.add(pump);
        put(pump, RIVER_PUMP.get().defaultBlockState().setValue(RiverPumpBlock.FACING, EAST), Circuit.WATER);
        ports.put(pump, new MachinePorts(PortStencil.PUMP, EAST, 0)
                .with(MachinePorts.Role.SHAFT, WEST).with(FEED, UP));
        put(pump.west(), io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.SHAFT.get().defaultBlockState()
                .setValue(BlockStateProperties.AXIS, Axis.X), Circuit.WATER);
        put(pump.west(2), WATER_WHEEL.get().defaultBlockState()
                .setValue(BlockStateProperties.AXIS, Axis.X), Circuit.WATER);
        path(water, pump.east(), DOWN, 1);
        tap(water, pump.east(), WEST);
        path(water, pump.east().below(), z < 0 ? SOUTH : NORTH, Math.abs(z));
    }

    private void placeCell(BlockPos at) {
        cells.add(at);
        put(at, ELECTROLYSIS_CELL.get().defaultBlockState().setValue(ElectricWorkshopBlock.RECIPE, 1), Circuit.CORE);
        ports.put(at, new MachinePorts(PortStencil.ELECTROLYSIS, NORTH, 0)
                .with(FEED, SOUTH).with(REAGENT, SOUTH).with(PRODUCT, EAST).with(BYPRODUCT, NORTH));
        Direction toCentre = at.getZ() < 0 ? SOUTH : NORTH;
        int span = Math.abs(at.getZ());
        path(power, at.west(), toCentre, span);
        path(water, at.below(), toCentre, span);
        tap(power, at.west(), EAST);
        tap(water, at.below(), UP);
        if (at.getY() > 0) {
            path(power, at.west().relative(toCentre, span), DOWN, at.getY());
            path(water, at.below().relative(toCentre, span), DOWN, at.getY());
        }
        belt(at.south(), NORTH, SOUTH, setup.boosted);
        belt(at.north(), EAST, SOUTH, setup.boosted);
        for (int i = 1; i <= 2; i++) {
            belt(at.east(i), EAST, WEST, setup.boosted);
            belt(at.north().east(i), EAST, WEST, setup.boosted);
        }
        if (at.getY() > 0) {
            for (int dx = 1; dx <= 2; dx++) {
                for (int dz = 0; dz <= 1; dz++) {
                    put(at.east(dx).north(dz).below(), SERVICE_DECK.get().defaultBlockState()
                            .setValue(ServiceDeckBlock.AXIS, Axis.X), Circuit.FRAME);
                }
            }
        }
    }

    private void belt(BlockPos pos, Direction exit, Direction entry, boolean fast) {
        put(pos, BELT.get().defaultBlockState().setValue(TransportBlock.FACING, exit)
                .setValue(TransportBlock.UPGRADED, fast), Circuit.BELT);
        inlets.put(pos, entry);
    }

    private void lay(Map<BlockPos, Integer> line, Circuit circuit, BlockState stock) {
        for (var node : line.entrySet()) {
            var pos = node.getKey();
            int mask = node.getValue();
            int arms = 0;
            var state = stock;
            for (var side : Direction.values()) {
                boolean through = line.containsKey(pos.relative(side));
                boolean joined = through || (mask & (1 << side.ordinal())) != 0;
                if (through) arms++;
                state = state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side), joined);
            }
            if (circuit == Circuit.WATER && mask == 0 && arms == 2) {
                boolean straight = line.containsKey(pos.east()) && line.containsKey(pos.west())
                        || line.containsKey(pos.above()) && line.containsKey(pos.below())
                        || line.containsKey(pos.north()) && line.containsKey(pos.south());
                state = state.setValue(FluidPipeBlock.SPAN, straight);
            }
            put(pos, state, circuit);
        }
    }
}
