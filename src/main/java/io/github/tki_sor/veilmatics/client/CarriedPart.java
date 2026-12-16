package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.ConveyorMotion;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/// One orientation for the whole hand-off: cutout sprites face up, but a
/// modeled plate already lies in XZ. Measure the baked silhouette, not the
/// block cube. A tray whose origin is below its rim would float or disappear
/// halfway into the metal if placed by its origin alone.
final class CarriedPart {
    private CarriedPart() {}

    /// A block with a flat inventory sprite still rides face up.
    static boolean upright(Item kind, AABB box) {
        return kind == ContentRegistry.PARCEL.get() || kind instanceof BlockItem
                && box.getZsize() > .25 * Math.min(box.getXsize(), box.getYsize());
    }

    static boolean upright(Item kind, @Nullable ItemStackRenderState icon) {
        return icon != null && upright(kind, icon.getModelBoundingBox());
    }

    /// The caller has pushed a pose at the top of the support, in texels.
    static void rest(ItemStackRenderState icon, PoseStack poses, SubmitNodeCollector out,
                     int light, float span, float height) {
        bed(icon, poses, out, light, span, height, false);
    }

    /// Actual height above the rollers, so a moving shoe can stop on an
    /// embossed plate or a stack. Wrapped parcels stand on their modeled base.
    static float bed(ItemStackRenderState icon, PoseStack poses, SubmitNodeCollector out,
                     int light, float span, float height, boolean upright) {
        return fit(icon, poses, out, light, span, height, 0, true, upright);
    }

    /// The pivot sits between two gripper pads, or in the middle of a decal.
    static void hold(ItemStackRenderState icon, PoseStack poses, SubmitNodeCollector out,
                     int light, float span, float height, float tilt) {
        hold(icon, poses, out, light, span, height, tilt, false);
    }

    static void hold(ItemStackRenderState icon, PoseStack poses, SubmitNodeCollector out,
                     int light, float span, float height, float tilt, boolean upright) {
        fit(icon, poses, out, light, span, height, tilt, false, upright);
    }

    private static float fit(ItemStackRenderState icon, PoseStack poses, SubmitNodeCollector out,
                             int light, float span, float height, float tilt, boolean seated, boolean upright) {
        var box = icon.getModelBoundingBox();
        double w = box.getXsize(), h = box.getYsize(), d = box.getZsize();
        boolean flat = upright || ConveyorMotion.laidFlat(w, h, d);
        double extent = Math.max(w, flat ? d : h);
        double thickness = flat ? h : d;
        float placed = height;
        if (Double.isFinite(extent) && extent > .001 && Double.isFinite(thickness) && thickness >= 0) {
            float across = (float) Math.min(9, span / extent);
            float scaleY = (float) Math.min(across, height / Math.max(.001, thickness));
            placed = (float) (thickness * scaleY);
            if (seated) poses.translate(0, placed / 2, 0);
            if (tilt != 0 || !flat) poses.rotateDegrees(Axis.XP, flat ? tilt : tilt - 90);
            if (flat) poses.scale(across, scaleY, across);
            else poses.scale(across, across, scaleY);
            poses.translate((float) (-(box.minX + box.maxX) / 2), (float) (-(box.minY + box.maxY) / 2),
                    (float) (-(box.minZ + box.maxZ) / 2));
        } else {
            // Some component-driven models do not expose a useful box.
            if (seated) poses.translate(0, height / 2, 0);
            poses.rotateDegrees(Axis.XP, tilt - 90);
            poses.scale(span, span, height);
        }
        icon.submit(poses, out, light, OverlayTexture.NO_OVERLAY, 0);
        return placed;
    }
}
