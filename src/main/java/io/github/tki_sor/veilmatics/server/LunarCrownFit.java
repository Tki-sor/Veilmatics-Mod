package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;

/// A petal can tip slightly above its cell while travelling on the tall
/// hinge. Its low hinge retracts into the crown well, maintaining the same
/// leaf shape and an optically useful opening below the upper cell.
public final class LunarCrownFit {
    public static final double HIGH=.714, LOW=.648, RADIAL=.164;
    public static final double STOW=-74, OPEN=-20, LOW_OPEN=-39;
    public static final double TIP=.306, TIP_Y=.069, SWEEP_PADDING=.016;
    private static final net.minecraft.world.phys.shapes.VoxelShape UPPER=sweptTips();
    private LunarCrownFit(){}
    private static net.minecraft.world.phys.shapes.VoxelShape sweptTips(){
        var all=Shapes.empty();
        // Only the last few hundredths at the tips can visit the next cell.
        // Test the sweep there, not the whole voxel or the path to the sky.
        for(int leaf=0;leaf<4;leaf++){
            double yaw=Math.toRadians(45+90*leaf);
            double x0=1,x1=0,z0=1,z1=0,y1=0;
            for(int degree=(int)STOW;degree<=(int)OPEN;degree++){
                double pitch=Math.toRadians(degree);
                double z=RADIAL+TIP*Math.cos(pitch)+TIP_Y*Math.sin(pitch);
                double h=HIGH+TIP_Y*Math.cos(pitch)-TIP*Math.sin(pitch)+SWEEP_PADDING-1;
                if(h<=0)continue;
                double x=.5+z*Math.sin(yaw),w=.5+z*Math.cos(yaw);
                // ±.065 is the outer tip rib, the wider leaf shoulder
                // ends far below the neighbouring cell.
                x0=Math.min(x0,x-.067);x1=Math.max(x1,x+.067);
                z0=Math.min(z0,w-.067);z1=Math.max(z1,w+.067);y1=Math.max(y1,h);
            }
            if(y1>0)all=Shapes.or(all,Shapes.box(x0,0,z0,x1,y1,z1));
        }
        return all.optimize();
    }
    public static boolean low(Level world,BlockPos p){
        var above=p.above();
        return low(world,p,PowerCableBlock.loaded(world,above));
    }
    public static boolean low(Level world,BlockPos p,@org.jspecify.annotations.Nullable BlockState ceiling){
        return ceiling==null||Shapes.joinIsNotEmpty(ceiling.getCollisionShape(world,p.above()),UPPER,BooleanOp.AND);
    }
    public static double pivot(boolean low){return low?LOW:HIGH;}
    public static float tilt(float progress,boolean low){
        return (float)(STOW+((low?LOW_OPEN:OPEN)-STOW)*progress);
    }
}
