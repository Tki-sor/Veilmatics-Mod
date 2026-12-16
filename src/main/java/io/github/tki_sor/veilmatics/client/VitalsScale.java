package io.github.tki_sor.veilmatics.client;

/// Integer coordinates in GUI pixels. The two meters bracket the level badge
/// inside the original nine-slot footprint, even at an odd viewport width.
final class VitalsScale {
    static final int HALF = 91;
    static final int GAUGE = 81;
    static final int BADGE = (HALF - GAUGE) * 2;
    static final int STEP = 10;
    static final int ICON = 11;

    private VitalsScale() {}

    /// Keep a visible last sliver and don't paint a full track until the actual limit.
    static int fill(int length, double amount, double capacity) {
        if (length <= 0 || !(amount > 0) || !(capacity > 0)) return 0;
        if (amount >= capacity) return length;
        return Math.clamp(Math.round(length * amount / capacity), 1, Math.max(1, length - 1));
    }

    static int readoutWidth(int actual) {
        // Reserve a minimum usable range for a boosted player with bonus HP.
        return Math.clamp(actual, 30, 47);
    }

    static int trackWidth(int readout) {
        return GAUGE - ICON - readout - 6;
    }

    /// Keep the last line of passive chat above the gauges or route rail.
    /// Never displace a narrow chat docked entirely to the left of the HUD.
    static int chatLift(int width, int chatWidth, boolean rail, int statusHeight, double chatScale) {
        if (chatWidth + 10 <= width / 2 - HALF - (rail ? 27 : 0)) return 0;
        int bottom = rail ? 31 + Math.max(59, statusHeight) : 51;
        // NeoForge applies the custom offset divided by the player's chat scale.
        return (int) Math.ceil((bottom - 40) * Math.clamp(chatScale, 0, 1));
    }

    static boolean warning(float value, float capacity) {
        return capacity > 0 && value <= capacity * 0.3F;
    }
}
