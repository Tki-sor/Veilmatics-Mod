package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.Coppice;

import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.ModuleDrawing.Part;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.GlassRun;
import io.github.tki_sor.veilmatics.simulation.ModuleSpan;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import io.github.tki_sor.veilmatics.simulation.RainDeck;
import io.github.tki_sor.veilmatics.simulation.CisternBalance;
import io.github.tki_sor.veilmatics.simulation.ReserveValve;
import io.github.tki_sor.veilmatics.simulation.Thermopile;
import io.github.tki_sor.veilmatics.simulation.TowerHead;
import io.github.tki_sor.veilmatics.simulation.WaterSketch;
import io.github.tki_sor.veilmatics.simulation.WaterSketch.Edge;
import io.github.tki_sor.veilmatics.simulation.WaterSketch.Kind;
import io.github.tki_sor.veilmatics.simulation.WaterSketch.Node;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.block.state.BlockState;

import static io.github.tki_sor.veilmatics.server.ModuleRule.bit;

/// Compile only the surveyed fittings. Reading a saved layout must give the same
/// answer as reading it in its old factory, without loading the old chunk.
final class WaterDrawing {
    private record Bore(List<LoomPart> rack, LoomPart pipe) {}
    private final Map<Integer,Role> transfers = new HashMap<>();
    private final Map<Integer,Bore> bores = new HashMap<>();
    private final Map<BlockPos,Integer> slots = new HashMap<>();
    private final Map<BlockPos,Part> parts = new HashMap<>();
    private final Map<BlockPos,List<Integer>> positions = new HashMap<>();
    private final List<Node> nodes = new ArrayList<>();
    private final List<Edge> edges = new ArrayList<>();

    static WaterSketch compile(ModuleDrawing drawing) {
        var plan = new WaterDrawing();
        for (int i = 0; i < drawing.parts.size(); i++) {
            var part = drawing.parts.get(i);
            plan.parts.put(part.offset(), part);
            plan.slots.put(part.offset(), i);
        }
        for (int i = 0; i < drawing.parts.size(); i++) plan.read(i, drawing.parts.get(i));
        for (int i = 0; i < plan.nodes.size(); i++) {
            int slot = plan.nodes.get(i).slot();
            plan.join(i, drawing.parts.get(slot).offset());
        }
        return new WaterSketch(plan.nodes, plan.edges);
    }

    private void add(BlockPos p, Node node) {
        positions.computeIfAbsent(p, unused -> new ArrayList<>(2)).add(nodes.size());
        nodes.add(node);
    }

    private void read(int slot, Part part) {
        var pos = part.offset();
        var state = part.shape();
        var block = state.getBlock();
        int open = part.note().number(0) & 63;
        if (part.rule() instanceof ConduitModules) {
            var rack = LoomDrawing.read(part.note()).parts();
            for (var pipe : rack) if (pipe.kind() == LoomPart.Kind.WATER) {
                int mouths = pipe.sides() & ~pipe.blocked();
                int reversible = mouths & pipe.input() & pipe.output();
                int checks = mouths & (pipe.input() ^ pipe.output());
                if (reversible != 0) {
                    bores.put(nodes.size(),new Bore(rack,pipe));
                    add(pos,new Node(slot,checks != 0 ? Kind.CHECK_PIPE : Kind.PIPE,reversible,reversible,0,0,0,pipe.id()));
                }
                // The paper meter cannot promise a bidirectional reserve across
                // a check valve. Show its endpoints as transfers, not a free tee.
                while (checks != 0) {
                    int mouth = Integer.lowestOneBit(checks);
                    bores.put(nodes.size(),new Bore(rack,pipe));
                    add(pos,new Node(slot,Kind.TRANSFER,mouth,mouth,0,0,0,pipe.id()));
                    checks ^= mouth;
                }
            }
            return;
        }
        if (block instanceof FluidPipeBlock) {
            add(pos, new Node(slot, Kind.PIPE, open, open, 0, 0, 0));
            return;
        }
        if (block instanceof SaddlePipeBlock) {
            lane(slot, pos, open & SaddlePipeBlock.X);
            lane(slot, pos, open & SaddlePipeBlock.Z);
            return;
        }
        if (block instanceof ShuttleValveBlock) {
            int rest = ShuttleValveBlock.passage(state.setValue(ShuttleValveBlock.POWERED, false));
            int shift = ShuttleValveBlock.passage(state.setValue(ShuttleValveBlock.POWERED, true));
            add(pos, new Node(slot, Kind.VALVE, rest, shift, 0, 0, 0));
            return;
        }
        if (block instanceof BlastStoveBlock.Jacket) {
            var side = state.getValue(BlastStoveBlock.FACING);
            var wall = parts.get(pos.relative(side.getOpposite()));
            if (wall == null || !(wall.shape().getBlock() instanceof BlastSectionBlock)) return;
            var core = parts.get(wall.offset().below(wall.shape().getValue(BlastSectionBlock.COURSE)));
            if (core != null && core.shape().getBlock() instanceof BlastFoundryBlock && core.ports() != null
                    && core.ports().side(Role.WATER) == side) {
                int face = bit(side);
                add(pos,new Node(slot,Kind.JACKET,face,face,slots.get(core.offset()),0,0));
            }
            return;
        }
        var ports = part.ports();
        if (ports == null || !FluidPipeBlock.hasTerminal(state) || block instanceof LavaLadleBlock) return;
        if (block instanceof RiverPumpBlock) {
            int out = bit(ports.side(Role.PRODUCT));
            add(pos, new Node(slot, Kind.RIVER, out, out, 0, 0, 0));
            return;
        }
        if (block instanceof BucketDockBlock) {
            int side = bit(ports.side(Role.WATER));
            int recipe = part.note().number(0);
            boolean fill = (recipe & BucketDockBlock.POUR) == 0;
            var kind = BucketDockBlock.large(recipe) ? (fill ? Kind.FILL_CANISTER : Kind.POUR_CANISTER)
                    : (fill ? Kind.FILL_DOCK : Kind.POUR_DOCK);
            add(pos, new Node(slot, kind, side, side, BucketDockBlock.volumeMb(recipe) * WaterSketch.MINUTE
                    / BucketDockBlock.cycleTicks(recipe), 0, 0));
            return;
        }
        if (block instanceof RelayPumpBlock
                || block instanceof HeadRunnerBlock || block instanceof WeirBlock
                || block instanceof RefluxStillBlock) {
            // A relay moves existing water; its wattage is not a new water source.
            // End each circuit here rather than cross-crediting the two sides.
            for (var side : FluidPipeBlock.SIDES) {
                int port = bit(side);
                var adjacent = parts.get(pos.relative(side));
                if (adjacent != null && adjacent.rule() instanceof ConduitModules) {
                    var rack = LoomDrawing.read(adjacent.note()).parts();
                    var seen = java.util.EnumSet.noneOf(Role.class);
                    for (var lane : rack) {
                        var role = LoomHydraulics.port(state,ports,lane,side.getOpposite(),rack);
                        if (role == null || !seen.add(role)) continue;
                        transfers.put(nodes.size(),role);
                        add(pos,new Node(slot,Kind.TRANSFER,port,port,0,0,0));
                    }
                } else if (FluidPipeBlock.terminal(state, side, ports))
                    add(pos, new Node(slot, Kind.TRANSFER, port, port, 0, 0, 0));
            }
            return;
        }
        if (!(block instanceof ProcessBuffer.Host vessel) || vessel.tankCapacity() <= 0) return;
        // The MEDIUM throat on a dual vessel carries lava, never makeup water.
        int throat = bit(ports.side(vessel.tankPort()));
        if (vessel instanceof SurgeTankBlock) {
            int rows = 0;
            for (; rows < TowerHead.COURSES; rows++) {
                var above = parts.get(pos.above(rows + 1));
                if (above == null || !(above.shape().getBlock() instanceof RiserGlassBlock)) break;
            }
            var kind = Kind.TANK;
            for (var side : Direction.Plane.HORIZONTAL) {
                var inset = parts.get(pos.relative(side));
                if (inset != null && WetTowerBlock.seated(inset.shape(), side.getOpposite())) kind = Kind.SPRAY_TANK;
            }
            int tower = TowerHead.capacity(rows);
            int bank = CisternBalance.CELL_MB * Math.clamp(part.note().number(1), 0, CisternBalance.LIMIT);
            int floor = new ReserveValve(part.note().number(0)).floorMb();
            add(pos, new Node(slot, kind, throat, throat, tower + bank,
                    floor == tower ? tower + bank : floor, catchment(pos.above(rows + 1))));
            return;
        }
        if (vessel instanceof SunwellBlock) {
            add(pos, new Node(slot, Kind.SUN, throat, throat, part.note().number(1), 0, 0));
            return;
        }
        int rate = switch (block) {
            case ElectricWorkshopBlock cell ->
                    ProcessWater.ELECTROLYSIS_MB * WaterSketch.MINUTE / Electrical.workshopTicks(false);
            case HydroHoistBlock lift -> HoistModules.plan(part.note()).waterMb() * WaterSketch.MINUTE
                    / io.github.tki_sor.veilmatics.simulation.HydraulicLift.PERIOD;
            case BlastFoundryBlock hearth -> BlastModules.water(state, part.note());
            case MagneticSeparatorBlock separator -> MagneticSeparatorBlock.WASH_MB * WaterSketch.MINUTE / MagneticSeparatorBlock.CYCLE;
            case RiffleBlock tray -> {
                java.util.function.Function<BlockPos, BlockState> shape = p -> parts.containsKey(p) ? parts.get(p).shape() : null;
                int length = RecoverySluiceBlock.length(RecoverySluiceBlock.LINE.plan(pos, shape), shape);
                yield length < 0 ? 0 : (RiffleBlock.WASH_MB + length * RecoverySluiceBlock.RINSE_MB)
                        * WaterSketch.MINUTE / RiffleBlock.CYCLE;
            }
            case SteamGeneratorBlock boiler ->
                    Electrical.STEAM_W * 60 * ProcessWater.STEAM_MB / Electrical.STEAM_BATCH_J;
            case CoppiceMillBlock cutter -> {
                int beds = Math.clamp(part.note().number(0), 0, Coppice.LIMIT);
                yield beds == 0 ? 0 : Coppice.WATER_MB * WaterSketch.MINUTE / Coppice.cycle(beds);
            }
            case GlassKilnBlock kiln -> GlassRun.water(part.note().number(0) + part.note().number(2)) * WaterSketch.MINUTE / GlassRun.CYCLE;
            case TimberMillBlock saw -> TimberMillBlock.water(part.note().number(0))
                    * WaterSketch.MINUTE / TimberMillBlock.CYCLE;
            case OpticalPolisherBlock lap -> OpticalLine.wash(part.note().number(1)) * WaterSketch.MINUTE / OpticalPolisherBlock.CYCLE;
            case PlatingBathBlock bath -> PlatingBathBlock.WATER_MB * WaterSketch.MINUTE / PlatingBathBlock.CYCLE;
            case CrystalRetortBlock autoclave -> {
                var tank = parts.get(pos.relative(ports.side(Role.COOLING)));
                int water = tank != null && tank.shape().getBlock() instanceof SurgeTankBlock
                        ? CrystalRetortBlock.MAKEUP_MB : CrystalRetortBlock.ONCE_MB;
                int beds = part.note().number(0);
                yield water * CrystalRetortBlock.grains(beds) * WaterSketch.MINUTE / CrystalRetortBlock.cycle(beds);
            }
            case RockCondenserBlock vesselBlock ->
                    ProcessWater.QUENCH_MB * WaterSketch.MINUTE / RockCondenserBlock.INTERVAL;
            case ThermopileBlock thermo ->
                    Thermopile.RATED_W * 60 * Thermopile.WATER_PER_LAVA / Thermopile.J_PER_MB;
            default -> 0;
        };
        if (block instanceof TimberMillBlock && rate == 0) return;
        var kind = rate <= 0 ? Kind.CONDITIONAL : block instanceof BlastFoundryBlock ? Kind.FURNACE : Kind.WORK;
        add(pos, new Node(slot, kind, throat, throat, rate, 0, 0));
    }

    private void lane(int slot, BlockPos pos, int mask) {
        if (mask != 0) add(pos, new Node(slot, Kind.CROSSING, mask, mask, 0, 0, 0));
    }

    /// A sheet has no biome. Use a rainy, unfrozen sky and only the shadows
    /// cast by this copy. A covered gutter still conducts upstream runoff.
    private int catchment(BlockPos hub) {
        var lid = parts.get(hub);
        if (lid == null || !(lid.shape().getBlock() instanceof RainCrownBlock)
                || lid.shape().getValue(RainCrownBlock.PHASE) == RainCrownBlock.Phase.SHUT) return 0;
        var roof = new RainDeck();
        int clear = 0;
        for (int cell = 0; cell < RainDeck.AREA; cell++) {
            var at = hub.offset(RainDeck.x(cell), 0, RainDeck.z(cell));
            if (cell != RainDeck.CENTER) {
                var tile = parts.get(at);
                if (tile == null || !(tile.shape().getBlock() instanceof RainTroughBlock)) continue;
                var drop = tile.shape().getValue(RainTroughBlock.FACING);
                roof.aim(cell, drop.getStepX(), drop.getStepZ());
            }
            if (!covered(at)) clear |= 1 << cell;
        }
        return Integer.bitCount(roof.connected() & clear);
    }

    private boolean covered(BlockPos at) {
        for (int i = 1; i < ModuleSpan.HEIGHT; i++) {
            var piece = parts.get(at.above(i));
            if (piece != null && Heightmap.Types.MOTION_BLOCKING.isOpaque().test(piece.shape())) return true;
        }
        return false;
    }

    private static boolean direct(Kind a, Kind b) {
        if (a.bore() || b.bore()) return true;
        if (a.dock() || b.dock()) return a.dock() != b.dock();
        // FluidLine.relieve never fills another stationary reserve.
        if (a.store() || b.store()) return a.store() != b.store();
        return a.source() && b.load() || b.source() && a.load();
    }

    private boolean mates(int from, int to, Direction face, BlockPos position) {
        var a = bores.get(from);
        var b = bores.get(to);
        if (a == null) return b == null || mates(to,from,face.getOpposite(),position.relative(face));
        if (b != null) {
            var back = face.getOpposite();
            return LoomLinks.mate(a.rack,b.rack,a.pipe,face) == b.pipe.id()
                    && (a.pipe.sends(face) && b.pipe.accepts(back) || a.pipe.accepts(face) && b.pipe.sends(back));
        }
        var peer = nodes.get(to);
        var station = parts.get(position.relative(face));
        if (peer.kind() == Kind.JACKET) return a.pipe.sends(face)
                && LoomLinks.entry(a.rack,LoomPart.Kind.WATER,face) == a.pipe.id();
        if (peer.kind().bore()) return LoomLinks.entry(a.rack,LoomPart.Kind.WATER,face) == a.pipe.id();
        var role = LoomHydraulics.port(station.shape(),station.ports(),a.pipe,face,a.rack);
        if (role == null || LoomHydraulics.hotInlet(station.shape(),role)
                || transfers.containsKey(to) && transfers.get(to) != role) return false;
        if (station.shape().getBlock() instanceof ProcessBuffer.Host host
                && peer.kind() != Kind.TRANSFER && !peer.kind().dock() && role != host.tankPort()) return false;
        if (peer.kind() == Kind.RIVER) return a.pipe.accepts(face);
        return !peer.kind().load() || a.pipe.sends(face);
    }

    private void join(int i, BlockPos pos) {
        var a = nodes.get(i);
        for (var side : FluidPipeBlock.SIDES) {
            if (((a.rest() | a.shift()) & bit(side)) == 0) continue;
            var others = positions.get(pos.relative(side));
            if (others == null) continue;
            for (int j : others) {
                if (j <= i) continue;
                var b = nodes.get(j);
                if (((b.rest() | b.shift()) & bit(side.getOpposite())) != 0 && (direct(a.kind(), b.kind()) || bores.containsKey(i) || bores.containsKey(j)) && mates(i,j,side,pos))
                    edges.add(new Edge(i, j, side.ordinal()));
            }
        }
    }
}
