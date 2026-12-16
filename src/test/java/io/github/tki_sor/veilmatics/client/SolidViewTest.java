package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.simulation.RopeSpan;

/// No game or renderer needed: observe the same die from all four block facings.
public final class SolidViewTest {
    public static void main(String[] args) {
        rotor();
        strand();
        cables();
        sheave();
        long samples=0, strips=0;
        for (int turn=0; turn<4; turn++) {
            double angle=turn*Math.PI/2;
            int cos=(int)Math.round(Math.cos(angle)), sin=(int)Math.round(Math.sin(angle));
            for(int x=-8;x<=24;x+=2) for(int y=-8;y<=24;y+=2) for(int z=-8;z<=24;z+=2) {
                double dx=((x-8)*cos + (z-8)*sin)/16.;
                double dy=(y-8)/16.;
                double dz=((z-8)*cos - (x-8)*sin)/16.;
                var eye=SolidView.facing(dx,dy,dz,-sin,-cos);
                if (eye.x()!=x || eye.y()!=y || eye.z()!=z) throw new AssertionError("camera "+eye);
                int faces=eye.faces(4,6,8,10,12,14);
                if (((faces&1)!=0)!=(y<6) || ((faces&2)!=0)!=(y>12)
                        || ((faces&4)!=0)!=(x<4) || ((faces&8)!=0)!=(x>10)
                        || ((faces&16)!=0)!=(z<8) || ((faces&32)!=0)!=(z>14))
                    throw new AssertionError("hidden face "+faces);
                int shifted=SolidView.RELATIVE.faces(4-x,6-y,8-z,10-x,12-y,14-z);
                if (faces!=shifted || Integer.bitCount(faces)>3) throw new AssertionError("world-relative die");
                if (eye.cap(5,-1)!=(z<5) || eye.cap(5,1)!=(z>5)) throw new AssertionError("wheel face");
                if (eye.barrel(4,7,1,0,3)!=(x>=7) || eye.barrel(4,7,0,-1,3)!=(y<=4))
                    throw new AssertionError("wheel side");
                samples++;
                strips+=Integer.bitCount(faces);
            }
        }
        if(samples!=19652 || strips>samples*3) throw new AssertionError(samples+"/"+strips);
        System.out.println("Opaque box views: "+samples+", submitted "+strips+"/"+(samples*6)+" faces");
    }

    private static void cables() {
        int sections = 0;
        for (int run = 2; run <= RopeSpan.MAX_RUN; run++) {
            for (int rise = -RopeSpan.MAX_RISE; rise <= RopeSpan.MAX_RISE; rise++) {
                if (!RopeSpan.fits(run, rise)) continue;
                for (int mast = -1; mast <= RopeSpan.MAX_MAST; mast++) {
                    boolean legacy = mast < 0;
                    var span = new RopeSpan(run, rise, Math.max(0, mast), 0, legacy);
                    var route = RopeProfile.of(span);
                    if (!legacy && route != RopeProfile.of(new RopeSpan(run, rise, mast, RopeSpan.MAX_MAST)))
                        throw new AssertionError("remote footing changed the cable path");
                    int steps = 7 + run / 3;
                    if (route.segments() != steps + 2 || route.z(0) != 0 || route.y(0) != span.height(0)*16)
                        throw new AssertionError("winch lead " + span);
                    for (int i = 0; i <= steps + 1; i++) {
                        double d = i > steps ? run : RopeSpan.LEAD + i * (run - 2*RopeSpan.LEAD) / steps;
                        float z = (float) d*16, y = (float) span.height(d)*16;
                        float slope = (y - route.y(i)) / (z - route.z(i));
                        if (z <= route.z(i) || route.z(i+1) != z || route.y(i+1) != y
                                || route.slope(i) != slope || route.normal(i) != (float)(1/Math.sqrt(1 + slope*slope)))
                            throw new AssertionError("cable section " + span + " #" + i);
                        sections++;
                    }
                }
            }
        }
        System.out.println("Cable profiles: " + sections + " sections with exact seats and normals");
    }

    /// Before, within and past an inclined rope, clipped at the far end.
    private static void sheave() {
        for (int degrees = -180; degrees < 180; degrees += 3) {
            double a = Math.toRadians(degrees), c = Math.cos(a), s = Math.sin(a);
            for (int y = -24; y <= 24; y += 3) for (int z = -24; z <= 24; z += 3) {
                var world = new SolidView(2, 11 + y*c - z*s, 9 + y*s + z*c);
                var wheel = world.relativeTo(4,11,9).pitched(degrees);
                if (wheel.x()!=-2 || Math.abs(wheel.y()-y)>1e-9 || Math.abs(wheel.z()-z)>1e-9)
                    throw new AssertionError("wheel face at " + degrees);
                if (wheel.faces(-1,-2,-2,1,2,2) != new SolidView(-2,y,z).faces(-1,-2,-2,1,2,2))
                    throw new AssertionError("sway at " + degrees);
            }
        }
    }

    private static void strand() {
        for (int z = -24; z <= 48; z++) {
            for (int y = -20; y <= 36; y++) for (int x = -4; x <= 4; x++) {
                int mask = SolidView.strand(x, y, z / 8d, 0, 4, .25F, .5F, 4);
                int lower = 15 * z - 8 - 32 * y;
                int upper = 32 * y - 15 * z - 8;
                int west = -32 * x - z - 8, east = 32 * x - z - 8;
                if (((mask & 1) != 0) != (lower > 0) || ((mask & 2) != 0) != (upper > 0)
                        || ((mask & 4) != 0) != (west > 0) || ((mask & 8) != 0) != (east > 0))
                    throw new AssertionError("strand " + x + "/" + y + "/" + z);
            }
        }
    }

    /// Compare the transformed normal with the geometric normal from the actual
    /// near/far ring winding. Either end of the turbine can face the player.
    private static void rotor() {
        int checks=0;
        for (int slices: new int[]{8,12}) for (int sign: new int[]{-1,1}) {
            double delta=sign*Math.PI/slices;
            for (int spin=0;spin<360;spin+=3) {
                double axis=Math.toRadians(spin);
                double nx=Math.cos(axis), ny=Math.sin(axis);
                double ax=Math.cos(axis-delta), ay=Math.sin(axis-delta);
                double bx=Math.cos(axis+delta), by=Math.sin(axis+delta);
                double radius=3.38;
                double plane=radius*(nx*ax+ny*ay);
                double sx=sign*(by-ay), sy=sign*(ax-bx);
                if (nx*sx+ny*sy<=0) throw new AssertionError("cylinder winding");
                for (int orbit=0;orbit<360;orbit+=5) {
                    double bearing=Math.toRadians(orbit);
                    double dx=18*Math.cos(bearing), dy=18*Math.sin(bearing);
                    var eye=new SolidView(4+dx,7+dy,8);
                    boolean facing=(dx-ax*radius)*sx+(dy-ay*radius)*sy>0;
                    if (facing!=eye.barrel(4,7,nx,ny,plane)) throw new AssertionError("tangent "+spin+"/"+orbit);
                    checks++;
                }
            }
        }
        System.out.println("Rotor tangent checks: "+checks);
    }
}
