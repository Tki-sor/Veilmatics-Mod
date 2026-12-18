package io.github.tki_sor.veilmatics.simulation;

/// An exposed lateral face yields a climate-dependent number of mB per half-second.
/// Each head is a 4 kW refrigerating stage, not an infinitely scalable air source.
public final class DewCycle {
    private DewCycle(){}
    public static final int PERIOD=PowerWindow.TICKS, HEAD_J=2000, DRY=1, WET=6;
    public static int cost(int grade){return 208-24*Math.clamp(grade,DRY,WET);}
    public static int possible(int grade,int faces,int heads){
        return Math.min(Math.max(0,faces)*grade,Math.max(0,heads)*HEAD_J/cost(grade));
    }
}
