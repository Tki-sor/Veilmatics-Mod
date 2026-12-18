package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.SteamCourse;
import io.github.tki_sor.veilmatics.server.LoomPart.Kind;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import org.jspecify.annotations.Nullable;

/// A deliberate, read-only local probe. Never drive a network sweep from a
/// renderer or from a bare position: two adjacent windows can show two jobs.
public final class LoomHydraulics {
    private LoomHydraulics() {}

    public record Gauge(boolean steam, boolean hot, int length, int stored, int capacity,
                        int sources, int ready, int users, boolean limited) {}

    record Pair(int first, int second) {}

    /// A single port remains single. Parallel returns rank fixed lanes first,
    /// then the shortest elbow, never the first packet or the current liquid.
    /// Inlet and outlet check valves can deliberately reverse the assignment.
    static @Nullable Pair pair(Level level, BlockPos pipe, Direction face, boolean opposed) {
        return pair(Conduits.at(level, pipe), face, opposed);
    }

    private static @Nullable Pair pair(List<LoomPart> lanes, Direction face, boolean opposed) {
        int main = LoomLinks.entry(lanes, Kind.WATER, face);
        if (main < 1) return null;
        int auxiliary = LoomLinks.entry(lanes, Kind.WATER, face, main);
        if (auxiliary < 1) return null;
        if (opposed) {
            var a = Conduits.find(lanes, main);
            var b = Conduits.find(lanes, auxiliary);
            if (a == null || b == null) return null;
            if (!a.sends(face) || !b.accepts(face))
                return b.sends(face) && a.accepts(face) ? new Pair(auxiliary, main) : null;
        }
        return new Pair(main, auxiliary);
    }

    /// A loose bidirectional glass pipe is the fill nipple. A check valve
    /// aimed away from the shell can also stay seated on the return nipple
    /// alone, e.g. while replacing the separate feed line.
    static int boilerReturn(List<LoomPart> lanes, Direction face) {
        var both = pair(lanes, face, true);
        if (both != null) return both.second();
        int single = LoomLinks.entry(lanes, Kind.WATER, face);
        if (single < 1 || LoomLinks.entry(lanes, Kind.WATER, face, single) > 0) return -1;
        var tube = Conduits.find(lanes, single);
        return tube != null && tube.accepts(face) && !tube.sends(face) ? single : -1;
    }

    /// On a shared generator face a return must not slide back onto the
    /// fill nipple when its neighbouring supply pipe is taken out. Preserve
    /// just that previously occupied contact, using its editable check valve.
    static List<LoomPart> keepReturn(Level level, BlockPos at, List<LoomPart> before, List<LoomPart> after) {
        if (before.size() < 2 || after.isEmpty() || after.size() > before.size()) return after;
        for (var old : before) {
            if (old.kind() != Kind.WATER) continue;
            var replacement = Conduits.find(after, old.id());
            int closed = old.sides() & ~old.blocked();
            if (replacement != null && replacement.kind() == Kind.WATER)
                closed &= ~(replacement.sides() & ~replacement.blocked());
            if (closed == 0) continue;
            for (var face : Conduits.FACES) {
                if ((closed & LoomPart.bit(face)) == 0) continue;
                var seats = pair(before, face, true);
                if (seats == null || seats.first() != old.id()) continue;
                var keep = Conduits.find(after, seats.second());
                if (keep == null || keep.kind() != Kind.WATER || !keep.accepts(face) || !keep.sends(face)
                        || boilerReturn(after,face) == keep.id()) continue;
                var machine = at.relative(face);
                var state = PowerCableBlock.loaded(level, machine);
                if (state == null || !(state.getBlock() instanceof SteamGeneratorBlock)) continue;
                var ports = MachinePorts.resolve(level, machine, state);
                if (ports.side(Role.PRODUCT) != face.getOpposite() || ports.side(Role.WATER) != face.getOpposite()) continue;
                after = Conduits.substitute(after, keep.id(), new LoomPart(keep.id(),keep.kind(),keep.x(),keep.y(),keep.z(),
                        keep.sides(),keep.blocked(),keep.input(),keep.output() & ~LoomPart.bit(face),keep.fixed()));
            }
        }
        return after;
    }

    /// The face points from the conduit into the adjacent appliance. A client
    /// with no saved machine binding can still render a normal coupler.
    public static @Nullable Role port(Level level, BlockPos pipe, LoomPart part,
                                      Direction face, BlockState machine) {
        return port(level, pipe, part, face, machine, Conduits.at(level, pipe));
    }

    /// Blueprints resolve the as-built endpoint against a proposed row.
    /// The destination is often still empty, so it cannot supply the ranking.
    static @Nullable Role port(Level level, BlockPos pipe, LoomPart part,
                               Direction face, BlockState machine, List<LoomPart> lanes) {
        if (part.kind() != Kind.WATER || !part.open(face)) return null;
        var block = machine.getBlock();
        var socket = face.getOpposite();
        var ports = MachinePorts.resolve(level, pipe.relative(face), machine);
        if (block instanceof FoundryTuyere && level instanceof ServerLevel server
                && FoundryTuyere.owner(server,pipe.relative(face),socket)==null)return null;
        if (block instanceof BlastStoveBlock.Jacket && level instanceof ServerLevel server
                && BlastStoveBlock.Jacket.coolant(server,pipe.relative(face),socket) == null) return null;
        return port(machine, ports, part, face, lanes);
    }

    /// A saved blueprint supplies the surveyed assignments instead of reading a live chunk.
    static @Nullable Role port(BlockState machine, MachinePorts ports, LoomPart part, Direction face, List<LoomPart> lanes) {
        if (part.kind() != Kind.WATER || !part.open(face)) return null;
        var block = machine.getBlock();
        var socket = face.getOpposite();
        if (face.getAxis().isHorizontal() && (block instanceof PenstockBlock
                || (block instanceof HeadRunnerBlock || block instanceof WeirBlock) && ports.side(Role.WATER)==socket))
            return LoomLinks.entry(lanes,Kind.WATER,face)==part.id()
                    ? (block instanceof PenstockBlock ? Role.PRODUCT : Role.WATER) : null;
        if (!FluidPipeBlock.terminal(machine, socket, ports)) return null;
        Role first = Role.PRODUCT, second = null;
        if(block instanceof LunarSpring.Bowl){if(socket==machine.getValue(LunarSpring.FACING))first=Role.PRODUCT;}
        else if(block instanceof AqueductBlock){first=socket==machine.getValue(AqueductBlock.FACING)?Role.PRODUCT:Role.WATER;} else if (block instanceof RelayPumpBlock || block instanceof SteamGeneratorBlock) {
            if (ports.side(Role.WATER) == socket) {
                first = Role.WATER;
                if (ports.side(Role.PRODUCT) == socket) second = Role.PRODUCT;
            }
        } else if (block instanceof WeirBlock) {
            if (ports.side(Role.BYPRODUCT) == socket) {
                if (ports.side(Role.PRODUCT) == socket) second = Role.BYPRODUCT;
                else first = Role.BYPRODUCT;
            }
        } else if (block instanceof WaterworksBlock.Port)
            first=machine.getValue(WaterworksBlock.Port.OUTLET)?Role.PRODUCT:Role.WATER;
        else if (block instanceof CisternValveBlock)
            first = machine.getValue(CisternValveBlock.OUTLET) ? Role.PRODUCT : Role.WATER;
        else if (block instanceof FoundryTuyere || block instanceof BlastStoveBlock.Jacket || block instanceof BucketDockBlock) first = Role.WATER;
        else if (block instanceof ProcessBuffer.Host host && host.tankCapacity() > 0
                 && !(block instanceof RefluxStillBlock || block instanceof RiverPumpBlock
                     || block instanceof HeadRunnerBlock || block instanceof LavaLadleBlock)) {
            first = host.tankPort();
            if (host.hasCore() && ports.side(Role.MEDIUM) == socket) {
                if (ports.side(first) == socket) second = Role.MEDIUM;
                else first = Role.MEDIUM;
            }
        }
        if (second != null) {
            var split = pair(lanes, face, block instanceof RelayPumpBlock || block instanceof SteamGeneratorBlock);
            if (split != null)
                return split.first == part.id() ? first : split.second == part.id() ? second : null;
            if (block instanceof SteamGeneratorBlock) {
                if (boilerReturn(lanes,face) == part.id()) return Role.PRODUCT;
                if (!part.sends(face) || LoomLinks.entry(lanes,Kind.WATER,face,part.id()) > 0) return null;
            }
            // A common pump or spillway needs both bores at once.
            if (block instanceof RelayPumpBlock || block instanceof WeirBlock) return null;
        }
        return LoomLinks.entry(lanes, Kind.WATER, face) == part.id() ? first : null;
    }

    static boolean hotInlet(BlockState machine, Role port) {
        return port == Role.MEDIUM && machine.getBlock() instanceof ProcessBuffer.Host host && host.hasCore();
    }

    private static @Nullable String label(ServerLevel level, BlockPos pipe, int id) {
        var part = Conduits.find(level, pipe, id);
        if (part == null) return null;
        for (var face : FluidPipeBlock.SIDES) {
            if (!part.open(face)) continue;
            var state = PowerCableBlock.loaded(level, pipe.relative(face));
            if (state == null) continue;
            var block = state.getBlock();
            if (!(block instanceof RelayPumpBlock || block instanceof WeirBlock || block instanceof SteamGeneratorBlock
                    || block instanceof ProcessBuffer.Host host && host.hasCore())) continue;
            var target = port(level, pipe, part, face, state);
            if (target == null) continue;
            if (block instanceof SteamGeneratorBlock) return target == Role.WATER ? "water" : "condensate";
            if (block instanceof RelayPumpBlock) return target == Role.WATER ? "intake" : "delivery";
            if (block instanceof WeirBlock) return target == Role.PRODUCT ? "weir_main" : "weir_over";
            return hotInlet(state,target) ? "lava" : "water";
        }
        return null;
    }

    public static @Nullable Gauge read(ServerLevel level, BlockPos pos, int id) {
        if (id <= 0 || !PowerCableBlock.activePosition(level, pos)) return null;
        var lane = Conduits.find(level, pos, id);
        if (lane == null) return null;
        if (lane.kind() == LoomPart.Kind.STEAM) {
            var f = SteamMain.inspect(level, pos, id);
            return new Gauge(true, false, f.length(), 0, 0, f.sources(), f.ready(), f.uses(), f.limited());
        }
        if (lane.kind() != LoomPart.Kind.WATER) return null;
        var run = FluidLine.tapped(level, pos, id, false);
        if (!run.exhausted() && run.capacity() == 0) run = FluidLine.tapped(level, pos, id, true);
        return new Gauge(false, run.hot(), run.length(), run.capacity() - run.room(), run.capacity(),
                0, 0, run.machines(), run.exhausted());
    }

    public static Component info(ServerLevel level, BlockPos pos, int id) {
        var g = read(level, pos, id);
        if (g == null) return Component.empty();
        if (g.steam()) return g.sources() == 0
                ? Component.translatable("status.veilmatics.steam_duct.dry", SteamCourse.REACH)
                : Component.translatable("status.veilmatics.steam_duct.line", g.sources(), g.ready(), g.users());
        if (g.limited()) return Component.translatable("status.veilmatics.line.limit", FluidLine.MAX_PIPES);
        var socket = label(level, pos, id);
        var info = g.capacity() == 0 ? Component.translatable("status.veilmatics.line.empty")
                : Component.translatable("status.veilmatics.line." + (g.hot() ? "lava" : "water"),
                        g.length(), g.users(), EngineeringUnits.volume(g.stored()), EngineeringUnits.volume(g.capacity()));
        return socket == null ? info
                : Component.translatable("machine_ports.veilmatics.role." + socket).append("  ").append(info);
    }
}
