package io.github.tki_sor.veilmatics.client;

import java.util.List;
import net.minecraft.core.BlockPos;

/// The projected world cell is not another mouse gesture. Keep only a
/// pinned belt's far end. A new pin, a layer change or clearing ends this
/// lease immediately; subpixel jitter on releasing SDL capture does not.
record BeltTip(BlockPos end, double x, double y) {
    static int bend(List<BlockPos> anchors, BlockPos end) {
        if (anchors.isEmpty()) return -1;
        var start = anchors.getLast();
        int span = anchors.size() - 1;
        if (start.equals(end) && span != 0) start = anchors.get(--span);
        return start.getX() != end.getX() && start.getZ() != end.getZ() ? span : -1;
    }

    /// A held use can add one far pin, never every cell crossed. Distinguish
    /// deliberate motion from a subpixel release or reprojected camera ray.
    record Pull(int button, BlockPos start, double x, double y, boolean bent) {
        Pull(int button, BlockPos start, double x, double y) {
            this(button, start, x, y, false);
        }

        Pull bend(BlockPos pos, double px, double py) {
            return pos.equals(start) ? this : new Pull(button, pos.immutable(), px, py, true);
        }

        boolean closes(BlockPos end, double px, double py) {
            return bent && start.equals(end) || spans(end, px, py);
        }

        boolean spans(BlockPos end, double toX, double toY) {
            if (start.getX() == end.getX() && start.getZ() == end.getZ()) return false;
            double dx = toX - x, dy = toY - y;
            return Double.isFinite(dx) && Double.isFinite(dy) && dx * dx + dy * dy >= 9;
        }
    }

    boolean holds(int layer, double atX, double atY, boolean orbiting) {
        if (layer != end.getY()) return false;
        if (orbiting) return true;
        double dx = x - atX, dy = y - atY;
        return dx * dx + dy * dy <= 1.0;
    }
}
