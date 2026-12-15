package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.Direction;

/// A drawing records each fitting relative to the front, not the north of its original site.
/// Six roles × six possible sides fit in the low sixteen bits of one vanilla button packet.
public record PortPlan(PortStencil machine, int code) {
    private static final Direction[] FACES = Direction.values();

    public PortPlan {
        if (machine == null || !valid(machine, code)) throw new IllegalArgumentException("Invalid machine drawing");
    }

    public static boolean valid(PortStencil machine, int code) {
        if (code < 0) return false;
        for (var ignored : machine.roles()) code /= FACES.length;
        return code == 0;
    }

    public static PortPlan of(MachinePorts ports) {
        var type = ports.type();
        if (type == null) throw new IllegalArgumentException("Unrecognised machine");
        int code = 0;
        for (var role : type.roles()) {
            var side = local(ports.front(), ports.side(role));
            code = FACES.length * code + side.ordinal();
        }
        return new PortPlan(type,code);
    }

    public MachinePorts facing(Direction front) {
        var result = new MachinePorts(machine,front,0);
        int value = code;
        for (int i = machine.roles().size() - 1; i >= 0; i--) {
            result = result.with(machine.roles().get(i), world(front,FACES[value % FACES.length]));
            value /= FACES.length;
        }
        return result;
    }

    public static Direction local(Direction front, Direction side) {
        if (side.getAxis().isVertical()) return side;
        if (side == front) return Direction.NORTH;
        if (side == front.getOpposite()) return Direction.SOUTH;
        return side == front.getClockWise() ? Direction.EAST : Direction.WEST;
    }

    public static Direction world(Direction front, Direction local) {
        return switch (local) {
            case NORTH -> front;
            case EAST -> front.getClockWise();
            case SOUTH -> front.getOpposite();
            case WEST -> front.getCounterClockWise();
            case UP, DOWN -> local;
        };
    }
}
