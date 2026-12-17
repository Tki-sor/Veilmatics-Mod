package io.github.tki_sor.veilmatics.simulation;

/// One accepted transfer spans the entire belt. Only the very last receiver needs a setback:
/// a loaded belt can hand off at its joint, while a solid destination must not swallow half a plate.
public final class ConveyorMotion {
    public static final float DECK = 7F / 16F;

    public static final float CHUTE_CONTACT = 11F / 16F;

    private ConveyorMotion() {}

    /// A picker sets a load down four pixels past the seam. Leave the
    /// jaws from rest and meet the next belt at its usual speed. A hub
    /// receives the same placement but stops after another four pixels.
    public static float setDown(float phase, boolean hub) {
        float rest = 1 - phase;
        if (hub) return .25F + .25F * phase * phase * (3 - 2 * phase);
        return phase + .25F * rest * rest * rest * rest;
    }

    /// A moving direction cue, not a supply estimate. There is exactly one
    /// owner of a seam. Work in local ticks so old worlds retain sub-tick motion.
    public static float trial(long ticks, float partial, int arrival, int departure, int total) {
        int period = Math.min(12 * BeltTransfer.STANDARD_TICKS, total + 3);
        int elapsed = Math.floorMod(ticks - arrival, period);
        int length = departure - arrival;
        if (elapsed >= length) return -1;
        return (elapsed + Math.clamp(partial, 0F, 1F)) / length;
    }

    /// One exposed grease point every eight straight sections. Stagger adjacent lanes;
    /// shortening a run, reversing it, or crossing a chunk border must not move the hardware.
    public static boolean serviceBearing(int along, int lane) {
        return (along & 7) == ((lane & 1) == 0 ? 4 : 0);
    }

    /// Distance along the receiving track, with the entry seam at 0 and exit seam at 1.
    /// A sorter decides its outlet only on a successful hand-off. Until then the parcel
    /// rests at its hub. The selected branch takes it from -1/2, not out of thin air at 0.
    /// Its short push stroke blends back to ordinary belt velocity at the far seam.
    public static float position(float phase, boolean fromSorter, boolean intoSorter) {
        // Match the incoming belt at the seam, then roll to rest at the hub.
        if (!fromSorter) return intoSorter ? phase * (1F - .5F * phase) : phase;
        float left = 1F - phase;
        return intoSorter ? .5F - left * left : phase - .5F * left * left;
    }

    /// Carry a released plate from the lower die, not the next belt joint.
    /// Smooth take-off, normal belt velocity at the far seam, or rest at a hub.
    public static float discharge(float phase, boolean intoHub) {
        return phase * phase * ((intoHub ? 3F : 3.5F) - 2 * phase) - .5F;
    }

    /// Raise the leading edge to deck height before it reaches the seam.
    /// The old die's clear rails sit just above the bed, at 4.12 model pixels.
    public static final float DIE = 4.125F / 16F;

    public static float ejectLift(float position, float radius) {
        float run = Math.clamp(.5F - radius - .025F, .12F, .5F);
        float t = Math.clamp((position + .5F) / run, 0F, 1F);
        return (DECK - DIE) * t * t * (3 - 2 * t);
    }

    /// Retract only when the receiving belt has the plate's centre of mass.
    public static float ejectReturn(float position) {
        float t = Math.clamp(4 * position, 0F, 1F);
        return 1 - t * t * (3 - 2 * t);
    }

    /// The quarter circle is only π/4 blocks long. Approach it and leave it at
    /// full belt speed, giving up speed in the middle instead of lurching at
    /// either seam. Endpoints, entry tangents, arc and total travel time stay put.
    public static float turn(float progress) {
        return progress + (float) (4 / Math.PI - 1) * progress * (1 - progress) * (1 - 2 * progress);
    }

    /// Offset from the block centre towards the inlet. Run backwards to get the
    /// projection on the outlet axis. The normal distance to that joint is .5 - offset.
    public static float cornerOffset(float phase) {
        return (float)(.5 * (1 - Math.sin(phase * Math.PI / 2)));
    }

    /// A side feed stays on the rollers until its leading edge reaches
    /// the chute. Round the corner into a vertical fall; reverse the same
    /// profile at the receiving belt. Keep the belt speed at the seam.
    public static float chuteOffset(float progress) {
        if (progress <= 1 - CHUTE_CONTACT) return .5F - progress;
        if (progress >= CHUTE_CONTACT) return 0;
        float arc = CHUTE_CONTACT - progress;
        return arc * arc * (4F / 3F);
    }

    /// A quarter-turn about X swaps height with depth, never width. Put
    /// the broader face up: sprites lie down while a bearing on a shaft,
    /// a winding or a cased machine keeps its modeled foot on the carrier.
    public static boolean laidFlat(double width, double height, double depth) {
        return width > 0 && height >= 0 && depth > height;
    }

    public static final float SHOE_X = .223F;
    public static final float SHOE_Z = .156F;

    public static float terminal(float radius) {
        return 1 - Math.min(.34F, Math.max(radius, SHOE_Z) + 1F / 32F);
    }

    /// Finish the turn instead of parking diagonally across the inlet.
    /// Keep the tangent at mid-turn, then square up at rest against the stop.
    public static float squareUp(float phase) {
        float t = Math.max(0, 2 * phase - 1);
        return phase + (1 - phase) * t * t;
    }

    /// Past 45° the shoe is wider than any load and its leading lip
    /// sweeps inwards. Preserve the open curve up to the halfway point.
    public static float dockOffset(float in, float out, float halfLength) {
        float reach = Math.max(halfLength, SHOE_Z) * (1 - 2 * in) + SHOE_X * (1 - 2 * out);
        float stop = terminal(reach) - .5F;
        return coast(out, stop, Math.min(.12F, stop - cornerOffset(.5F)));
    }

    /// Ease the last fraction of a cell into an end stop. Keep the leading
    /// edge on this belt even at the outside of a bend. In particular, do
    /// not leave the penultimate frame at the seam and pull it back one tick later.
    public static float coast(float progress, float stop) {
        return coast(progress, stop, Math.min(.12F, Math.min(stop - .5F, 1F - stop)));
    }

    private static float coast(float progress, float stop, float shoulder) {
        float over = progress - (stop - shoulder);
        if (over <= 0) return progress;
        if (progress >= stop + shoulder) return stop;
        return progress - over * over / (4 * shoulder);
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
