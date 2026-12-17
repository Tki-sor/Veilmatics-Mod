package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.LoomPart.Kind;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

/// A contact belongs to a pair of local ports, not to a whole block.
/// Find the physical mate before testing check valves; reversing a port
/// must never make a cable jump onto a different parallel circuit.
public final class LoomLinks {
    private LoomLinks() {}

    public static boolean sends(LoomPart part, Direction side) {
        return part.open(side) && part.sends(side);
    }

    public static boolean receives(LoomPart part, Direction side) {
        return part.open(side) && part.accepts(side);
    }

    /// Outgoing from p. Positive = adjacent local id, 0 = the sole socket on
    /// a conventional neighbour (its actual capability still needs checking).
    /// A sealed face, an unloaded chunk or a missing partner returns -1.
    public static int mate(Level level, BlockPos p, LoomPart part, Direction side) {
        if (!part.open(side)) return -1;
        var next = p.relative(side);
        var state = PowerCableBlock.loaded(level, next);
        if (state == null) return -1;
        var here = Conduits.at(level, p);
        if (!Conduits.is(state))
            return entry(here, part.kind(), side) == part.id() ? 0 : -1;
        return mate(here, Conduits.at(level, next), part, side);
    }

    /// From a conventional machine, pipe or cable toward a composite neighbour.
    public static int into(Level level, BlockPos legacy, Kind kind, Direction side) {
        return entry(level, legacy.relative(side), kind, side.getOpposite());
    }

    public static int entry(Level level, BlockPos compound, Kind kind, Direction face) {
        var state = PowerCableBlock.loaded(level, compound);
        return state != null && Conduits.is(state) ? entry(Conduits.at(level, compound), kind, face) : -1;
    }


    /// Face points *from the wires toward the machine*. A shared storage
    /// face has two independent terminals, not a tee. An explicit check
    /// direction beats height; otherwise low is charge and high is output.
    /// Stable local ids break ties: rotating a ceiling duct or reflecting
    /// two side-by-side lanes must never swap the source with the sink.
    public static int terminal(List<LoomPart> parts, Direction face, boolean twin, boolean intoMachine) {
        int first = entry(parts, Kind.CABLE, face);
        if (!twin || first < 1) return first;
        int second = entry(parts, Kind.CABLE, face, first);
        var a = Conduits.find(parts, first);
        var b = Conduits.find(parts, second);
        if (a == null) return -1;
        int left = preference(a, face);
        int right = b == null ? 0 : preference(b, face);
        if (left == 0 || right == 0 || left == right && Math.abs(left) == 2) {
            if (left != 0 && (left > 0) == intoMachine) return first;
            return right != 0 && (right > 0) == intoMachine ? second : -1;
        }
        boolean firstIn;
        if (Math.abs(left) == 2 || Math.abs(right) == 2) firstIn = left == 2 || right == -2;
        else if (b != null && face.getAxis() != Direction.Axis.Y && a.y() != b.y()) firstIn = a.y() < b.y();
        else firstIn = first < second;
        return firstIn == intoMachine ? first : second;
    }

    private static int preference(LoomPart p, Direction face) {
        if (!p.sends(face)) return p.accepts(face) ? -2 : 0;
        if (!p.accepts(face)) return 2;
        return face.getAxis() == Direction.Axis.Y || p.y() <= 8 ? 1 : -1;
    }

    /// If one of two contacts is removed or closed, the other is still
    /// physically seated in its old socket. The single-line default can be
    /// different, notably on ceilings or side-by-side runs. Preserve only
    /// the affected machine end using its ordinary editable one-way mask.
    /// No new saved data is needed; a reflected plan carries those bits too.
    static List<LoomPart> retain(Level level, BlockPos cell, List<LoomPart> before, List<LoomPart> after) {
        if (before.size() < 2 || after.isEmpty() || after.size() > before.size()) return after;
        int detached = 0;
        for (var lead : before) {
            if (lead.kind() != Kind.CABLE) continue;
            var current = Conduits.find(after, lead.id());
            int remaining = current == null || current.kind() != Kind.CABLE ? 0 : current.sides() & ~current.blocked();
            detached |= lead.sides() & ~lead.blocked() & ~remaining;
        }
        for (var side : Conduits.FACES) {
            int bit = LoomPart.bit(side);
            if ((detached & bit) == 0) continue;
            int in = terminal(before, side, true, true), out = terminal(before, side, true, false);
            if (in < 1 || out < 1) continue;
            var a = Conduits.find(after, in);
            var b = Conduits.find(after, out);
            boolean charge = a != null && a.kind() == Kind.CABLE && a.open(side);
            if (charge == (b != null && b.kind() == Kind.CABLE && b.open(side))) continue;
            var wire = charge ? a : b;
            if (wire == null || !wire.accepts(side) || !wire.sends(side)
                    || terminal(after, side, true, charge) == wire.id()) continue;
            var p = cell.relative(side);
            var state = PowerCableBlock.loaded(level, p);
            if (state == null || !PowerCableBlock.paired(level, p, state, side.getOpposite())) continue;
            var keep = new LoomPart(wire.id(), wire.kind(), wire.x(), wire.y(), wire.z(), wire.sides(),
                    wire.blocked(), charge ? wire.input() & ~bit : wire.input(),
                    charge ? wire.output() : wire.output() & ~bit, wire.fixed());
            after = Conduits.substitute(after, wire.id(), keep);
        }
        return after;
    }

    /// One traditional socket cannot bridge two same-kind lanes. Prefer
    /// an explicitly locked run, then centre, then the shortest elbow,
    /// then stable part id. Never select a lane based on insertion order.
    public static int entry(List<LoomPart> parts, Kind kind, Direction face) {
        return entry(parts, kind, face, 0);
    }

    /// A machine with two real ports for the same medium can reserve the
    /// first by id, then claim a distinct second lane with the same ranking.
    public static int entry(List<LoomPart> parts, Kind kind, Direction face, int skip) {
        int winner = -1, best = Integer.MAX_VALUE;
        for (int i = 0; i < parts.size(); i++) {
            var candidate = parts.get(i);
            if (candidate.id() == skip || candidate.kind() != kind || !candidate.open(face)) continue;
            int d = distance(candidate, face.getAxis()) + (candidate.fixed() ? 0 : 256);
            if (d < best || d == best && candidate.id() < winner) {
                best = d;
                winner = candidate.id();
            }
        }
        return winner;
    }

    /// Shared by live networks, placement previews and blueprint validation.
    /// First reserve all exact channels. Only one residual port on each
    /// side may use an offset elbow. This rule is direction independent.
    public static int mate(List<LoomPart> here, List<LoomPart> there, LoomPart part, Direction side) {
        if (!part.open(side)) return -1;
        var back = side.getOpposite();
        if (there instanceof Conduits.Legacy) {
            var slot = there.getFirst();
            return slot.kind() == part.kind() && (slot.blocked() & LoomPart.bit(back)) == 0
                    && entry(here,part.kind(),side) == part.id() ? slot.id() : -1;
        }
        if (here instanceof Conduits.Legacy) return entry(there,part.kind(),back);
        int direct = aligned(there, part, back);
        if (direct != -1) return direct;
        int other = -1;
        for (int i = 0; i < there.size(); i++) {
            var p = there.get(i);
            if (p.kind() != part.kind() || !p.open(back) || aligned(here, p, side) != -1) continue;
            if (other != -1) return -1;
            other = p.id();
        }
        if (other == -1) return -1;
        for (int i = 0; i < here.size(); i++) {
            var p = here.get(i);
            if (p.id() != part.id() && p.kind() == part.kind() && p.open(side)
                    && aligned(there, p, back) == -1) return -1;
        }
        return other;
    }

    private static int aligned(List<LoomPart> parts, LoomPart source, Direction face) {
        var axis = face.getAxis();
        for (int i = 0; i < parts.size(); i++) {
            var p = parts.get(i);
            if (p.kind() == source.kind() && p.open(face)
                    && (axis == Direction.Axis.X || p.x() == source.x())
                    && (axis == Direction.Axis.Y || p.y() == source.y())
                    && (axis == Direction.Axis.Z || p.z() == source.z())) return p.id();
        }
        return -1;
    }

    private static int distance(LoomPart part, Direction.Axis axis) {
        int dx = part.x() - 8, dy = part.y() - 8, dz = part.z() - 8;
        return (axis == Direction.Axis.X ? 0 : dx * dx)
                + (axis == Direction.Axis.Y ? 0 : dy * dy)
                + (axis == Direction.Axis.Z ? 0 : dz * dz);
    }
}
