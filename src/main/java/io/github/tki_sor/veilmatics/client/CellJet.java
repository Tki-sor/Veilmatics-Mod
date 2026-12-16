package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.simulation.CellMotion;

/// The last 12 ticks of an actual transfer at this nozzle. Its coarse dose
/// controls the *shape* of the impact, never the amount shown in the bath.
/// A short pulse falls as drops. A heavy one forms a neck, then pinches off.
record CellJet(int drops, float radius, float ripple) {
    private static final CellJet[] DOSES = {
            new CellJet(1, .105f, .51f), new CellJet(2, .123f, .59f),
            new CellJet(3, .144f, .64f), new CellJet(0, .175f, .71f),
            new CellJet(0, .210f, .78f), new CellJet(0, .258f, .86f),
            new CellJet(0, .301f, .93f), new CellJet(0, .360f, 1.0f)
    };

    static CellJet dose(int band) {
        if (band < 0 || band >= DOSES.length) throw new IllegalArgumentException("Missing inlet event");
        return DOSES[band];
    }

    /// Normalized distance from the nozzle. A submerged spout skips the fall entirely.
    float leading(float age, int drop) {
        if (drops == 0) return CellMotion.eased(age, 0f, .26f);
        float t = Math.clamp((age - .136f * drop) / .42f, 0f, 1f);
        return t * t;
    }

    float trailing(float age) {
        return CellMotion.eased(age, .47f, .86f);
    }

    float impact(float age, boolean submerged) {
        float delay = submerged ? 0 : drops == 0 ? .26f : .42f;
        return Math.clamp((age - delay) / (1 - delay), 0f, 1f);
    }
}
