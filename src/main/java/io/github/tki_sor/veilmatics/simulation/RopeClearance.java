package io.github.tki_sor.veilmatics.simulation;

import java.util.Optional;

/// The two towers and the first and last shortening of the hoists lie
/// inside the stations. Only *passing* cars sweep the intervening cells.
/// The callback uses coordinates relative to the first loading floor.
public final class RopeClearance {
    private RopeClearance() {}

    @FunctionalInterface public interface Space {
        boolean free(int column, int y);
    }

    public static boolean passes(RopeSpan line, Space space) {
        for (int i = 1; i < line.run(); i++) {
            int ceiling = line.ceiling(i);
            for (int y = line.floor(i); y <= ceiling; y++) {
                if (!space.free(i, y)) return false;
            }
        }
        return true;
    }

    /// Find a paid remedy, not a teleport. Keep all installed risers and
    /// minimise added material, then hoist time and grade. A tunnel roof
    /// can rule out an otherwise cheaper solution, so retry both banks.
    public static Optional<RopeSpan> rig(int run, int baseRise, int near, int far, Space space) {
        if (run < 2 || run > RopeSpan.MAX_RUN || !RopeSpan.mast(near) || !RopeSpan.mast(far)
                || baseRise < -RopeSpan.MAX_RISE - RopeSpan.MAX_MAST
                || baseRise > RopeSpan.MAX_RISE + RopeSpan.MAX_MAST) return Optional.empty();
        int left = near, right = far;
        while (left < RopeSpan.MAX_MAST && space.free(0, left + 1)) left++;
        while (right < RopeSpan.MAX_MAST && space.free(run, baseRise + right + 1)) right++;
        for (int pieces = 0; pieces <= left - near + right - far; pieces++) {
            RopeSpan choice = null;
            for (int a = near; a <= Math.min(left, near + pieces); a++) {
                int b = far + pieces - (a - near);
                if (b > right) continue;
                int rise = baseRise + b - a;
                if (!RopeSpan.fits(run, rise)) continue;
                var option = new RopeSpan(run, rise, a, b);
                if (choice != null && (option.strokes() > choice.strokes() || option.strokes() == choice.strokes()
                        && Math.abs(rise) >= Math.abs(choice.rise()))) continue;
                if (passes(option, space)) choice = option;
            }
            if (choice != null) return Optional.of(choice);
        }
        return Optional.empty();
    }
}
