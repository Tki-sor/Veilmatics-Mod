package io.github.tki_sor.veilmatics.server;

import static net.minecraft.core.Direction.*;

import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;

/// The field instrument sees six world faces. The cooling demonstration has
/// five shutters, with the sixth face occupied by the boiler on its left.
final class JacketFaces {
    private static final Direction[] WORLD = Direction.values();
    private static final Direction[][] VIEWS = new Direction[WORLD.length][];
    static {
        // The five shutters are lid, far, right, near, base. Rotate the tank
        // about Y for a side inlet and about Z for a vertical pair.
        VIEWS[WEST.ordinal()]  = new Direction[]{UP, NORTH, EAST, SOUTH, DOWN};
        VIEWS[NORTH.ordinal()] = new Direction[]{UP, EAST, SOUTH, WEST, DOWN};
        VIEWS[EAST.ordinal()]  = new Direction[]{UP, SOUTH, WEST, NORTH, DOWN};
        VIEWS[SOUTH.ordinal()] = new Direction[]{UP, WEST, NORTH, EAST, DOWN};
        VIEWS[UP.ordinal()]    = new Direction[]{EAST, NORTH, DOWN, SOUTH, WEST};
        VIEWS[DOWN.ordinal()]  = new Direction[]{WEST, NORTH, UP, SOUTH, EAST};
    }

    private JacketFaces() {}

    static int pack(int air, @Nullable Direction boiler) {
        return (air & 63) | (boiler == null ? 0 : (boiler.ordinal() + 1) << 6);
    }

    /// No link means no live example. A freestanding tank can have all six
    /// faces open; dropping one of them would invent a lower cooling rate.
    static int diagram(int packed) {
        int dock = (packed >>> 6) - 1;
        if (dock < 0 || dock >= WORLD.length || (packed & (1 << dock)) != 0) return -1;
        int vents = 0;
        var directions = VIEWS[dock];
        for (int i = 0; i < directions.length; i++)
            if ((packed & (1 << directions[i].ordinal())) != 0) vents |= 1 << i;
        return vents;
    }
}
