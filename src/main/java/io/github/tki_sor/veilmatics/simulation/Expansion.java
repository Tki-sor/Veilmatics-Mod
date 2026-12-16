package io.github.tki_sor.veilmatics.simulation;

/// Each admission represents 125 mB of boiler feedwater. A batch sent
/// straight to an expansion stage retains heat that a small set either
/// loses or puts into a workshop heat bridge. These paths are exclusive.
public final class Expansion {
    public static final int RATED_W = Electrical.STEAM_W;
    public static final int STANDARD_J = Electrical.STORAGE_STEP_J;
    public static final int ADMISSIONS = Electrical.STEAM_BATCH_J / STANDARD_J;
    public static final int FEED_MB = ProcessWater.STEAM_MB / ADMISSIONS;
    public static final int EXPANDED_J = STANDARD_J * 5 / 4;
    public static final int BATCH_J = EXPANDED_J * ADMISSIONS;

    private Expansion() {}

    public static int delivered(boolean expanded) {
        return expanded ? EXPANDED_J : STANDARD_J;
    }

    public static int gauge(int reserveJ) {
        return Math.clamp(Math.ceilDiv(Math.max(0L,reserveJ)*15,EXPANDED_J),0,15);
    }

    /// No more than one delivery per demand. The turbine can coast on a
    /// partially spent stroke even if the boiler is now empty or isolated.
    public record Draw(int deliveredJ, int reserveJ, int admittedJ) {}

    public static Draw draw(int stored, int requested, int offer, boolean exact) {
        int carry = Math.clamp(stored, 0, EXPANDED_J - 1);
        if (requested<=0 || exact && requested>PowerWindow.LINE_J) return new Draw(0,carry,0);
        int request = Math.min(requested, PowerWindow.LINE_J);
        int incoming = carry < request && (offer == STANDARD_J || offer == EXPANDED_J) ? offer : 0;
        int paid = Math.min(request, carry + incoming);
        if (exact && paid != requested) return new Draw(0,carry,0);
        return new Draw(paid, carry+incoming-paid, incoming);
    }
}
