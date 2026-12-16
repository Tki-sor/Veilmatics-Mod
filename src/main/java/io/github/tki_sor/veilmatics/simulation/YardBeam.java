package io.github.tki_sor.veilmatics.simulation;

/// Each of the first three lamp banks is an independent 40 W lighting load.
/// Only a full fourth bank hands off the pilot beam. No light blocks are
/// written between the shade and the far reflector.
public final class YardBeam {
    public static final int REACH = 10;
    public static final int BANK_J = 20;
    public static final int LOCAL = 3;
    public static final int LINK = LOCAL + 1;
    public static final int DUSK = 0;
    public static final int ALWAYS = 1;
    public static final int CONTACT = 2;

    private YardBeam() {}

    public static boolean switched(int mode, boolean dark, boolean contact) {
        return switch (mode) {
            case DUSK -> dark && !contact;
            case ALWAYS -> !contact;
            case CONTACT -> contact;
            default -> false;
        };
    }

    public static int demand(boolean paired) { return BANK_J * (paired ? LINK : LOCAL); }

    public static int stage(int paidJ) { return Math.clamp(paidJ / BANK_J, 0, LINK); }

    public static int brightness(int stage) {
        return switch (stage) { case 1 -> 8; case 2 -> 12; case LOCAL, LINK -> 15; default -> 0; };
    }
}
