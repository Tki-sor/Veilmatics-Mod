package io.github.tki_sor.veilmatics.server;

import static net.minecraft.core.Direction.*;

import net.minecraft.core.Direction;

public final class JacketFacesTest {
    private JacketFacesTest() {}

    private static void check(boolean condition) {
        if (!condition) throw new AssertionError("Cooling jacket lost a physical face");
    }

    public static void main(String[] args) {
        for (var inlet : Direction.values()) {
            int occupied = 1 << inlet.ordinal();
            long seen = 0;
            for (int air = 0; air < 64; air++) {
                int encoded = JacketFaces.pack(air, inlet);
                check((encoded & 63) == air && encoded <= 0x1ff);
                int shutters = JacketFaces.diagram(encoded);
                if ((air & occupied) != 0) {
                    check(shutters == -1);
                    continue;
                }
                check(shutters >= 0 && shutters <= 31);
                check(Integer.bitCount(air) == Integer.bitCount(shutters));
                seen |= 1L << shutters;
            }
            check(seen == 0xffff_ffffL);
            check(JacketFaces.diagram(JacketFaces.pack(1 << inlet.getOpposite().ordinal(), inlet)) == 4);
        }
        for (int air = 0; air < 64; air++) check(JacketFaces.diagram(JacketFaces.pack(air, null)) == -1);
        check(JacketFaces.diagram(7 << 6) == -1);
        check(JacketFaces.diagram(JacketFaces.pack(1 << NORTH.ordinal(), WEST)) == 2);
        check(JacketFaces.diagram(JacketFaces.pack(1 << NORTH.ordinal(), EAST)) == 8);
        check(JacketFaces.diagram(JacketFaces.pack(1 << EAST.ordinal(), UP)) == 1);
        check(JacketFaces.diagram(JacketFaces.pack(1 << WEST.ordinal(), DOWN)) == 1);
        System.out.println("Cooling jacket: 6 orientations x 32 vent patterns verified");
    }
}
