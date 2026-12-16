package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/// A drop flag at the actual stopped outlet. The lip must clear a conveyor,
/// the socket's gasket at 11.98 and the underside of the porcelain pole shoes.
/// One ivory band marks a main tray, two the return tray. Floor and overhead
/// outlets repeat at the near and rear sills with a stepped direction mark.
final class CellShutter {
    enum Face { FRAME, RED, IVORY }
    record Part(float x, float y, float z, float w, float h, float d, Face face) {}

    /// Mirror the latch on the rectifier. A full-height neighbour can hide the
    /// physical tray, but this plate is still visible from the opposite side.
    private static final List<Part> MAIN_TRIP = trip(false);
    private static final List<Part> RETURN_TRIP = trip(true);
    static List<Part> trip(int outlets) {
        return Port.blockedResidue(outlets) ? RETURN_TRIP : MAIN_TRIP;
    }

    private static List<Part> trip(boolean residue) {
        var parts = new ArrayList<Part>(3);
        parts.add(new Part(6.15f,14.07f,12.86f,3.70f,.96f,1.04f,Face.RED));
        if (residue) {
            parts.add(new Part(6.69f,15.03f,12.86f,.76f,.77f,1.04f,Face.IVORY));
            parts.add(new Part(8.55f,15.03f,12.86f,.76f,.77f,1.04f,Face.IVORY));
        } else {
            parts.add(new Part(7.43f,15.03f,12.86f,1.14f,.77f,1.04f,Face.IVORY));
        }
        return List.copyOf(parts);
    }

    private static final Map<Port, List<Part>> MAIN = new EnumMap<>(Port.class);
    private static final Map<Port, List<Part>> SIDE = new EnumMap<>(Port.class);
    static {
        for (var port : Port.values()) {
            MAIN.put(port, raise(port, false));
            SIDE.put(port, raise(port, true));
        }
    }

    private CellShutter() {}
    static List<Part> parts(int outlets) {
        return (Port.blockedResidue(outlets) ? SIDE : MAIN).get(Port.blocked(outlets));
    }

    private static List<Part> raise(Port port, boolean residue) {
        var parts = new ArrayList<Part>(10);
        var side = switch (port) {
            case UP -> Port.REAR;
            case DOWN -> Port.FRONT;
            default -> port;
        };
        boolean rear = side == Port.REAR;
        float base = rear ? 12.95f : side.x != 0 ? 10.15f : 10.3f;
        float bar = 14.23f;
        for (float u : new float[] {5.23f, 10.17f})
            add(parts, side, u, base, 1.48f, .60f, bar-base, .52f, Face.FRAME);
        add(parts, side, 4.97f, bar, .23f, 6.06f, .36f, 1.81f, Face.FRAME);
        // Split the paint instead of stacking coplanar faces. The narrow bands
        // read from above as well as from the end of a full belt.
        float start = 5.08f;
        for (int i = 0; i < (residue ? 2 : 1); i++) {
            float stripe = residue ? 6.57f + i * 2.18f : 7.60f;
            float width = residue ? .68f : .8f;
            add(parts, side, start, bar+.36f, .30f, stripe-start, 1.15f, 1.65f, Face.RED);
            add(parts, side, stripe, bar+.36f, .30f, width, 1.15f, 1.65f, Face.IVORY);
            start = stripe + width;
        }
        add(parts, side, start, bar+.36f, .30f, 10.92f-start, 1.15f, 1.65f, Face.RED);
        if (port.y != 0) {
            // The two end tabs frame the outlet above. The single centre tab points down.
            if (port == Port.DOWN) {
                add(parts, side, 7.25f, bar-1.5f, .32f, 1.5f, 1.5f, .99f, Face.RED);
            } else {
                for (float u : new float[] {5.30f, 9.71f})
                    add(parts, side, u, bar-1.01f, .32f, .99f, 1.01f, 1.08f, Face.RED);
            }
        }
        return List.copyOf(parts);
    }

    private static void add(List<Part> out, Port side, float x, float y, float depth,
                            float w, float h, float d, Face finish) {
        float inset = side.x + side.z > 0 ? 16-depth-d : depth;
        out.add(side.x == 0 ? new Part(x,y,inset,w,h,d,finish)
                : new Part(inset,y,x-1.58f,d,h,w,finish));
    }
}
