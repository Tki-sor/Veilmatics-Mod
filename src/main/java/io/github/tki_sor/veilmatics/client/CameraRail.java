package io.github.tki_sor.veilmatics.client;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/// A shot is anchored at the point of interest, not the camera position.
/// Project in front of that point, swing along the shorter arc, and only
/// then move the camera back. This avoids cutting through the subject.
public final class CameraRail {
    static final long MODE = 264_000_000L;
    static final long PLAN = 228_000_000L;
    static final long WHEEL = 136_000_000L;
    private static final long RELEASE = 168_000_000L;

    public record Shot(Vec3 target, float radius, float yaw, float pitch, float fov) {}

    private Shot source;
    private long launched, duration;
    private float weight = 1F;
    private double requestedYaw = Double.NaN;
    private long clearSince;
    private float limit = Float.POSITIVE_INFINITY;
    private float radius;

    boolean moving() { return source != null; }
    float radius() { return radius; }

    void reset() {
        source = null;
        radius = 0;
        weight = 1F;
        limit = Float.POSITIVE_INFINITY;
    }

    void from(Shot start, long now, long time) {
        source = start;
        launched = now;
        duration = time;
        weight = 0;
        requestedYaw = Double.NaN;
        // The measured starting radius already includes any wall contact.
        limit = Float.POSITIVE_INFINITY;
    }

    void drag(float turn, float tilt) {
        if (source == null) return;
        source = new Shot(source.target, source.radius, source.yaw + turn,
                Math.clamp(source.pitch + tilt, -90F, 90F), source.fov);
        requestedYaw += turn;
    }

    /// One clock sample for projection, alignment and picking, even on pause.
    void sample(long now, boolean reduce) {
        if (source == null) return;
        float phase = Math.clamp((now - launched) / (float) duration, 0F, 1F);
        if (phase >= 1F || reduce) {
            source = null;
            weight = 1F;
        } else {
            weight = phase * phase * (3 - 2 * phase);
        }
    }

    float fov(float end) { return source == null ? end : Mth.lerp(weight, source.fov, end); }

    Shot align(Vec3 target, float distance, float yaw, float pitch, float fov) {
        if (source == null) return new Shot(target, distance, yaw, pitch, fov);
        // Keep consecutive targets on the same sheet of the angle circle.
        // A moving player on the opposite bearing must not flip us by 360°.
        if (!Double.isFinite(requestedYaw)) requestedYaw = source.yaw;
        requestedYaw += Mth.wrapDegrees(yaw - requestedYaw);
        return new Shot(source.target.lerp(target, weight), Mth.lerp(weight, source.radius, distance),
                Mth.lerp(weight, source.yaw, (float) requestedYaw), Mth.lerp(weight, source.pitch, pitch), fov);
    }

    /// A new obstruction always wins this frame. Only the release is eased;
    /// it must not change the requested zoom or overshoot a second obstacle.
    float constrain(float desired, float available, long now, boolean reduce) {
        float maximum = Math.clamp(available, 0F, desired);
        if (reduce) {
            limit = Float.POSITIVE_INFINITY;
            return radius = maximum;
        }
        if (limit < Float.POSITIVE_INFINITY) {
            float u = Math.clamp((now - clearSince) / (float) RELEASE, 0F, 1F);
            float open = Mth.lerp(u * u * (3 - 2 * u), limit, desired);
            if (desired > limit && maximum > open && u < 1F) return radius = open;
        }
        if (maximum < desired) {
            limit = maximum;
            clearSince = now;
        } else {
            limit = Float.POSITIVE_INFINITY;
        }
        return radius = maximum;
    }

    /// The plan pivot lies on the construction plane. Vanilla checks a
    /// ±0.1 block cube about it, so the four lower corners would start
    /// inside the workshop floor on the very first frame back. Pull only
    /// the pivot along the current view ray, keeping the eye and projection
    /// exactly where they were. No wall or roof test is skipped on release.
    static float leavingPlane(float boom, double forwardY) {
        if (forwardY >= -.25) return boom; // interrupted near eye level
        return (float) Math.max(0, boom + .125 / forwardY);
    }

    static double zoom(double start, double end, long elapsed) {
        double left = 1 - Math.clamp((double) elapsed / WHEEL, 0, 1);
        return end + (start - end) * left * left * left;
    }
}
