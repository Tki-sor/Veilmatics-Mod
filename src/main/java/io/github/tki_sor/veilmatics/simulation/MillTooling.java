package io.github.tki_sor.veilmatics.simulation;

/// Local, manufactured tooling. Roll dimensions are in model pixels; winding
/// dimensions are in blocks. Conveyor length never contributes to either fit.
public final class MillTooling {
    private MillTooling() {}
    public static final float WORK_R=1.28F, BACKUP_R=2.13F, WORK_HALF_WIDTH=5.12F,
            BACKUP_HALF_WIDTH=5.34F, YOKE_LIFT=2.25F;
    // Frame coordinates use the bottom of the actual head cell as datum;
    // the feet extend into the occupied conveyor-bed cell below.
    public static final float PASSLINE=16*ConveyorMotion.DECK-16+.045F, WINDOW_BOTTOM=-15.9F,
            WINDOW_TOP=5.04F, WINDOW_HALF_DEPTH=(10.63F-5.37F)*.5F;
    public static final double CORE_R=.164, COURSE_RISE=.047, WIRE_CREST=.005;
    public static final double START=-.184, END=.156, STOP_INSET=.047, SHORT_BY=2/16d,
            MAX_COIL_RADIUS=CORE_R+COURSE_RISE+WIRE_CREST+.0075, PUSH=.245, OUTER_TRAVEL=.252;
    // Both exposed chocks seat in the side cheeks. Raising the upper
    // bearing cassette separates its backup roll from the upper work roll.
    public static boolean fitsRolls(boolean lifted, boolean finish) {
        float open=finish?1.37F:2.45F, closed=finish?.78F:.62F;
        float workCenter=PASSLINE+open+WORK_R;
        float upperSupport=workCenter+WORK_R+BACKUP_R+(lifted?YOKE_LIFT:0);
        float workingWidth=finish?5.7F:5.5F;
        return Math.abs(upperSupport-workCenter-WORK_R-BACKUP_R)<.001F
                && workingWidth<=2*WORK_HALF_WIDTH && BACKUP_HALF_WIDTH>=WORK_HALF_WIDTH
                && open-closed<=YOKE_LIFT && BACKUP_R<=WINDOW_HALF_DEPTH
                && PASSLINE-2*WORK_R-2*BACKUP_R>=WINDOW_BOTTOM
                && upperSupport+BACKUP_R<=WINDOW_TOP;
    }
    public static double farStop(boolean shortRail){return END+STOP_INSET-(shortRail?SHORT_BY:0);}
    public static double guideEnd(boolean shortRail){return farStop(shortRail)-STOP_INSET;}
    public static double missingTravel(boolean shortRail){return Math.max(0, END-guideEnd(shortRail));}
    public static boolean canWind(boolean shortRail){
        // Guide screw axis (x=.305,y=.169), outside the fully wound coil;
        // no unoccupied neighbouring cell is claimed for the eject stroke.
        return missingTravel(shortRail)<1e-6 && Math.hypot(.305,.169)-.019>MAX_COIL_RADIUS
                && OUTER_TRAVEL+END+.0075<.5 && PUSH>0;
    }
}
