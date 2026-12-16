package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.server.LineSemaphoreBlock;
import io.github.tki_sor.veilmatics.server.RouteFlagBlock;
import io.github.tki_sor.veilmatics.server.RouteFlagEntity;
import io.github.tki_sor.veilmatics.simulation.SightLane;
import io.github.tki_sor.veilmatics.simulation.SightLane.Face;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

/// A mechanical request to follow one wing lights the service studs and
/// the matching tower collar. These are real, occluded surfaces, not a HUD
/// line through walls. They never create a light source or read inventories.
final class GalleryGuide {
    private GalleryGuide() {}

    static AABB bounds(RouteFlagEntity unit) {
        var box = new AABB(unit.getBlockPos());
        var a = unit.side(false);
        var b = unit.side(true);
        if (!a.held() && !b.held() || !unit.getBlockState().hasProperty(RouteFlagBlock.FACING)) return box;
        var axis = unit.getBlockState().getValue(RouteFlagBlock.FACING).getClockWise();
        if (a.held()) box = box.expandTowards(-axis.getStepX() * a.blocks(), 0, -axis.getStepZ() * a.blocks());
        if (b.held()) box = box.expandTowards(axis.getStepX() * b.blocks(), 0, axis.getStepZ() * b.blocks());
        return box.expandTowards(0, -2, 0).inflate(Math.abs(axis.getStepZ()), 0, Math.abs(axis.getStepX()));
    }

    /// Inspect just the held reach, for ten seconds at most. Hide immediately
    /// on an unloaded bay, cut line or changed flag, even before resampling.
    static boolean intact(Level level, BlockPos origin, Direction bearing, Face target) {
        if (!target.held() || !target.raised()) return false;
        var cursor = origin.mutable().move(Direction.DOWN);
        for (int i = 0; i <= target.blocks(); i++) {
            if (i != 0) cursor.move(bearing);
            if (i == target.blocks() && target.socket() == SightLane.END) break;
            if (!level.hasChunkAt(cursor) || !RouteFlagBlock.carries(level.getBlockState(cursor), bearing.getAxis()))
                return false;
        }
        if (target.socket() != SightLane.END) cursor.move(RouteFlagBlock.branch(bearing, target.socket()));
        if (!level.hasChunkAt(cursor)) return false;
        var contact = level.getBlockState(cursor);
        return contact.getBlock() instanceof LineSemaphoreBlock
                && contact.getValue(LineSemaphoreBlock.FLAG) == RouteFlagBlock.cause(target);
    }

    private static final int LIGHT = LightCoordsUtil.FULL_BRIGHT;
    private static final int STEEL = 0xff334652, EDGE = 0xfff8d998;

    static void show(PoseStack.Pose root, VertexConsumer out, Face face, boolean left) {
        var board = root.copy();
        board.translate(8, 0, 8);
        if (left) board.rotateDegrees(Axis.YP, 180);
        int enamel = switch (RouteFlagBlock.cause(face)) {
            case DRY, RESERVE -> 0xff53ebeb;
            case HOT_CORE -> 0xffff983b;
            case DRIVE -> 0xffffd35e;
            case JAM, QUEUE, TAIL -> 0xffff6d49;
            case SHORT -> 0xffe1d5b3;
            default -> 0xff72e9a4;
        };
        // The centre stringer on a deck and the cap on a guard-rail
        // share one plane. Opposite journeys use opposite halves of it.
        for (int n = 1; n <= face.blocks(); n++) {
            if (n == face.blocks() && (face.socket() == SightLane.END || face.socket() == SightLane.TOP)) break;
            float x = 16 * n;
            LiquidMesh.volume(board, out, LIGHT, x - 1.71F, .03F, -.94F, x + 1.71F, .34F, -.12F,
                    enamel, EDGE, STEEL);
        }
        float y = switch (face.socket()) {
            case SightLane.TOP -> 0;
            case SightLane.UNDER -> -32;
            default -> -16;
        };
        float z = switch (face.socket()) {
            case SightLane.PORT -> -16;
            case SightLane.STARBOARD -> 16;
            default -> 0;
        };
        board.translate(16 * face.blocks(), y, z);
        // Clasp the corners of the shade without replacing its normal light.
        for (int i = 0; i < 4; i++) {
            LiquidMesh.volume(board, out, LIGHT, 3.8F, 14.14F, 6.14F, 6.98F, 15.44F, 6.98F, EDGE, enamel, STEEL);
            LiquidMesh.volume(board, out, LIGHT, 6.14F, 14.14F, 3.8F, 6.98F, 15.44F, 6.14F, EDGE, enamel, STEEL);
            board.rotateDegrees(Axis.YP, 90);
        }
    }
}
