package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/// Walkable space beside a fitted diffuser. Axes are in world coordinates.
/// The generator tapers the shell at both longitudinal ends; the middle
/// extends 0.855 blocks from the *shaft*, not a whole block into its neighbour.
final class SteamTrainClearance {
    private static final VoxelShape[][] CHEEK=new VoxelShape[3][6];
    static {
        for(var shaft:Direction.Axis.values())for(var inward:Direction.values()){
            var radial=inward.getAxis();if(radial==shaft)continue;
            int a=shaft.ordinal(),r=radial.ordinal(),t=3-a-r;
            boolean low=inward.getAxisDirection()==Direction.AxisDirection.NEGATIVE;
            var root=slab(a,r,t,low,.445,.302,0,.110);
            var shoulder=slab(a,r,t,low,.343,.235,.110,.242);
            var tip=slab(a,r,t,low,.275,.157,.242,.355);
            CHEEK[a][inward.get3DDataValue()]=Shapes.or(root,shoulder,tip);
        }
    }
    private static VoxelShape slab(int a,int r,int t,boolean low,double halfLength,double halfWidth,double start,double stop){
        double[] lo=new double[3],hi=new double[3];lo[a]=.5-halfLength;hi[a]=.5+halfLength;
        lo[t]=.5-halfWidth;hi[t]=.5+halfWidth;lo[r]=low?start:1-stop;hi[r]=low?stop:1-start;
        return Shapes.box(lo[0],lo[1],lo[2],hi[0],hi[1],hi[2]);
    }
    static VoxelShape cheek(Direction.Axis shaft,Direction inward){return CHEEK[shaft.ordinal()][inward.get3DDataValue()];}
    private static final VoxelShape[][] FEET=new VoxelShape[3][6];
    static{
        for(var shaft:Direction.Axis.values())for(var inward:Direction.values()){
            int a=shaft.ordinal(),r=inward.getAxis().ordinal();if(a==r)continue;
            int t=3-a-r,up=shaft==Direction.Axis.Y?Direction.Axis.X.ordinal():Direction.Axis.Y.ordinal();
            boolean lo=inward.getAxisDirection()==Direction.AxisDirection.NEGATIVE;
            if(r==up){
                FEET[a][inward.get3DDataValue()]=lo
                    ? Shapes.or(slab(a,r,t,true,.403,.355,0,.067),slab(a,r,t,true,.322,.276,.067,.234),slab(a,r,t,true,.252,.206,.234,.251))
                    : Shapes.or(slab(a,r,t,false,.24,.23,0,.72),slab(a,r,t,false,.384,.34,.70,.86));continue;
            }
            double[] low={0,0,0},high={1,1,1};
            low[a]=.07;high[a]=.93;low[up]=.012;high[up]=.28;low[r]=lo?0:.41;high[r]=lo?.59:1;
            FEET[a][inward.get3DDataValue()]=Shapes.or(slab(a,r,t,lo,.47,.31,0,.32),slab(a,r,t,lo,.36,.20,.32,.47),Shapes.box(low[0],low[1],low[2],high[0],high[1],high[2]));
        }
    }
    static VoxelShape foot(Direction.Axis shaft,Direction inward){return FEET[shaft.ordinal()][inward.get3DDataValue()];}
    private SteamTrainClearance(){}
}
