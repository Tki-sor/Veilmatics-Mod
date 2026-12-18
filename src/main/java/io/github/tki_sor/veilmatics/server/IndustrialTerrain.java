package io.github.tki_sor.veilmatics.server;

/** Stateless terrain sampling in absolute block coordinates, including negative chunks. */
final class IndustrialTerrain {
    private IndustrialTerrain() {}

    static long hash(long seed, int x, int z) {
        long a = seed + x * 0x9e3779b97f4a7c15L + z * 0xd1b54a32d192ed03L;
        a = (a ^ (a >>> 30)) * 0xbf58476d1ce4e5b9L;
        a = (a ^ (a >>> 27)) * 0x94d049bb133111ebL;
        return a ^ (a >>> 31);
    }

    private static double value(long seed, int x, int z) {
        return (hash(seed, x, z) >>> 11) * 0x1.0p-52 - 1;
    }

    private static double smooth(double x) {
        x = Math.clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }

    private static double mix(double a, double b, double t) { return a + (b - a) * t; }

    static double noise(long seed, double x, double z, double size) {
        double u = x / size, v = z / size;
        int i = (int) Math.floor(u), j = (int) Math.floor(v);
        double dx = smooth(u - i);
        return mix(mix(value(seed, i, j), value(seed, i + 1, j), dx),
                mix(value(seed, i, j + 1), value(seed, i + 1, j + 1), dx), smooth(v - j));
    }

    static int drySurface(long seed, int x, int z) {
        double u = x + 39 * noise(seed + 11, x, z, 115);
        double v = z + 39 * noise(seed + 12, x, z, 115);
        double river = Math.abs(noise(seed + 13, u, v, 183) + .12 * noise(seed + 14, v, u, 67));
        double slope = noise(seed + 15, u, v, 137);
        double ridge = smooth((slope - .13) * 1.4);
        double detail = noise(seed + 16, x, z, 46);
        double grass = 72 + 8 * slope + 3.6 * detail + noise(seed + 17, x, z, 17);
        double peaks = ridge * (34 + 16 * detail + 5 * noise(seed + 18, u, v, 21));
        double bed = 57 + 3 * detail;
        double land = mix(bed, grass, smooth((river - .018) * 5)) + peaks * smooth((river - .14) * 2.6);
        return (int) Math.round(land);
    }

    /// Inland basins belong to predetermined terrain cells, not to where the
    /// first pump happens to be placed. Every chunk can regenerate its clipped
    /// section of the same asymmetric shoreline in any order.
    record Tarn(long seed,int gridX,int gridZ,int x,int z,int width,int length,int level,int deep,boolean valid){
        double radius(int wx,int wz){
            int dx=wx-x,dz=wz-z;
            if(Math.abs(dx)>width*2||Math.abs(dz)>length*2)return 4;
            double u=(dx+2.2*noise(seed+95,wx,wz,15))/width;
            double v=(dz+2.6*noise(seed+96,wx,wz,20))/length;
            return Math.sqrt(u*u+v*v)+.09*u*v;
        }
    }
    private static final ThreadLocal<Tarn> NEARBY=new ThreadLocal<>();
    static Tarn catchment(long seed,int x,int z) {
        int gx=Math.floorDiv(x,320),gz=Math.floorDiv(z,320);
        var a=NEARBY.get();if(a!=null&&a.seed==seed&&a.gridX==gx&&a.gridZ==gz)return a;
        long bits=hash(seed+8204,gx,gz);
        int cx=gx*320+92+(int)(bits&127),cz=gz*320+92+(int)((bits>>>8)&127);
        int w=12+(int)((bits>>>15)&7),d=11+(int)((bits>>>19)&7);
        int ground=drySurface(seed,cx,cz);int lake=ground-2;
        boolean valid=ground>=69&&ground<=91;
        if(valid)for(int[] off:EDGES){
            int border=drySurface(seed,cx+(int)(w*1.45*off[0]),cz+(int)(d*1.45*off[1]));
            if(border<lake-3||Math.abs(border-ground)>10){valid=false;break;}
        }
        a=new Tarn(seed,gx,gz,cx,cz,w,d,lake,4+(int)((bits>>>26)&3),valid); NEARBY.set(a);return a;
    }
    private static final int[][] EDGES={{-1,0},{1,0},{0,-1},{0,1},{-1,-1},{-1,1},{1,-1},{1,1}};
    static int waterline(long seed,int x,int z){
        var a=catchment(seed,x,z);return a.valid&&a.radius(x,z)<1.0?a.level:62;
    }
    static int surface(long seed,int x,int z){
        var a=catchment(seed,x,z);if(!a.valid)return drySurface(seed,x,z);
        double r=a.radius(x,z);if(r>=1.6)return drySurface(seed,x,z);
        if(r<1)return a.level+1-(int)Math.ceil((a.deep+1)*(1-r*r));
        return (int)Math.round(mix(a.level+1,drySurface(seed,x,z),smooth((r-1)/.6)));
    }

    static boolean forest(long seed, int x, int z) {
        return noise(seed + 19, x, z, 82) + .28 * noise(seed + 20, x, z, 24) > .13;
    }

    record Start(int x, int y, int z) {}

    // Search natural shelves rather than levelling a disc around each player.
    static Start locate(long seed) {
        Start best = null;
        int score = Integer.MAX_VALUE;
        for (int i = 0; i < 96; i++) {
            long bits = hash(seed, i, 73);
            int x = ((int) (bits & 63) - 32) * 16 + 8;
            int z = ((int) ((bits >>> 8) & 63) - 32) * 16 + 8;
            int y = surface(seed, x, z);
            if (waterline(seed,x,z)>=y || i > 0 && (y < 66 || y > 89)) continue;
            int worst = 0;
            for (int dx = -9; dx <= 9; dx += 9) {
                for (int dz = -9; dz <= 9; dz += 9) {
                    worst = Math.max(worst, Math.abs(y - surface(seed, x + dx, z + dz)));
                }
            }
            if (waterline(seed,x-9,z-9)>=y || waterline(seed,x+9,z+9)>=y) continue;
            // The camp footprint should not require cutting into a sunlit slope.
            int excavation = 0;
            for (int dx = -5; dx <= 5 && excavation == 0; dx++) {
                for (int dz = -5; dz <= 5; dz++) {
                    if (surface(seed, x + dx, z + dz) > y) {
                        excavation = 16;
                        break;
                    }
                }
            }
            int cost = excavation + worst * 3 + (forest(seed, x, z) ? 8 : 0) + (y < 66 || y > 89 ? 100 : 0);
            if (cost < score) {
                best = new Start(x, Math.max(y, 62) + 1, z);
                score = cost;
                if (cost == 0) break;
            }
        }
        if(best!=null)return best;
        return new Start(8,Math.max(surface(seed,8,8),waterline(seed,8,8))+1,8);
    }
}
