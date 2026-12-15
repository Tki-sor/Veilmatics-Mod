package io.github.tki_sor.veilmatics.simulation;

/// One accepted transfer spans the entire belt. Only the very last receiver needs a setback:
/// a loaded belt can hand off at its joint, while a solid destination must not swallow half a plate.
public final class ConveyorMotion {
    public static final float DECK = 7F / 16F;

    private ConveyorMotion() {}

    public static float terminal(float progress, float halfWidth, boolean corner) {
        float clearance = Math.clamp(halfWidth + 1F / 32F, .06F, .30F);
        float limit = corner ? (float) (Math.acos(2 * clearance) * 2 / Math.PI) : 1 - clearance;
        return Math.min(progress, limit);
    }

    public static float rollerLift(float age, int travelTicks) {
        return Math.clamp((age - travelTicks - 2) * .25F, 0F, 1F);
    }

    public static float edge(float radius, float distance, float slope, float next) {
        return slope + (next - slope) * .5F * (1F - distance / radius);
    }

    public static float rise(float radius, float distance, float slope, float next, float tangent) {
        float extent = radius / (float) Math.sqrt(1 + tangent * tangent);
        float inner = (tangent - slope) * extent;
        float contact = Math.min(distance, extent);
        float outer = (next - tangent) * extent + (slope - next) * contact;
        float centre = (slope - tangent) * contact;
        return Math.max(centre, Math.max(inner, outer));
    }
}
