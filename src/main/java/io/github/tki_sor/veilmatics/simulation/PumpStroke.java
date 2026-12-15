package io.github.tki_sor.veilmatics.simulation;

/// The pump never charges for more than its consumers can accept.
public record PumpStroke(int waterMb, int joules, int ticks) {
    public static PumpStroke into(int roomMb) {
        int water = Math.clamp(roomMb, 0, ProcessWater.PUMP_MB);
        int energy = water * Electrical.PUMP_J_PER_MB;
        int step = Electrical.PUMP_J * PowerWindow.TICKS / ProcessWater.PUMP_TICKS;
        return new PumpStroke(water, energy, Math.ceilDiv(energy, step) * PowerWindow.TICKS);
    }
    public int lifted(int availableJ) {
        return Math.min(waterMb, Math.max(0, availableJ) / Electrical.PUMP_J_PER_MB);
    }
}
