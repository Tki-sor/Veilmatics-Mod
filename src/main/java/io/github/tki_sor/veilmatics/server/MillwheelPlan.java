package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.world.level.block.state.BlockState;

/// Two legal workshop examples, not a structure definition. The server reads
/// arbitrarily placed parts; both the manual and the live trial use these maps.
public final class MillwheelPlan{
 public record Sample(Map<BlockPos,BlockState> raw,Map<BlockPos,BlockState> skin,int[] motion,int diameter,int rows,int buckets,int toothLimit,int perWindow){}
 public static Sample sample(boolean wide){
  var c=BlockPos.ZERO;int r=wide?2:1;var cells=new LinkedHashMap<BlockPos,BlockState>();
  cells.put(c,WHEEL_BEARING.get().defaultBlockState().setValue(MillwheelBlock.Bearing.AXIS,Axis.X));
  if(wide)for(int x=1;x<=2;x++)cells.put(c.east(x),WHEEL_AXLE.get().defaultBlockState().setValue(MillwheelBlock.Bearing.AXIS,Axis.X));
  cells.put(c.west(),WHEEL_SHAFT_END.get().defaultBlockState().setValue(MillwheelBlock.Face.FACING,WEST));
  for(int row=0;row<(wide?2:1);row++){
    var h=c.east(2*row);var side=wide&&row==0?WEST:EAST;
    for(var d:List.of(UP,DOWN,NORTH,SOUTH)){
      // The second row fits a narrow race: a shorter fore/aft pair remains balanced.
      int len=wide&&row==1&&d.getAxis()==Axis.Z?1:r;
      for(int n=1;n<len;n++)cells.put(h.relative(d,n),WHEEL_SPOKE.get().defaultBlockState().setValue(MillwheelBlock.Spoke.AXIS,d.getAxis()));
      cells.put(h.relative(d,len),WHEEL_BUCKET.get().defaultBlockState().setValue(MillwheelBlock.Face.FACING,d));
    }
    cells.put(h.relative(side).above(r),WHEEL_NOZZLE.get().defaultBlockState().setValue(MillwheelBlock.Face.FACING,side));
    cells.put(h.relative(side).below(r),WHEEL_TAILRACE.get().defaultBlockState().setValue(MillwheelBlock.Face.FACING,side));
  }
  var skin=new LinkedHashMap<BlockPos,BlockState>();var parts=new LinkedHashMap<BlockPos,VoxelPlant.Part>();
  cells.forEach((p,s)->{int mask=0;for(var d:Direction.values())if(VoxelPlantBlock.structuralJoint(s,d,cells.get(p.relative(d))))mask|=1<<d.get3DDataValue();var b=(VoxelPlantBlock)s.getBlock();skin.put(p,b.formSurface(VoxelPlantBlock.shell(s,true,mask),p,cells::get));parts.put(p,new VoxelPlant.Part(p,s,b.role(),~mask&63));});
  var g=MillwheelForm.read(new VoxelPlant.Snapshot(VoxelPlant.Phase.FORMED,c,MillwheelBlock.FAMILY,Map.copyOf(parts),new VoxelPlant.Bounds(new BlockPos(-1,-r,-r),new BlockPos(wide?3:1,r,r)),Set.of()));
  if(!g.ready())throw new IllegalStateException("Invalid wheel-room specimen");
  return new Sample(Map.copyOf(cells),Map.copyOf(skin),MillwheelForm.pose(g,c),g.diameter(),g.rows().size(),g.spoons(),Math.min(5,(g.diameter()+1)/2),Math.max(1,(g.spoons()+1)/2));
 }
 private MillwheelPlan(){}
}
