package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.function.Consumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.phys.AABB;
import org.joml.Vector3fc;

/// On generated items the front quad includes all the transparent paper.
/// Only the extruded edges follow the actual cutout. Fit those once when
/// the icon enters the deck cache; never read textures back from the GPU.
final class DeckCutout extends ItemStackRenderState {
    private float zoom = 1, offsetX, offsetY;
    private boolean stamped;

    boolean stamped() { return stamped; }

    void fit() {
        var box = getModelBoundingBox();
        double page = box.getXsize();
        if (!(page > .001) || Math.abs(box.getYsize() - page) > .001 * page
                || Math.abs(16 * box.getZsize() - page) > .03 * page) return;
        var rim = new Rim(box);
        visitExtents(rim);
        if (rim.corners != 8 || !rim.singleLayer) return;
        double ink = Math.max(rim.right - rim.left, rim.top - rim.bottom);
        if (!(ink > 0)) return;
        stamped = true;
        zoom = (float) Math.clamp(13 * page / (16 * ink), 1, 1.75);
        if (zoom == 1) return;
        offsetX = (float) ((box.minX + box.maxX - zoom * (rim.left + rim.right)) * .5);
        offsetY = (float) ((box.minY + box.maxY - zoom * (rim.bottom + rim.top)) * .5);
    }

    /// Scale only the two axes of the sheet. The roller gap, jaw height and
    /// belt setback still see the original thickness and reserved envelope.
    @Override public void submit(PoseStack poses, SubmitNodeCollector out, int light, int overlay, int outline) {
        if (zoom == 1) {
            super.submit(poses, out, light, overlay, outline);
            return;
        }
        poses.pushPose();
        poses.translate(offsetX, offsetY, 0);
        poses.scale(zoom, zoom, 1);
        super.submit(poses, out, light, overlay, outline);
        poses.popPose();
    }

    private static final class Rim implements Consumer<Vector3fc> {
        private final AABB box;
        private final double epsilon;
        private double left, right, bottom, top;
        private int corners;
        private boolean singleLayer = true;

        Rim(AABB box) {
            this.box = box;
            epsilon = box.getXsize() * .0001;
            left = box.maxX;
            right = box.minX;
            top = box.minY;
            bottom = box.maxY;
        }

        @Override public void accept(Vector3fc v) {
            boolean x = v.x() <= box.minX + epsilon || v.x() >= box.maxX - epsilon;
            boolean y = v.y() <= box.minY + epsilon || v.y() >= box.maxY - epsilon;
            // A generated sheet has two slightly inset faces. Its walls
            // occupy the two outer planes. Leave custom solids untouched.
            if (v.z() > box.minZ + epsilon && v.z() < box.maxZ - epsilon) {
                if (x && y) ++corners;
                else singleLayer = false;
                return;
            }
            left = Math.min(left, v.x());
            right = Math.max(right, v.x());
            bottom = Math.min(bottom, v.y());
            top = Math.max(top, v.y());
        }
    }
}
