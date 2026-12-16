package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.GalleryStepsBlock;
import io.github.tki_sor.veilmatics.server.ServiceDeckBlock;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/// Bearing metal in service_deck.json and gallery_steps.json, in local block units.
/// The collision plates deliberately bridge the slots, but neither the installation
/// preview nor a hoist's landing mark should paint over those openings.
record GallerySheet(double x0, double y0, double z0, double x1, double y1, double z1) {
    private static final GallerySheet[] DECK_Z = {
            plate(0, 13, 0, 1.5, 16, 16), plate(14.5, 13, 0, 16, 16, 16),
            plate(7, 13, 0, 9, 16, 16),
            plate(1.5, 14.5, 0, 7, 16, 1), plate(9, 14.5, 0, 14.5, 16, 1),
            plate(1.5, 14.5, 4.25, 7, 16, 6.5), plate(9, 14.5, 4.25, 14.5, 16, 6.5),
            plate(1.5, 14.5, 9.5, 7, 16, 11.75), plate(9, 14.5, 9.5, 14.5, 16, 11.75),
            plate(1.5, 14.5, 15, 7, 16, 16), plate(9, 14.5, 15, 14.5, 16, 16)
    };
    private static final GallerySheet[] DECK_X = turn(DECK_Z);
    private static final GallerySheet[] UP_NORTH = {
            plate(0, 14, 0, 16, 16, 3), plate(0, 14, 3.625, 16, 16, 8),
            plate(0, 6, 8, 16, 8, 11), plate(0, 6, 11.625, 16, 8, 16)
    };
    private static final GallerySheet[] UP_EAST = turn(UP_NORTH);
    private static final GallerySheet[] UP_SOUTH = turn(UP_EAST);
    private static final GallerySheet[] UP_WEST = turn(UP_SOUTH);

    /// Read-only, pre-rotated treads or grating. No braces below the walking surface.
    static GallerySheet[] forState(BlockState state) {
        if (state.getBlock() instanceof ServiceDeckBlock)
            return state.getValue(ServiceDeckBlock.AXIS) == Direction.Axis.X ? DECK_X : DECK_Z;
        if (state.getBlock() instanceof GalleryStepsBlock) {
            return switch (state.getValue(GalleryStepsBlock.FACING)) {
                case NORTH -> UP_NORTH;
                case EAST -> UP_EAST;
                case SOUTH -> UP_SOUTH;
                case WEST -> UP_WEST;
                default -> null;
            };
        }
        return null;
    }

    private static GallerySheet plate(double x, double y, double z, double u, double v, double w) {
        return new GallerySheet(x / 16, y / 16, z / 16, u / 16, v / 16, w / 16);
    }

    private static GallerySheet[] turn(GallerySheet[] north) {
        var east = new GallerySheet[north.length];
        for (int i = 0; i < north.length; ++i) {
            var p = north[i];
            east[i] = new GallerySheet(1 - p.z1, p.y0, p.x0, 1 - p.z0, p.y1, p.x1);
        }
        return east;
    }
}
