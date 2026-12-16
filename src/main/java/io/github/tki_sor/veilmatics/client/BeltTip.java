package io.github.tki_sor.veilmatics.client;

import net.minecraft.core.BlockPos;

/// The projected world cell is not another mouse gesture. Keep only a
/// pinned belt's far end. A new pin, a layer change or clearing ends this
/// lease immediately; subpixel jitter on releasing SDL capture does not.
record BeltTip(BlockPos end, double x, double y) {
    boolean holds(int layer, double atX, double atY, boolean orbiting) {
        if (layer != end.getY()) return false;
        if (orbiting) return true;
        double dx = x - atX, dy = y - atY;
        return dx * dx + dy * dy <= 1.0;
    }
}
