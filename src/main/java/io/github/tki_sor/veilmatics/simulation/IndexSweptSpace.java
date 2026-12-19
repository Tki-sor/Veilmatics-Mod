package io.github.tki_sor.veilmatics.simulation;

import net.minecraft.world.phys.AABB;

/// Complete four-stop sweep, in model pixels about the index shaft. Four
/// pallets offset by 90° make a single quarter-index traverse the whole circle.
/// A band's two radii and two heights determine which fractions of neighbouring
/// cells remain useful for pipes, covers or service access.
public final class IndexSweptSpace {
    private IndexSweptSpace() {}
    public static final float PALLET_HALF=3.6f, PALLET_TIP=17.85f;
    private record Band(double inner,double outer,double bottom,double top) {}
    private static Band sweep(double near,double far,double halfWidth,double y,double top) {
        return new Band(near,Math.hypot(far,halfWidth),y,top);
    }
    public static final float PALLET_IN=8.35f;
    public static boolean spacing(int stations) {
        if(stations<2)return false;
        double center=(PALLET_TIP+PALLET_IN)*.5,halfLong=(PALLET_TIP-PALLET_IN)*.5;
        return center*Math.sin(Math.PI/stations)>Math.hypot(halfLong,PALLET_HALF);
    }
    private static final Band[] BANDS={
        new Band(12.9,15.8,2,4.46),new Band(15.15,18.5,4.4,5.86),
        new Band(17.12,18.12,5.5,5.98),new Band(13.2,18.67,5.99,7.29),
        new Band(16.9,18.71,7.02,7.26),new Band(17.55,18.29,7.32,7.46),
        sweep(3.94,14.02,1.84,5.33,6.63),sweep(4.48,12.83,1.76,6.64,7.17),
        sweep(6.75,9.64,3.57,6.66,7.73),sweep(PALLET_IN,PALLET_TIP,PALLET_HALF,7.46,8.0),
        sweep(17.38,18.85,1.03,5.82,6.30),sweep(17.06,18.64,1.36,7.35,7.68),
        sweep(18.60,18.93,.47,6.63,7.38),sweep(10.1,17.65,3.55,8,8.75),
        sweep(10.7,11.35,2.5,8,8.8),sweep(13.2,15.43,3.67,8.16,9.0),
        // Loaded nest: the lower plate and its insert/folded product. Extended
        // station grippers do not ride the rotor and are retracted during turns.
        sweep(12.1,16.5,2.45,8.01,9.04),sweep(13.05,15.7,1.45,9.07,9.55),
        sweep(12.0,16.3,2.55,8.0,10.25),sweep(13.1,15,2.12,10.26,10.5),
        sweep(12,16.6,2.34,8,9.07)
    };
    public static boolean touches(int dx,int dz,AABB cellShape) {
        double x1=(dx+cellShape.minX-.5)*16, x2=(dx+cellShape.maxX-.5)*16;
        double z1=(dz+cellShape.minZ-.5)*16, z2=(dz+cellShape.maxZ-.5)*16;
        double y1=cellShape.minY*16,y2=cellShape.maxY*16;
        double nx=Math.max(0,Math.max(x1,-x2)),nz=Math.max(0,Math.max(z1,-z2));
        double fx=Math.max(Math.abs(x1),Math.abs(x2)),fz=Math.max(Math.abs(z1),Math.abs(z2));
        double near=nx*nx+nz*nz,far=fx*fx+fz*fz;
        for(var b:BANDS)if(y1<b.top && y2>b.bottom && near<b.outer*b.outer && far>b.inner*b.inner)return true;
        return false;
    }
}
