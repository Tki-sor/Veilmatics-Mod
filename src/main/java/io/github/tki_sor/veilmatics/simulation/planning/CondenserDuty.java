package io.github.tki_sor.veilmatics.simulation.planning;

import static io.github.tki_sor.veilmatics.simulation.CondensingJacket.*;
import static io.github.tki_sor.veilmatics.simulation.Electrical.*;
import static io.github.tki_sor.veilmatics.simulation.ProcessWater.RESERVE_MB;

import io.github.tki_sor.veilmatics.simulation.CondensingJacket;

/// Direct contact with one boiler leaves at most five faces exposed.
/// A full, cold tank and a hot one have the same rating, but not the same start.
public record CondenserDuty(int waterMb, int openFaces, int heatJ, int finFaces, int ducts) {
    public static final int BURN_TICKS = Math.ceilDiv(STEAM_BATCH_J * TICKS_PER_SECOND, STEAM_W);
    public CondenserDuty {
        if (waterMb < 0 || waterMb > RESERVE_MB || openFaces < 0 || openFaces > 5
                || heatJ < 0 || heatJ > MAX_HEAT_J || finFaces < 0 || finFaces > 5 - openFaces
                || ducts < 0 || ducts > finFaces * MAX_FINS * 2)
            throw new IllegalArgumentException("Invalid cooler state");
    }

    public CondenserDuty(int waterMb, int openFaces, int heatJ) { this(waterMb, openFaces, heatJ, 0, 0); }
    public CondenserDuty(int waterMb, int openFaces) { this(waterMb, openFaces, 0); }

    public CondensingJacket atStart() { return new CondensingJacket(waterMb, heatJ, openFaces, ducts); }
    public CondensingJacket planned() { return new CondensingJacket(waterMb, 0, openFaces, ducts); }
    public CondenserDuty adjust(int faces, int water) {
        return new CondenserDuty(Math.clamp(waterMb + water, 0, RESERVE_MB),
                Math.clamp(openFaces + faces, 0, 5 - finFaces), heatJ, finFaces, ducts);
    }

    public record Reading(CondensingJacket jacket, boolean generating) {}

    /// Jump directly to the next ignition or the end of the observation.
    /// No new object per simulated tick; drawing remains cheap at full load.
    public Reading at(int elapsed) {
        var state = atStart();
        while (true) {
            int wait = state.waitTicks();
            if (wait < 0 || elapsed < wait) return new Reading(charged(state.afterTicks(elapsed)), false);
            int heat = state.afterTicks(wait) + HEAT_PER_BATCH_J;
            elapsed -= wait;
            var full = charged(heat);
            if (elapsed < BURN_TICKS) return new Reading(charged(full.afterTicks(elapsed)), true);
            state = charged(full.afterTicks(BURN_TICKS));
            elapsed -= BURN_TICKS;
        }
    }

    private CondensingJacket charged(int heat) { return new CondensingJacket(waterMb, heat, openFaces, ducts); }
    public int continuousW() { return planned().continuousW(); }

    /// Returns -1 if the boiler can run at nameplate indefinitely.
    public int firstStopTicks() {
        var jacket = atStart();
        if (!jacket.canAccept()) return 0;
        int net = HEAT_PER_BATCH_J - jacket.rejectionW() * BURN_TICKS / TICKS_PER_SECOND;
        if (net <= 0) return -1;
        int reserve = jacket.capacityJ() - heatJ - HEAT_PER_BATCH_J;
        return (1 + reserve / net) * BURN_TICKS;
    }

    public int waitTicks() {
        int stop = firstStopTicks();
        if (stop < 0) return 0;
        var jacket = atStart();
        int retained = heatJ + stop / BURN_TICKS * HEAT_PER_BATCH_J - stop * jacket.rejectionW() / TICKS_PER_SECOND;
        return new CondensingJacket(waterMb, retained, openFaces, ducts).waitTicks();
    }
}
