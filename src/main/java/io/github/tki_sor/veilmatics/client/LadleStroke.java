package io.github.tki_sor.veilmatics.client;

/// The moving cup is centred on its two trunnions. A free surface stays
/// horizontal as the bowl tips, clipping first at the back, then at the lip.
public record LadleStroke(float angle, float nearY, float farY, float farZ, float stream) {
    static final float EDGE = 2.15f;
    static final float LIP = .2f;
    static final float MOUTH = 4.05f;
    static final float PIVOT = 12.25f;
    static final LadleStroke PARKED = new LadleStroke(0,-1,-1,-EDGE,0);

    float halfWidth() { return stream*.76f; }

    private static float ramp(float time, float start, float end) {
        float p = Math.clamp((time-start)/(end-start),0,1);
        return p*p*(3-2*p);
    }

    public static LadleStroke at(float phase) {
        if (phase <= 0 || phase >= 1) return PARKED;
        float angle = .13f*ramp(phase,0,.16f) - .91f*ramp(phase,.16f,.56f) + .78f*ramp(phase,.68f,1);
        if (phase >= .75f) return new LadleStroke(angle,-1,-1,-EDGE,0);
        float slope = (float) Math.tan(angle);
        float head = -1 + ramp(phase,0,.12f)*(.9f-EDGE*slope);
        float stream = ramp(head,LIP,.55f)*(1-ramp(phase,.54f,.68f));
        if (stream < .01f) stream = 0;
        float crest = Math.min(LIP,head) + .125f*stream;
        float front = -1 + (1+crest)*(1-ramp(phase,.68f,.75f));
        float z = slope < 0 ? Math.min(EDGE,(-1-front)/slope-EDGE) : EDGE;
        return new LadleStroke(angle,front,front+(z+EDGE)*slope,z,stream);
    }
}
