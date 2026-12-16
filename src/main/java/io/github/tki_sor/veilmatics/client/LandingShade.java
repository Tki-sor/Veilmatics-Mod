package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.WeighPanBlock;
import io.github.tki_sor.veilmatics.server.WeighPanEntity;
import io.github.tki_sor.veilmatics.simulation.SuspendedFoot;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;

import java.util.Arrays;

/// One soft footprint per suspended load. Resolve the receivers on the
/// client thread; the deferred mesh holds only clipped, local coordinates.
/// A patch never repeats the sprite on both sides of a ledge.
final class LandingShade implements Shapes.DoubleLineConsumer {
    private static final Identifier SHADE =
            Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "textures/effect/landing.png");
    private static final int STRIDE = 10;
    // A diameter strictly less than one block intersects at most 2 x 2 cells.
    private float[] faces = new float[4 * STRIDE];
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
    private enum Foot { BASKET, CLOSED_GRIP, OPEN_GRIP }

    private int used;
    private boolean turn;
    private float firstU;
    private double left, right, north, south, top, area, x0, x1, z0, z1;

    void clear() { used = 0; }

    void basket(Level level, BlockPos anchor, Direction forward, Vec3 view, double across,
                double height, double along, boolean loaded, float partial) {
        follow(level, anchor, forward, view, across, height, along, Foot.BASKET, loaded, 0, partial);
    }

    void grip(Level level, BlockPos anchor, Direction forward, Vec3 view,
              double across, double height, double along, double jaw, boolean loaded, float partial) {
        follow(level, anchor, forward, view, across, height, along,
                loaded ? Foot.CLOSED_GRIP : Foot.OPEN_GRIP, loaded, jaw, partial);
    }

    private void follow(Level level, BlockPos anchor, Direction forward, Vec3 view, double across,
                        double height, double along, Foot foot, boolean loaded, double jaw, float partial) {
        if (!CameraController.active()) return;
        double x = anchor.getX() + .5 + forward.getStepZ() * across + forward.getStepX() * along;
        double z = anchor.getZ() + .5 - forward.getStepX() * across + forward.getStepZ() * along;
        double y = anchor.getY() + height;
        // Follow mode culls the crane at the rail, not at the lower tray.
        // Use the same point here so extending the cable cannot pop the shadow.
        boolean followHoist = foot != Foot.BASKET && !CameraController.planning();
        double square = view.distanceToSqr(x, followHoist ? anchor.getY() : y, z);
        double exposure = SuspendedFoot.exposure(square, followHoist, loaded);
        if (exposure < 2.5) return; // Below the minimum 8-bit alpha even on solid ground.
        turn = forward.getStepX() != 0;
        firstU = foot == Foot.OPEN_GRIP ? .5F : 0;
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
                    double cross = foot == Foot.BASKET ? SuspendedFoot.basketWidth(drop)
                            : SuspendedFoot.edge((jaw + 1.5) / 16, drop);
                    double length = SuspendedFoot.edge(foot == Foot.BASKET ? .275 : .289, drop);
                    double width = turn ? length : cross;
                    double depth = turn ? cross : length;
                    left = x - i - width;
                    right = x - i + width;
                    north = z - j - depth;
                    south = z - j + depth;
                    if (left >= 1 || right <= 0 || north >= 1 || south <= 0) continue;
                    top = area = 0;
                    // A grate is solid underfoot by design, but its slots
                    // and the gaps between the stair treads pass daylight.
                    var sheets = GallerySheet.forState(state);
                    if (sheets != null) {
                        deck(sheets, anchor, view.y, y, exposure, !state.getFluidState().isEmpty());
                        break;
                    }
                    boolean solid = state.isSolidRender();
                    if (state.getBlock() instanceof WeighPanBlock) {
                        if (!(chunk.getBlockEntity(cursor, LevelChunk.EntityCreationType.CHECK)
                                instanceof WeighPanEntity pan) || pan.isRemoved()) break;
                        WeighPanRenderer.footprint(pan, level.getGameTime(), partial, view, this);
                        if (area <= 0) break;
                    } else if (solid) {
                        consume(0, 0, 0, 1, 1, 1);
                    } else {
                        var shape = state.getCollisionShape(level, cursor);
                        if (!shape.isEmpty()) {
                            // No visible bearing on barriers or out-of-cell
                            // collision volumes such as the top of a fence.
                            if (state.getRenderShape() == RenderShape.INVISIBLE) break;
                            shape.forAllBoxes(this);
                        } else {
                            var fluid = state.getFluidState();
                            if (!fluid.isEmpty()) {
                                // A flowing surface is triangulated from its
                                // neighbors. Never guess at a horizontal plane.
                                if (!fluid.isSource() || !fluid.is(FluidTags.WATER)) break;
                                consume(0, 0, 0, 1, fluid.getHeight(level, cursor), 1);
                            }
                        }
                    }
                    if (area <= 0) continue;
                    if (top > 1) break;
                    double surface = k + top;
                    int density = SuspendedFoot.atReceiver(y - surface, exposure);
                    if (!solid) {
                        double patch = (Math.min(right, 1) - Math.max(left, 0))
                                * (Math.min(south, 1) - Math.max(north, 0));
                        density = SuspendedFoot.supported(density, area, patch);
                    }
                    // Never project through an obstruction or draw the underside.
                    if (density < 3 || view.y <= surface) break;
                    append(i - anchor.getX(), surface - anchor.getY(), j - anchor.getZ(), density);
                    break;
                }
            }
        }
    }

    /// These plates have disjoint top faces. Clip one image to the
    /// actual metal at both elevations instead of repeating it on each
    /// bar, darkening the slots, or casting onto the lower floor too.
    private void deck(GallerySheet[] sheets, BlockPos anchor, double eye, double keel,
                      double exposure, boolean waterlogged) {
        for (var sheet : sheets) {
            if (waterlogged && sheet.y1() < 1) continue;
            x0 = Math.max(left, sheet.x0());
            x1 = Math.min(right, sheet.x1());
            if (x0 >= x1) continue;
            z0 = Math.max(north, sheet.z0());
            z1 = Math.min(south, sheet.z1());
            if (z0 >= z1) continue;
            double surface = cursor.getY() + sheet.y1();
            if (eye <= surface) continue;
            int density = SuspendedFoot.atReceiver(keel - surface, exposure);
            if (density < 3) continue;
            append(cursor.getX() - anchor.getX(), surface - anchor.getY(), cursor.getZ() - anchor.getZ(), density);
        }
    }

    private void append(int offsetX, double height, int offsetZ, int density) {
        // Ordinary receivers need at most four quads. Only a slotted
        // deck can exceed that budget, still in one submission.
        if (used == faces.length) faces = Arrays.copyOf(faces, used * 2);
        faces[used++] = (float) (offsetX + x0);
        faces[used++] = (float) (offsetX + x1);
        faces[used++] = (float) (offsetZ + z0);
        faces[used++] = (float) (offsetZ + z1);
        faces[used++] = (float) (height + .004);
        faces[used++] = (float) ((x0 - left) / (right - left));
        faces[used++] = (float) ((x1 - left) / (right - left));
        faces[used++] = (float) ((z0 - north) / (south - north));
        faces[used++] = (float) ((z1 - north) / (south - north));
        faces[used++] = density;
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
                // The loaded tray and the two open shoes share one
                // filtered sheet and one batch. Turn the slots with the rail.
                float x = faces[a + 5 + u], z = faces[a + 7 + v];
                sink.addVertex(pose, faces[a + u], faces[a + 4], faces[a + 2 + v])
                        .setColor(color).setUv(firstU + .5F * (turn ? z : x), turn ? x : z)
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xf000f0).setNormal(pose, 0, 1, 0);
            }
        }
    }
}
