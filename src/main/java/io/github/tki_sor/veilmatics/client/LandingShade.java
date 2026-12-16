package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.simulation.SuspendedFoot;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;

/// One soft footprint per suspended load. Resolve the receivers on the
/// client thread; the deferred mesh holds only clipped, local coordinates.
/// A patch never repeats the sprite on both sides of a ledge.
final class LandingShade implements Shapes.DoubleLineConsumer {
    private static final Identifier SHADE =
            Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "textures/effect/landing.png");
    private static final int STRIDE = 10;
    // A diameter strictly less than one block intersects at most 2 x 2 cells.
    private final float[] faces = new float[4 * STRIDE];
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
    private int used;
    private double left, right, north, south, top, area, x0, x1, z0, z1;

    void clear() { used = 0; }

    void follow(Level level, BlockPos anchor, Direction forward, Vec3 view, double across,
                double height, double along, double rx, double rz, boolean loaded) {
        if (!CameraController.active()) return;
        double x = anchor.getX() + .5 + forward.getStepZ() * across + forward.getStepX() * along;
        double z = anchor.getZ() + .5 - forward.getStepX() * across + forward.getStepZ() * along;
        double y = anchor.getY() + height;
        double d2 = view.distanceToSqr(x, y, z);
        if (d2 >= 64 * 64) return;
        double distance = Math.sqrt(d2);
        boolean eastWest = forward.getStepX() != 0;
        int base = (int) Math.floor(y);
        int bottom = Math.max(level.getMinY(), base - SuspendedFoot.MAX_DROP);
        int upper = Math.min(Math.min(base, level.getMaxY()), WorkshopCutaway.ceiling());
        for (int i = (int) Math.floor(x - SuspendedFoot.EDGE); i <= x + SuspendedFoot.EDGE; i++) {
            for (int j = (int) Math.floor(z - SuspendedFoot.EDGE); j <= z + SuspendedFoot.EDGE; j++) {
                var chunk = level.getChunkSource().getChunkNow(i >> 4, j >> 4);
                if (chunk == null) continue;
                for (int k = upper; k >= bottom; k--) {
                    var section = chunk.getSection((k >> 4) - level.getMinSectionY());
                    if (section.hasOnlyAir()) {
                        k &= ~15;
                        continue;
                    }
                    var state = section.getBlockState(i & 15, k & 15, j & 15);
                    if (state.isAir()) continue;
                    cursor.set(i, k, j);
                    double drop = y - k - 1;
                    double width = SuspendedFoot.edge(eastWest ? rz : rx, drop);
                    double depth = SuspendedFoot.edge(eastWest ? rx : rz, drop);
                    left = x - i - width;
                    right = x - i + width;
                    north = z - j - depth;
                    south = z - j + depth;
                    if (left >= 1 || right <= 0 || north >= 1 || south <= 0) continue;
                    top = area = 0;
                    if (state.isSolidRender()) {
                        consume(0, 0, 0, 1, 1, 1);
                    } else {
                        var shape = state.getCollisionShape(level, cursor);
                        if (!shape.isEmpty()) shape.forAllBoxes(this);
                        else if (state.getFluidState().is(FluidTags.WATER))
                            consume(0, 0, 0, 1, state.getFluidState().getHeight(level, cursor), 1);
                    }
                    if (area <= 0) continue;
                    double surface = k + top;
                    int density = SuspendedFoot.ink(y - surface, distance, loaded);
                    // Never project through an obstruction or draw the underside.
                    if (density < 3 || view.y <= surface) break;
                    faces[used++] = (float) (i - anchor.getX() + x0);
                    faces[used++] = (float) (i - anchor.getX() + x1);
                    faces[used++] = (float) (j - anchor.getZ() + z0);
                    faces[used++] = (float) (j - anchor.getZ() + z1);
                    faces[used++] = (float) (surface - anchor.getY() + .004);
                    faces[used++] = (float) ((x0 - left) / (2 * width));
                    faces[used++] = (float) ((x1 - left) / (2 * width));
                    faces[used++] = (float) ((z0 - north) / (2 * depth));
                    faces[used++] = (float) ((z1 - north) / (2 * depth));
                    faces[used++] = density;
                    break;
                }
            }
        }
    }

    /// Prefer the highest occupied platform within this part of the
    /// footprint. Do not draw across a void inside a partial block.
    @Override public void consume(double x, double y, double z, double u, double v, double w) {
        double start = Math.max(Math.max(x, left), 0), end = Math.min(Math.min(u, right), 1);
        double near = Math.max(Math.max(z, north), 0), far = Math.min(Math.min(w, south), 1);
        if (start >= end || near >= far || v < top) return;
        double extent = (end - start) * (far - near);
        if (v == top && extent < area) return;
        area = extent;
        top = v;
        x0 = start;
        x1 = end;
        z0 = near;
        z1 = far;
    }

    void submit(PoseStack poses, SubmitNodeCollector out) {
        if (used != 0) out.submitCustomGeometry(poses, RenderTypes.entityTranslucentCull(SHADE), this::draw);
    }

    private void draw(PoseStack.Pose pose, VertexConsumer sink) {
        for (int a = 0; a < used; a += STRIDE) {
            int color = (int) faces[a + 9] << 24 | 0x071724;
            for (int n = 0; n < 4; n++) {
                int u = n >> 1, v = (n ^ u) & 1;
                sink.addVertex(pose, faces[a + u], faces[a + 4], faces[a + 2 + v])
                        .setColor(color).setUv(faces[a + 5 + u], faces[a + 7 + v])
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xf000f0).setNormal(pose, 0, 1, 0);
            }
        }
    }
}
