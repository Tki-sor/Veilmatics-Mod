package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.ModuleRule.Note;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;

/// An installation, never its pressure, wattage, cargo or network id. The
/// first two knobs and the filter key belong to the track above the bundle.
/// Every run has a stable local id, geometry, settings and six four-bit
/// edge signatures; a panel may share one face with several other sockets.
record LoomDrawing(List<LoomPart> parts, List<Integer> edges) {
    private static final LoomPart.Kind[] KINDS = LoomPart.Kind.values();
    private static final Direction[] SIDES = Direction.values();
    private static final int HEADER = 2, WORDS = 3;

    LoomDrawing {
        parts = List.copyOf(parts);
        edges = List.copyOf(edges);
        if (parts.isEmpty() || parts.size() > LoomContents.LIMIT || parts.size() != edges.size())
            throw new IllegalArgumentException("Bad conduit count");
    }

    Note note(Note belt) {
        var out = new ArrayList<Integer>(HEADER + WORDS * parts.size());
        out.add(belt.number(0));
        out.add(belt.number(1));
        for (int i = 0; i < parts.size(); ++i) {
            var p = parts.get(i);
            int sockets = edges.get(i);
            out.add(p.id());
            out.add(p.kind().ordinal() | p.x() << 2 | p.y() << 6 | p.z() << 10
                    | (p.fixed() ? 1 << 14 : 0) | (sockets & 65535) << 15);
            out.add(p.sides() | p.blocked() << 6 | p.input() << 12 | p.output() << 18 | (sockets >>> 16) << 24);
        }
        return new Note(out, belt.ids());
    }

    static LoomDrawing read(Note note) {
        int n = note.numbers().size() - HEADER;
        if (n <= 0 || n % WORDS != 0 || n > WORDS * LoomContents.LIMIT)
            throw new IllegalArgumentException("Incomplete conduit sleeve");
        var parts = new ArrayList<LoomPart>(n / WORDS);
        var edges = new ArrayList<Integer>(n / WORDS);
        for (int i = HEADER; i < note.numbers().size(); i += WORDS) {
            int id = note.number(i), g = note.number(i+1), f = note.number(i+2);
            if (id <= 0 || id == Integer.MAX_VALUE || g < 0 || (g & 3) >= KINDS.length)
                throw new IllegalArgumentException("Invalid conduit identity");
            var piece = new LoomPart(id, KINDS[g & 3], g >> 2 & 15, g >> 6 & 15, g >> 10 & 15,
                    f & 63, f >> 6 & 63, f >> 12 & 63, f >> 18 & 63, (g & 1 << 14) != 0);
            if (!piece.valid()) throw new IllegalArgumentException("Invalid conduit layout");
            for (var peer : parts) if (peer.id() == id) throw new IllegalArgumentException("Duplicate conduit id");
            parts.add(piece);
            edges.add(g >>> 15 | (f >>> 24) << 16);
        }
        return new LoomDrawing(parts, edges);
    }

    int edge(int index, Direction face) {
        return edges.get(index) >> (face.ordinal() * 4) & 15;
    }

    /// Codes 1..9 name the actual mating lane by its transverse position,
    /// not a neighbour's unrelated local id. 0 is free; 10..15 are terminals.
    static int pin(LoomPart peer, Direction side) {
        var axis = side.getAxis();
        int a = axis == Direction.Axis.X ? peer.z() : peer.x();
        int b = axis == Direction.Axis.Y ? peer.z() : peer.y();
        return 1 + (a-3)/5 + 3*((b-3)/5);
    }

    private static int mapPin(int pin, Direction side, Direction to, Rotation turn, Mirror flip) {
        if (pin == 0 || pin > 9) return pin;
        var axis = side.getAxis();
        int a = 3 + 5*((pin-1)%3), b = 3 + 5*((pin-1)/3);
        var point = new LoomPart(0, LoomPart.Kind.CABLE, axis == Direction.Axis.X ? 8 : a,
                axis == Direction.Axis.Y ? 8 : b, axis == Direction.Axis.Z ? 8 : axis == Direction.Axis.X ? a : b,
                LoomPart.ALL, 0, 0, 0, true);
        return pin(point.mirror(flip).rotate(turn), to);
    }

    LoomDrawing turn(Rotation rotation, Mirror mirror) {
        if (rotation == Rotation.NONE && mirror == Mirror.NONE) return this;
        var moved = new ArrayList<LoomPart>(parts.size());
        var sockets = new ArrayList<Integer>(parts.size());
        for (int i = 0; i < parts.size(); ++i) {
            moved.add(parts.get(i).mirror(mirror).rotate(rotation));
            int lanes = 0;
            if (edges.get(i) != 0) for (var side : SIDES) {
                Direction to = rotation.rotate(mirror.mirror(side));
                lanes |= mapPin(edge(i, side), side, to, rotation, mirror) << (to.ordinal()*4);
            }
            sockets.add(lanes);
        }
        return new LoomDrawing(moved, sockets);
    }
}
