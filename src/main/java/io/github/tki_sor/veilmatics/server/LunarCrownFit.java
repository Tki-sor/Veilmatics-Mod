package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.MoonMirror;
import io.github.tki_sor.veilmatics.simulation.MoonMirror.Vertex;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/// Physical clearance above the *two* hinged mirrors. The eye-to-sky query is
/// separate: a beam need not shade the optical path to touch a moving shell.
/// Rasterize the short portion above the roof once. The world thereafter only
/// intersects the cached tool with the actual upper neighbour's collision.
public final class LunarCrownFit {
    private static final int GRID=48, VERTICAL=128;
    // At two-degree steps the largest point moves < .011 block. Half a step
    // on either side and a small casting tolerance cover the unsampled arc.
    private static final double PAD=.006;
    private static final VoxelShape UPPER=sweptTips();
    private LunarCrownFit(){}
    private static VoxelShape sweptTips(){
        int[][] grid=new int[GRID][GRID];
        int degrees=(int)MoonMirror.pitch(1,false);
        for(int deg=0;deg<=degrees;deg+=2){
            double a=Math.toRadians(deg),c=Math.cos(a),s=Math.sin(a);
            for(int face=0;face<2;face++)for(int i=0;i<MoonMirror.SPANS;i++)for(int j=0;j<MoonMirror.BANDS;j++){
                boolean lining=face==1;
                var p=MoonMirror.posed(MoonMirror.vertex(i,j,lining),1,c,s,false);
                var q=MoonMirror.posed(MoonMirror.vertex(i+1,j,lining),1,c,s,false);
                var r=MoonMirror.posed(MoonMirror.vertex(i+1,j+1,lining),1,c,s,false);
                var t=MoonMirror.posed(MoonMirror.vertex(i,j+1,lining),1,c,s,false);
                // Only central tips ever rise this far. The y extrema of each
                // flat skin and its thickness occur on one of its corners.
                if(Math.max(Math.max(p.y(),q.y()),Math.max(r.y(),t.y()))+PAD<=1)continue;
                for(int u=0;u<6;u++){
                    Vertex l=p.lerp(q,u/6.), h=p.lerp(q,(u+1)/6.);
                    Vertex l2=t.lerp(r,u/6.), h2=t.lerp(r,(u+1)/6.);
                    for(int v=0;v<4;v++){
                        Vertex ll=l.lerp(l2,v/4.), hh=h.lerp(h2,v/4.);
                        Vertex lt=l.lerp(l2,(v+1)/4.), ht=h.lerp(h2,(v+1)/4.);
                        double height=Math.max(Math.max(ll.y(),hh.y()),Math.max(lt.y(),ht.y()))+PAD-1;
                        if(height<=0)continue;
                        double z0=Math.min(Math.min(ll.z(),hh.z()),Math.min(lt.z(),ht.z()))-PAD;
                        double z1=Math.max(Math.max(ll.z(),hh.z()),Math.max(lt.z(),ht.z()))+PAD;
                        int n=(int)Math.ceil(height*VERTICAL);
                        for(int x=cell(ll.x()-PAD);x<=cell(hh.x()+PAD);x++)for(int z=cell(z0);z<=cell(z1);z++){
                            grid[x][z]=Math.max(grid[x][z],n);
                            grid[GRID-1-x][GRID-1-z]=Math.max(grid[GRID-1-x][GRID-1-z],n);
                        }
                    }
                }
            }
        }
        // Run-length merging before the shape union keeps this a small cache.
        VoxelShape upper=Shapes.empty();
        for(int x=0;x<GRID;x++)for(int z=0;z<GRID;){
            int n=grid[x][z],to=z+1;while(to<GRID&&grid[x][to]==n)to++;
            if(n>0)upper=Shapes.joinUnoptimized(upper,Shapes.box((double)x/GRID,0,(double)z/GRID,
                    (double)(x+1)/GRID,(double)n/VERTICAL,(double)to/GRID),BooleanOp.OR);
            z=to;
        }
        return upper.optimize();
    }
    private static int cell(double v){return Math.clamp((int)Math.floor(v*GRID),0,GRID-1);}
    public static boolean low(Level world,BlockPos p){
        return low(world,p,PowerCableBlock.loaded(world,p.above()));
    }
    public static boolean low(Level world,BlockPos p,@org.jspecify.annotations.Nullable BlockState ceiling){
        return ceiling==null||intersects(ceiling.getCollisionShape(world,p.above()));
    }
    static boolean intersects(VoxelShape obstruction){return !obstruction.isEmpty()&&Shapes.joinIsNotEmpty(obstruction,UPPER,BooleanOp.AND);}
    public static double pivot(boolean low){return MoonMirror.pivot(low);}
}
