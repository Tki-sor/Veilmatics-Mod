package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import io.github.tki_sor.veilmatics.simulation.BucketCircuit;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import org.jspecify.annotations.Nullable;

/// The guide rack reserves just one vertical column. Receive bins and the
/// electric tower are not shaft supports and never increase wheel separation.
public record BucketAssembly(int height, BlockPos marker, Cause cause) {
    public enum Cause { ACCEPTED, SHORT, NEED_GUIDE, NEED_BOOT, NEED_HEAD, OFFLINE, TALL, SWEEP }
    public boolean complete(){return cause==Cause.ACCEPTED;}
    private static final String LABEL="status.veilmatics.bucket_elevator.";
    public Component hint(){
        return switch(cause){
            case ACCEPTED -> Component.translatable(LABEL+"assembled",height);
            case SHORT -> Component.translatable(LABEL+"short",BucketCircuit.MIN_HEIGHT-height,marker.getX(),marker.getY(),marker.getZ());
            default -> Component.translatable(LABEL+cause.name().toLowerCase(java.util.Locale.ROOT),
                    marker.getX(),marker.getY(),marker.getZ());
        };
    }
    public BlockPos boot(){return marker.below(height);}
    public static BucketAssembly fromPart(BlockPos at, Function<BlockPos,@Nullable BlockState> sample){
        for(int count=0;count<=BucketCircuit.MAX_HEIGHT;count++){
            var p=at.below(count);var s=sample.apply(p);
            if(s==null)return new BucketAssembly(0,p,Cause.OFFLINE);
            if(s.is(BUCKET_BOOT.get()))return scan(p,sample);
            if(count!=0&&!s.is(BUCKET_CHAIN_SECTION.get()))return new BucketAssembly(0,p,Cause.NEED_BOOT);
        }
        return new BucketAssembly(0,at.below(BucketCircuit.MAX_HEIGHT),Cause.TALL);
    }
    private static final net.minecraft.world.phys.shapes.VoxelShape TAIL=tailSweep();
    private static net.minecraft.world.phys.shapes.VoxelShape tailSweep(){
        var swept=Shapes.empty();
        // The lower arc stays inside the boot's x/z bounds. Only collision
        // projecting upward (fence posts, walls) from the cell below can eat
        // into it. Coordinates are relative to the block below the tail.
        var path=new BucketCircuit(BucketCircuit.MIN_HEIGHT);
        for(int sector=0;sector<6;sector++){
            double x0=1,x1=0,y0=2,y1=1;
            for(int step=0;step<=10;step++){
                var place=path.pose(path.period()-10+(sector*10+step)/6f);
                double a=Math.toRadians(place.roll());
                for(double x:new double[]{-BucketCircuit.SCOOP_LIP,BucketCircuit.SCOOP_LIP})
                    for(double y:new double[]{BucketCircuit.SCOOP_LOW,BucketCircuit.SCOOP_HIGH}){
                        double rotatedX=place.x()+x*Math.cos(a)-y*Math.sin(a);
                        double rotatedY=1+place.y()+x*Math.sin(a)+y*Math.cos(a);
                        x0=Math.min(x0,rotatedX);x1=Math.max(x1,rotatedX);
                        y0=Math.min(y0,rotatedY);y1=Math.max(y1,rotatedY);
                    }
            }
            // Group 30-degree portions into conservative bounds; dozens of
            // unique voxel planes here would make the first machine expensive.
            if(y0<1.5)swept=Shapes.or(swept,Shapes.box(x0-.001,Math.max(y0-.001,1),.297,x1+.001,y1+.001,.703));
        }
        return swept.optimize();
    }
    public static boolean tailBlocked(Level l,BlockPos boot,@Nullable BlockState nominalFloor){
        var under=boot.below();
        if(l.isOutsideBuildHeight(under))return false;
        if(nominalFloor==null)return true;
        var shape=nominalFloor.getCollisionShape(l,under);
        return shape.max(net.minecraft.core.Direction.Axis.Y)>1
                &&Shapes.joinIsNotEmpty(TAIL,shape,BooleanOp.AND);
    }
    public static BucketAssembly withClearance(BucketAssembly built,Level l,BlockPos boot,@Nullable BlockState floor){
        if(!built.complete()||!tailBlocked(l,boot,floor))return built;
        return new BucketAssembly(built.height,boot.below(),Cause.SWEEP);
    }
    public static BucketAssembly scan(BlockPos boot,Function<BlockPos,@Nullable BlockState> sample){
        for(int h=1;h<=BucketCircuit.MAX_HEIGHT;h++){
            var p=boot.above(h);var s=sample.apply(p);
            if(s==null)return new BucketAssembly(0,p,Cause.OFFLINE);
            if(s.is(BUCKET_ELEVATOR_HEAD.get())){
                if(h>=BucketCircuit.MIN_HEIGHT)return new BucketAssembly(h,p,Cause.ACCEPTED);
                return new BucketAssembly(h,p,Cause.SHORT);
            }
            if(s.is(BUCKET_CHAIN_SECTION.get()))continue;
            var next=sample.apply(p.above());
            return new BucketAssembly(0,p,next!=null&&(next.is(BUCKET_CHAIN_SECTION.get())
                    ||next.is(BUCKET_ELEVATOR_HEAD.get()))||!s.isAir() ? Cause.NEED_GUIDE : Cause.NEED_HEAD);
        }
        return new BucketAssembly(0,boot.above(BucketCircuit.MAX_HEIGHT),Cause.TALL);
    }
}
