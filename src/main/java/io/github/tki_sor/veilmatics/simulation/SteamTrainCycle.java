package io.github.tki_sor.veilmatics.simulation;

import java.util.List;

/// One actual admission expands through an ordered train. Only the fraction
/// extracted by the stages becomes shaft work. Condensing part of the paid
/// exhaust changes the backpressure, never creates new steam or enthalpy.
public final class SteamTrainCycle {
    public enum Blade { IMPULSE, EXPANSION }
    public static final int MAX_STAGES=16;
    public record ExpansionResult(int electricityJ, int exhaustJ) {}
    private SteamTrainCycle(){}

    public static ExpansionResult expand(List<Blade> blades, int admissionJ, int condensedMb) {
        return expand(blades,0,admissionJ,condensedMb);
    }

    public static ExpansionResult expand(List<Blade> blades, int fixedVanes, int admissionJ, int condensedMb) {
        int initial=Math.clamp(admissionJ,0,Expansion.EXPANDED_J);
        int residual=initial;
        boolean guided=false;
        int cold=Math.clamp(condensedMb,0,Expansion.FEED_MB);
        for (int i=0;i<blades.size();i++) {
            var blade=blades.get(i);
            int perMille=blade==Blade.IMPULSE
                ? (residual*2>=initial ? 356 : 124)
                : (guided ? 395 : 175);
            // A wet discharge can actually reduce downstream pressure;
            // a blocked radiator or empty steam jacket gives no free gain.
            if (blade==Blade.EXPANSION) {
                perMille += 105*cold/Expansion.FEED_MB;
                // Matching fixed vanes redirect the exhaust onto the rear
                // faces of the rotor. An unmatched half cannot guide flow.
                if ((fixedVanes&(1<<i))!=0)perMille+=93;
            }
            int recovered=residual*perMille/1000;
            residual-=recovered;
            guided |= blade==Blade.IMPULSE;
        }
        return new ExpansionResult(initial-residual, residual);
    }

    /// Each real shaft stage accepts a rated flow; staging also shapes the
    /// usable power. The common electrical output cannot exceed the cable.
    public static int installedW(List<Blade> blades) { return installedW(blades,0); }
    public static int installedW(List<Blade> blades,int fixedVanes) {
        return Math.min(Electrical.CABLE_W, expand(blades,fixedVanes,Expansion.EXPANDED_J,0).electricityJ()*2);
    }
    /// More steel alone cannot move the field or widen the steam path.
    /// Added windings share the final terminal head. Each outside cable keeps its own limit; the shaft charges once.
    public static int shaftRating(int flowStages,int fields) {
        return Math.min(Math.clamp(flowStages,0,MAX_STAGES),Math.clamp(fields,0,MAX_STAGES+1))*Expansion.RATED_W;
    }
}
