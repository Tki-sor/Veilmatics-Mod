package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.level.Level;

/// The process key is a sample pinned on the stationary right-hand cheek.
/// Scale the baked bounds, rather than the inventory sprite: one model can
/// represent an ingot, a three-dimensional barrel or a thin plate.
final class LandingTicket {
    private final ItemStackRenderState sample = new ItemStackRenderState();
    private float yaw, size;
    private double x, y, z;
    private boolean turn;

    void clear() {
        sample.clear();
        size = 0;
    }

    void extract(Item item, ItemModelResolver resolver, Level level, Direction side) {
        resolver.updateForTopItem(sample, item.getDefaultInstance(), ItemDisplayContext.FIXED, level, null, 0);
        if (sample.isEmpty()) return;
        var bounds = sample.getModelBoundingBox();
        double dx = bounds.maxX - bounds.minX;
        double dy = bounds.maxY - bounds.minY;
        double dz = bounds.maxZ - bounds.minZ;
        double span = Math.max(dx, Math.max(dy, dz));
        if (!Double.isFinite(span) || !(span > 0.0001)) return;
        size = (float) (1 / span);
        x = -.5 * (bounds.minX + bounds.maxX);
        z = -.5 * (bounds.minZ + bounds.maxZ);
        y = -.5 * (bounds.minY + bounds.maxY);
        turn = dz <= dy;
        // The face resting on the enamel always clears it by 1/64 of a texel.
        if (turn) z = -bounds.maxZ;
        else y = -bounds.minY;
        yaw = -side.toYRot();
    }

    void draw(PoseStack poses, SubmitNodeCollector out, int light) {
        if (size <= 0) return;
        poses.pushPose();
        poses.translate(.5F, 11.265625F / 16F, .5F);
        poses.rotateDegrees(Axis.YP, yaw);
        poses.translate(-5.75F / 16F, 0, 4.5F / 16F);
        drawAt(poses, out, light, 0, 0, 0, 3.5F / 16F);
        poses.popPose();
    }

    void drawAt(PoseStack poses, SubmitNodeCollector out, int light, float px, float py, float pz, float width) {
        if (size <= 0) return;
        poses.pushPose();
        poses.translate(px, py, pz);
        if (turn) poses.rotateDegrees(Axis.XP, 90F);
        float scale = size * width;
        poses.scale(scale, scale, scale);
        poses.translate(x, y, z);
        sample.submit(poses, out, light, OverlayTexture.NO_OVERLAY, 0);
        poses.popPose();
    }
}
