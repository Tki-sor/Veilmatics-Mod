package io.github.tki_sor.veilmatics.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

/// Share the world camera's final view with inspection marks; the matrix has rotation but no translation.
public final class PlantProjection {
    public record Point(int x, int y, double distance) {}

    private final int width;
    private final int height;
    private final Matrix4f clip;
    private final Vec3 eye;
    private final Vector4f vector = new Vector4f();

    PlantProjection(int width, int height, Vec3 eye, Matrix4f clip) {
        this.width = width;
        this.height = height;
        this.eye = eye;
        this.clip = clip;
    }

    public static @Nullable PlantProjection current(GuiGraphicsExtractor g) {
        var minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.gui.hud.isHidden() || minecraft.gui.screen() != null
                || g.guiWidth() < 1 || g.guiHeight() < 1) return null;
        var camera = minecraft.gameRenderer.mainCamera();
        if (!camera.isInitialized()) return null;
        return new PlantProjection(g.guiWidth(), g.guiHeight(), camera.position(),
                camera.getViewRotationProjectionMatrix(new Matrix4f()));
    }

    public Vec3 eye() { return eye; }

    FactorySpace.@Nullable Rect footprint(BlockPos a, BlockPos b) {
        int left = Integer.MAX_VALUE, top = Integer.MAX_VALUE, right = Integer.MIN_VALUE, bottom = Integer.MIN_VALUE;
        for (int i=0; i<8; i++) {
            var p = project((i&1) == 0 ? Math.min(a.getX(),b.getX()) : Math.max(a.getX(),b.getX())+1,
                    (i&2) == 0 ? Math.min(a.getY(),b.getY()) : Math.max(a.getY(),b.getY())+1,
                    (i&4) == 0 ? Math.min(a.getZ(),b.getZ()) : Math.max(a.getZ(),b.getZ())+1);
            if (p == null) continue;
            left = Math.min(left,p.x()); right = Math.max(right,p.x());
            top = Math.min(top,p.y()); bottom = Math.max(bottom,p.y());
        }
        return left <= right ? new FactorySpace.Rect(left, top, right - left + 1, bottom - top + 1) : null;
    }

    public @Nullable Point project(Vec3 at) {
        return project(at.x, at.y, at.z);
    }

    public @Nullable Point project(double x, double y, double z) {
        double dx = x - eye.x, dy = y - eye.y, dz = z - eye.z;
        clip.transform(vector.set((float) dx, (float) dy, (float) dz, 1));
        if (!vector.isFinite() || vector.w <= .01F) return null;
        float sx = (1 + vector.x / vector.w) * width * .5F;
        float sy = (1 - vector.y / vector.w) * height * .5F;
        if (sx < -32 || sx > width + 32 || sy < -32 || sy > height + 32) return null;
        return new Point(Math.round(sx), Math.round(sy), Math.sqrt(dx * dx + dy * dy + dz * dz));
    }
}
