package io.github.tki_sor.veilmatics.server;

/// Physical wheel dimensions shared by the draw, construction and guard.
/// Large profiles belong only to the compact single-station art sample.
public enum PressFlywheelProfile {
    STANDARD(.58,.325,.115,.155),
    THICK_CAST(.812,.3375,.139,.180),
    LARGE_WHEEL(.928,.342,.148,.200);

    private final double radius,outward,halfThickness,rimDepth;
    PressFlywheelProfile(double radius,double outward,double halfThickness,double rimDepth){
        this.radius=radius;this.outward=outward;this.halfThickness=halfThickness;this.rimDepth=rimDepth;
    }

    public double radius(){return radius;}
    public double outward(){return outward;}
    public double halfThickness(){return halfThickness;}
    public double rimDepth(){return rimDepth;}

    /// Keep the visible hub within the owning fitting.
    public double visibleEnd(){return .496-outward;}
}
