package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/// A machine-side shoe for the 7 px glass-line flange. All six orientations are
/// prepared once. The pipe owns the gasket up to the block boundary, never beyond it.
final class CellSocket {
    enum Finish { IRON, BLACK, BRASS, TEAL }
    record Piece(float x, float y, float z, float w, float h, float d, Finish finish, boolean detail) {}

    /// Rim positions are inside the glass but clear of the moving rake and wafer tray.
    /// The shoulder-facing glint is short across the tank and longer along its wall.
    record Spout(float x, float z, float lip, float radiusX, float radiusZ) {}

    private static final Map<Port, Spout> NOZZLES = Map.of(
            Port.FRONT, new Spout(8, 2.28f, 7.76f, 1f, .55f),
            Port.REAR, new Spout(8, 10.04f, 7.76f, 1f, .44f),
            Port.LEFT, new Spout(2.18f, 7.77f, 7.76f, .42f, 1f),
            Port.RIGHT, new Spout(13.82f, 7.77f, 7.76f, .42f, 1f),
            Port.UP, new Spout(8, 3.46f, 11.68f, 1f, 1f),
            Port.DOWN, new Spout(8, 3.46f, 3.64f, 1f, 1f));

    static Spout spout(Port port) { return NOZZLES.get(port); }

    private static final Map<Port, List<Piece>> SHAPES = new EnumMap<>(Port.class);
    static {
        for (Port port : Port.values()) SHAPES.put(port, profile(port));
    }

    private CellSocket() {}

    static List<Piece> pieces(Port port) { return SHAPES.get(port); }

    private static List<Piece> profile(Port side) {
        if (side == Port.DOWN) return List.of(); // The cast plinth is already flush.
        var parts = new ArrayList<Piece>();
        if (side == Port.UP) {
            // Behind the 7 px gasket, a narrower gooseneck fits between the electrode busbars.
            parts.add(new Piece(6.33f, 12.27f, 6.18f, 3.34f, 3.2f, 2.64f, Finish.IRON, false));
            parts.add(new Piece(6.12f, 15.4f, 5.63f, 3.76f, .56f, 3.28f, Finish.BLACK, false));
            parts.add(new Piece(6.18f, 13.46f, 6.05f, 3.64f, .55f, 2.88f, Finish.BRASS, true));
            parts.add(new Piece(6.95f, 12.05f, 2.59f, 2.1f, 1.21f, 6.18f, Finish.IRON, false));
            parts.add(new Piece(7.08f, 11.61f, 2.73f, 1.84f, .45f, 1.46f, Finish.TEAL, true));
        } else {
            // The end opposite the sight glass bridges the air gap below the rectifier.
            float length = side == Port.REAR ? 5.26f : 1.74f;
            face(parts, side, 5.86f, 5.86f, 4.28f, 4.28f, .58f, length, Finish.IRON, false);
            face(parts, side, 7.31f, 7.72f, 1.35f, 1.12f, length - .17f, .94f, Finish.TEAL, true);
            if (side == Port.REAR)
                face(parts, side, 5.52f, 5.61f, 4.96f, 4.8f, 3.98f, .55f, Finish.BRASS, true);
            // Three bands give the saddle a clipped silhouette with no coplanar overlapping faces.
            face(parts, side, 5.2f, 4.02f, 5.6f, 1.2f, .04f, .79f, Finish.BLACK, false);
            face(parts, side, 4.02f, 5.22f, 7.96f, 5.56f, .04f, .79f, Finish.IRON, false);
            face(parts, side, 5.2f, 10.78f, 5.6f, 1.2f, .04f, .79f, Finish.IRON, false);
            face(parts, side, 5.24f, 10.88f, 5.52f, .45f, .83f, .5f, Finish.BRASS, true);
            face(parts, side, 6.56f, 11.33f, 2.88f, .47f, .83f, .41f, Finish.TEAL, true);
        }
        return List.copyOf(parts);
    }

    private static void face(List<Piece> out, Port side, float u, float y, float width, float height,
                             float inset, float length, Finish material, boolean detail) {
        float start = side.x + side.z < 0 ? inset : 16 - inset - length;
        out.add(side.x != 0 ? new Piece(start, y, u, length, height, width, material, detail)
                : new Piece(u, y, start, width, height, length, material, detail));
    }
}
