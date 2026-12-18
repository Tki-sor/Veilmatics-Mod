package io.github.tki_sor.veilmatics.server;

/// The same crank and fixed-length rod determine the metal in the client
/// and the envelope that must actually be clear before the server moves.
public final class PortalPressMotion {
    public static final double CONTACT=.5;
    public static final double CONTACT_BOTTOM=1.15;
    public static final double SHAFT_CENTER=.50;
    public static final double SHOE_PIN=.547;
    public static final double CROSSHEAD_THICKNESS=.625;

    private PortalPressMotion(){}

    /// Taller builds allow a deeper eccentric. The open crown always keeps
    /// its hardware inside the service bay instead of growing a giant wheel.
    public static double radius(int span){return span<=2?.23:span==3?.33:.40;}
    public static double angle(double progress){return Math.PI*2*Math.clamp(progress,0,1);}
    public static double axisY(double crownY){return crownY+SHAFT_CENTER;}
    public static double pinY(double crownY,int span,double progress){
        return axisY(crownY)+radius(span)*Math.cos(angle(progress));
    }
    public static double pinZ(int span,double progress){return radius(span)*Math.sin(angle(progress));}
    public static double rodLength(int span){
        // Crown is one physical block over the upper tool hanger.
        return axisY(span+1)-radius(span)-CONTACT_BOTTOM-SHOE_PIN;
    }
    public static double displacement(int span,double progress){
        double r=radius(span),length=rodLength(span),a=angle(progress),z=pinZ(span,progress);
        // Clamp only numerical roundoff at the dead centers.
        return Math.clamp((r*(1-Math.cos(a))+Math.sqrt(length*length-z*z)-length)/(2*r),0,1);
    }
    public static double slideBottom(double bedY,int span,double down){
        return bedY+CONTACT_BOTTOM+2*radius(span)*(1-Math.clamp(down,0,1));
    }
}
