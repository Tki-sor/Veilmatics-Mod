package io.github.tki_sor.veilmatics.simulation;

/// The profile of one cast half shell, in block units relative to the hinge.
/// The opposite shell is the same pressing turned half a turn about world Y.
/// Geometry and the clearance gauge both read this pattern. The ends taper
/// almost to a point; the middle rises to make the silver lining a crescent
/// when the clamshell rolls over.
public final class MoonMirror {
    public static final double HIGH=.748, LOW=.634, HINGE=.205;
    public static final int TRAVEL_TICKS=14;
    private static final double[] X={-.383,-.337,-.220,0,.220,.337,.383};
    private static final double[] SHOULDER={.040,.158,.291,.351,.291,.158,.040};
    private static final double[] DOME={.027,.106,.177,.200,.177,.106,.027};
    private static final double[] SEAM={.017,.011,.010,.010,.010,.011,.017};
    private static final double[] STATIONS={0,.37,.73,1};
    private static final double[] ARCH={0,.035,.032,0};
    public static final int SPANS=X.length-1, BANDS=STATIONS.length-1;
    public record Vertex(double x,double y,double z) {
        public Vertex lerp(Vertex b,double t){return new Vertex(x+(b.x-x)*t,y+(b.y-y)*t,z+(b.z-z)*t);}
    }
    private MoonMirror(){}
    public static double pivot(boolean low){return low?LOW:HIGH;}
    public static float pitch(float progress,boolean low){return (low?107f:114f)*Math.clamp(progress,0,1);}
    public static Vertex vertex(int i,int j,boolean lining){
        double r=STATIONS[j], dome=DOME[i], z=SEAM[i]+(SHOULDER[i]-SEAM[i])*r;
        double scale=dome/.20;
        double y=dome*(1-.68*r)+ARCH[j]*scale-(lining?(.011+.013*scale):0);
        return new Vertex(X[i],y,z-HINGE);
    }
    /// Positive X rotation is the same handedness as the client pose stack.
    public static Vertex posed(Vertex v, int sign,double cosine,double sine,boolean low){
        return new Vertex(.5+sign*v.x,pivot(low)+v.y*cosine-v.z*sine,
                .5+sign*(HINGE+v.y*sine+v.z*cosine));
    }
}
