package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.Direction;

/// Discrete construction seats describe the usable sectional volume, not the
/// maximum distance to a pipe. Dimensions below are in installed world blocks.
public final class SteamTrainFootprint {
    public static final int OUTER_A=1<<9, OUTER_B=1<<10, HIGH_CAP=1<<11;
    public static final int LOWER_A=1<<12, LOWER_B=1<<13;
    public static final int PASSIVE=1<<14, TALL_CAP=1<<15;
    public static final double FOUNDATION=-1.48;
    public static final double BASE_ALTERNATOR_HALF=1.04,WIDE_ALTERNATOR_HALF=1.51;
    public static final double BASE_ALTERNATOR_TOP=1.04,WIDE_ALTERNATOR_TOP=1.26;

    public record Section(double a,double b,double cap,double underside,boolean shoulders) {}

    public static Direction side(Direction inlet){
        return inlet.getAxis().isHorizontal()?inlet.getCounterClockWise():Direction.WEST;
    }
    public static boolean paired(int code,Direction inlet) {
        var side=side(inlet);return seat(code,side)&&seat(code,side.getOpposite());
    }
    public static boolean seat(int code,Direction where) {
        return (code&(1<<(3+where.get3DDataValue())))!=0;
    }
    public static boolean hasCrown(int code) { return seat(code,Direction.UP); }
    public static boolean hasBed(int code) { return seat(code,Direction.DOWN); }
    public static boolean full(int code,Direction toward) {
        return paired(code,toward)&&hasCrown(code)&&hasBed(code);
    }
    public static int height(int code){return (code&TALL_CAP)!=0?5:(code&HIGH_CAP)==0?3:4;}
    public static Section dimensions(int code,Direction toward,boolean largePressure) {
        var s=side(toward);
        // Domestic cap and unwinged necks remain visibly subordinate to the
        // split-line casing. Only an installed seat can push a flank outward.
        double bare=largePressure?.91:.82;
        double home=largePressure?1.44:1.24;
        double halo=largePressure?2.15:1.35;
        double a=(code&OUTER_A)!=0?halo:seat(code,s)?home:bare;
        double b=(code&OUTER_B)!=0?halo:seat(code,s.getOpposite())?home:bare;
        double top=(code&TALL_CAP)!=0?(largePressure?3.04:2.11):
                (code&HIGH_CAP)!=0?(largePressure?2.07:1.44):hasCrown(code)?1.33:.94;
        return new Section(a,b,top,largePressure?1.05:.87,paired(code,toward));
    }

    public static boolean foundry(int[] sections,Direction toward){
        if(!toward.getAxis().isHorizontal())return false;
        for(int j=1;j<sections.length;j++)if(full(sections[j-1],toward)&&full(sections[j],toward))return true;
        return false;
    }

    private SteamTrainFootprint(){}
}
