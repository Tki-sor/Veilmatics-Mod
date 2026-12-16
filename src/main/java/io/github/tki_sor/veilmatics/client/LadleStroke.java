package io.github.tki_sor.veilmatics.client;

/// The moving cup is centred on its two trunnions. A free surface stays
/// horizontal as the bowl tips, clipping first at the back, then at the lip.
public record LadleStroke(float angle, float nearY, float farY, float farZ, float stream) {
    static final float EDGE = 2.15f;
    static final float PIVOT = 12.25f;
    static final LadleStroke PARKED = new LadleStroke(0,-1,-1,-EDGE,0);

    private static float ramp(float time, float start, float end) {
        float p = Math.clamp((time-start)/(end-start),0,1);
        return p*p*(3-2*p);
    }

    public static LadleStroke at(float phase) {
        if (phase <= 0 || phase >= 1) return PARKED;
        float angle = .13f*ramp(phase,0,.16f) - .91f*ramp(phase,.16f,.56f) + .78f*ramp(phase,.68f,1);
        float stream = ramp(phase,.295f,.425f) - ramp(phase,.57f,.74f);
        float filled = ramp(phase,0,.12f) - ramp(phase,.39f,.665f);
        if (filled <= 0) return new LadleStroke(angle,-1,-1,-EDGE,stream);
        float slope = (float) Math.tan(angle);
        float front = -1+1.18f*filled;
        float z = slope < 0 ? Math.min(EDGE,(-1-front)/slope-EDGE) : EDGE;
        return new LadleStroke(angle,front,front+(z+EDGE)*slope,z,stream);
    }
}
