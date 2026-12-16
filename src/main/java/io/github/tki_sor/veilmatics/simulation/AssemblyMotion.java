package io.github.tki_sor.veilmatics.simulation;

/// Timing of the two articulated handlers on the arcane assembly table. A mill using
/// a charged cell advances a separate clutch; never reinterpret a suspended electric
/// balance as that clutch or show another delivery while the receiver is blocked.
public final class AssemblyMotion {
    public static final float SHOULDER_X = 3, SHOULDER_Z = 12.5f, LINK = 4.25f;

    private AssemblyMotion() {}

    public static float phase(boolean active, boolean boosted, int storedJ, int cellTicks, long age, float partial) {
        if (cellTicks > 0) return CellMotion.phase(active, Electrical.WORKSHOP_TICKS,
                (float) cellTicks / Electrical.WORKSHOP_TICKS, age, partial);
        return CellMotion.electric(active, boosted, storedJ, Electrical.ASSEMBLY_J, age, partial);
    }

    /// Hold the last paid stroke at a brownout or a jammed return.
    public static float parked(boolean boosted, int storedJ, int cellTicks) {
        if (cellTicks > 0) return cellTicks / (float) Electrical.WORKSHOP_TICKS;
        return CellMotion.parked(boosted, storedJ, Electrical.ASSEMBLY_J);
    }

    public static boolean ejecting(boolean active, int storedJ, int cellTicks) {
        return active && (cellTicks > 0 ? cellTicks >= Electrical.WORKSHOP_TICKS : storedJ == 0);
    }

    public static float joint(float t) {
        return CellMotion.eased(t, .36f, .49f) - CellMotion.eased(t, .56f, .72f);
    }

    public static float discharge(float t) { return CellMotion.eased(t, .75f, .975f); }

    /// The return socket is on its own track. Even if both ports share a
    /// face, the empty cell trails the chip cassette rather than crossing it.
    public record Carrier(float x, float y, float z, float span) {}

    public static Carrier carrier(CellMotion.Port port, float p, boolean returning) {
        float advance = returning ? CellMotion.eased(p, .86f, .99f) : discharge(p);
        float x = returning ? 10.31f : 8;
        float z = returning ? 9.12f : 6.26f;
        float y = 5.66f;
        if (port.y != 0) y += (port.y > 0 ? 9.38f : -5) * advance;
        else if (port.z > 0) y += 2.92f * CellMotion.eased(advance, 0, returning ? .16f : .29f);
        else if (port.x != 0) y += .56f * CellMotion.eased(advance, .2f, .65f);
        else y += .22f * CellMotion.eased(advance, 0, .5f);
        if (port.x != 0) x += ((port.x > 0 ? 15 : 1) - x) * advance;
        if (port.z != 0) z += ((port.z > 0 ? 15 : 1) - z) * advance;
        return new Carrier(x, y, z, returning ? 1.28f : 3.14f - 1.36f * advance);
    }

    public static final float FINGER = .595f;
    public record Arm(float anchorX, float elbowX, float elbowZ, float jawX, float jawY, float jawZ) {
        /// Lowest point of the fingers. The right tool seats a component on
        /// the measured workpiece, not on a nominal-height invisible plane.
        public float contact(float surface) {
            float pinch = Math.clamp((8.32f - jawY) / 1.68f, 0f, 1f);
            return jawY - FINGER + pinch * (surface - 6.045f);
        }
    }

    private static final Arm[] HOME = {solve(false, 0), solve(true, 0)};
    private static final Arm[] SEATED = {solve(false, .45f), solve(true, .45f)};

    /// Leave the insert on the die as the right arm lets go.
    public static Arm placement(Arm right, float phase) {
        return phase < .5f ? right : SEATED[1];
    }

    /// Equal-length links. Solve for the outward elbow so the table remains open
    /// from above. The right head lags the tray clamp by one small placement beat.
    public static Arm arm(boolean right, float t) {
        float phase = t - (right ? .055f : 0);
        if (phase <= .07f || phase >= .77f) return HOME[right ? 1 : 0];
        if (phase >= .41f && phase <= .52f) return SEATED[right ? 1 : 0];
        return solve(right, phase);
    }

    private static Arm solve(boolean right, float phase) {
        float approach = CellMotion.eased(phase, .07f, .35f) - CellMotion.eased(phase, .55f, .77f);
        float pinch = CellMotion.eased(phase, .29f, .41f) - CellMotion.eased(phase, .52f, .65f);
        float x = 3.63f + 3.39f * approach;
        float z = 4.73f + 1.53f * approach;
        float dx = x - SHOULDER_X, dz = z - SHOULDER_Z;
        float k = (float) Math.sqrt(Math.max(0, LINK * LINK / (dx * dx + dz * dz) - .25f));
        float ex = SHOULDER_X + dx * .5f + k * dz;
        float ez = SHOULDER_Z + dz * .5f - k * dx;
        return new Arm(right ? 16 - SHOULDER_X : SHOULDER_X, right ? 16 - ex : ex, ez,
                right ? 16 - x : x, 8.32f - 1.68f * pinch, z);
    }
}
