package io.github.tki_sor.veilmatics.simulation;

/// One already paid ram movement. The position curve used for the real
/// obstruction check and its model must stay identical.
public final class PressRamTravel {
    public static final int TICKS = PowerWindow.TICKS;
    private static final float CONTACT=.48f, LIFT=.73f;
    private PressRamTravel() {}

    public static float work(int from, int target, float elapsed) {
        return from + (target - from) * Math.clamp(elapsed / TICKS, 0, 1);
    }

    public static float height(int span,float cursor) {
        float at=Math.clamp(cursor,0,1);
        float down=at<CONTACT?at/CONTACT:at<LIFT?1:(1-at)/(1-LIFT);
        return span-.25f-(span-.75f)*down*down*(3-2*down);
    }

    public static float bottom(int span,float from,float to) {
        return from<=LIFT&&to>=CONTACT?.5f:Math.min(height(span,from),height(span,to));
    }
}
