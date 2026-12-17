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
        if (block instanceof RelayPumpBlock || block instanceof SteamGeneratorBlock) {
            if (ports.side(Role.WATER) == socket) {
                first = Role.WATER;
                if (ports.side(Role.PRODUCT) == socket) second = Role.PRODUCT;
            }
        } else if (block instanceof WeirBlock) {
            if (ports.side(Role.BYPRODUCT) == socket) {
                if (ports.side(Role.PRODUCT) == socket) second = Role.BYPRODUCT;
                else first = Role.BYPRODUCT;
            }
        } else if (block instanceof CisternValveBlock)
            first = machine.getValue(CisternValveBlock.OUTLET) ? Role.PRODUCT : Role.WATER;
        else if (block instanceof BlastStoveBlock.Jacket || block instanceof BucketDockBlock) first = Role.WATER;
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
            // A common feed/return without two working bores is a short.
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
