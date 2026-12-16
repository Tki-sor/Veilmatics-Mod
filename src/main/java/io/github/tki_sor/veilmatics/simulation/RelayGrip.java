package io.github.tki_sor.veilmatics.simulation;

/// Single-owner hand-off between the counter-running relay decks and the
/// winches above. X/Z are local offsets from the centre of the receiver,
/// Y is measured up from the foot of the table, all in model pixels.
public record RelayGrip(float footX, float footZ, float base, float x, float z, float y,
                        float width, float yaw, float saddle) {
    public static final float OFFSET = 2.96F;
    public static final float WIDTH = 4.72F;
    public static final float HEAD = 4.12F;
    public static final float CROSS = 11.32F;
    private static final float TOP = 16 + CableFeed.PLATFORM;

    private static float east(int lane) { return lane == 2 ? 1 : lane == 4 ? -1 : 0; }
    private static float south(int lane) { return lane == 3 ? 1 : lane == 1 ? -1 : 0; }

    /// Lane numbers run clockwise from forward. The trolley faces local -Z.
    public static RelayGrip lower(int lane, float t) {
        return slide(-OFFSET, 0, 6.49F, east(lane)*GondolaRig.LANE, south(lane)*GondolaRig.LANE, 0, t);
    }

    /// The station faces local +Z, opposite the convention on the bed.
    public static RelayGrip lift(int lane, boolean alternate, float t) {
        float yaw = lane == 4 ? 180 : 180 - 90*lane;
        return slide(-east(lane)*OFFSET, -south(lane)*OFFSET, 4.77F,
                alternate ? -GondolaRig.LANE : GondolaRig.LANE, 0, yaw, 1-t);
    }

    private static RelayGrip slide(float a, float b, float base, float x, float z, float yaw, float t) {
        // Cross above a second, fully occupied trolley but below the split
        // loading floor. The final descent fits between the copper lips.
        float high = Math.clamp((.36F-t)/.235F, 0, 1);
        float across = Math.clamp((t-.36F)/.32F, 0, 1);
        float seat = Math.clamp((t-.68F)/.32F, 0, 1);
        float height = CROSS + (TOP-CROSS)*high + (base-CROSS)*seat;
        return new RelayGrip(a, b, base, x+(a-x)*across, z+(b-z)*across, height,
                CableFeed.OPENING + (WIDTH-CableFeed.OPENING)*seat, yaw, Math.clamp(1-t/.125F, 0, 1));
    }
}
