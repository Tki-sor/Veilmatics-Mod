package io.github.tki_sor.veilmatics.client;

/// Position of the eye in an opaque part's own coordinates. Exclude back and
/// edge-on planes before writing vertices; glass and two-sided effects stay out.
record SolidView(double x, double y, double z) {
    static final SolidView RELATIVE = new SolidView(0,0,0);

    /// Inverse of the north-facing 16-pixel model transform around its centre.
    static SolidView facing(double dx, double dy, double dz, int forwardX, int forwardZ) {
        return new SolidView(8+16*(dz*forwardX - dx*forwardZ),8+16*dy,8-16*(dx*forwardX + dz*forwardZ));
    }

    SolidView relativeTo(double ox, double oy, double oz) {
        return new SolidView(x - ox, y - oy, z - oz);
    }

    /// Inverse of a moving part's local X rotation, after taking out its pivot.
    SolidView pitched(double degrees) {
        if (degrees == 0) return this;
        double angle = Math.toRadians(degrees);
        double c = Math.cos(angle), s = Math.sin(angle);
        return new SolidView(x, c * y + s * z, c * z - s * y);
    }

    /// Bits follow LiquidMesh.FACES: bottom, top, west, east, north, south.
    int faces(float x0,float y0,float z0,float x1,float y1,float z1) {
        return (y < y0 ? 1 : y > y1 ? 2 : 0)
                | (x < x0 ? 4 : x > x1 ? 8 : 0)
                | (z < z0 ? 16 : z > z1 ? 32 : 0);
    }

    /// Project the eye onto the two tapering edges of a suspended strand.
    /// The eye can lie beyond either end, so the planes are independent.
    static int strand(double x, double y, double t, float y0, float y1, float r0, float r1, float cut) {
        double radius = r0 + t * (r1 - r0);
        double base = (1 - t) * (y0 - r0) + t * (y1 - r1);
        double cap = (1 - t) * Math.min(cut, y0 + r0) + t * Math.min(cut, y1 + r1);
        return (y < base ? 1 : 0) | (y > cap ? 2 : 0)
                | (x < -radius ? 4 : 0) | (x > radius ? 8 : 0);
    }

    boolean cap(double plane,int sign) {
        return sign*(z-plane)>0;
    }

    boolean barrel(double centreX,double centreY,double nx,double ny,double apothem) {
        return (x-centreX)*nx+(y-centreY)*ny >= apothem-.0001;
    }
}
