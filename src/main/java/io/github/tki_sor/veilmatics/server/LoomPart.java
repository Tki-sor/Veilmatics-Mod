package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import java.util.function.UnaryOperator;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;

/// Stable per-cell key plus local pixel centre. A pipe is one junction with
/// up to six independent arms; coincident world positions are not junctions.
/// Zero is reserved for an uninstalled proposal. Keys survive all local edits.
public record LoomPart(int id, Kind kind, int x, int y, int z, int sides,
                       int blocked, int input, int output, boolean fixed) {
    public enum Kind {
        CABLE(1.25), WATER(1.875), STEAM(2), SIGNAL(.65);
        private final double radius;
        Kind(double radius) { this.radius = radius; }
        public double radius() { return radius; }
        public Item item() {
            return switch (this) {
                case CABLE -> ContentRegistry.POWER_CABLE_ITEM.get();
                case WATER -> ContentRegistry.FLUID_PIPE_ITEM.get();
                case STEAM -> ContentRegistry.STEAM_DUCT_ITEM.get();
                case SIGNAL -> ContentRegistry.SIGNAL_WIRE.get();
            };
        }
    }

    public static final int ALL = 63;
    public static int bit(Direction d) { return 1 << d.ordinal(); }
    public int offset(Direction.Axis a) { return a.choose(x, y, z); }
    public boolean open(Direction d) { return (sides & ~blocked & bit(d)) != 0; }
    public boolean accepts(Direction d) { return open(d) && (input & bit(d)) != 0; }
    public boolean sends(Direction d) { return open(d) && (output & bit(d)) != 0; }

    public LoomPart withId(int key) {
        return new LoomPart(key, kind, x, y, z, sides, blocked, input, output, fixed);
    }
    public LoomPart withSides(int ports) {
        return new LoomPart(id, kind, x, y, z, ports, blocked, input, output, fixed);
    }
    public LoomPart move(int px, int py, int pz) {
        return new LoomPart(id, kind, px, py, pz, sides, blocked, input, output, fixed);
    }
    private static int map(int flags, UnaryOperator<Direction> f) {
        int result = 0;
        for (Direction d : Direction.values()) if ((flags & bit(d)) != 0) result |= bit(f.apply(d));
        return result;
    }
    private LoomPart turn(int px, int pz, UnaryOperator<Direction> f) {
        return new LoomPart(id, kind, px, y, pz, map(sides, f), map(blocked, f),
                map(input, f), map(output, f), fixed);
    }
    public LoomPart rotate(Rotation rotation) {
        return switch (rotation) {
            case NONE -> this;
            case CLOCKWISE_90 -> turn(16-z, x, rotation::rotate);
            case CLOCKWISE_180 -> turn(16-x, 16-z, rotation::rotate);
            case COUNTERCLOCKWISE_90 -> turn(z, 16-x, rotation::rotate);
        };
    }
    public LoomPart mirror(Mirror mirror) {
        return switch (mirror) {
            case NONE -> this;
            case LEFT_RIGHT -> turn(x, 16-z, mirror::mirror);
            case FRONT_BACK -> turn(16-x, z, mirror::mirror);
        };
    }

    public boolean valid() {
        return id >= 0 && kind != null && valid(x) && valid(y) && valid(z) && sides != 0
                && ((sides | blocked | input | output) & ~ALL) == 0;
    }
    private static boolean valid(int n) { return n == 3 || n == 8 || n == 13; }
}
