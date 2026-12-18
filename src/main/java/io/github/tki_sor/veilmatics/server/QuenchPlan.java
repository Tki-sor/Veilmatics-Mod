package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;

/// These are working examples, not a compulsory footprint. The overlay is
/// extracted from the same neighbor-aware surface and immersion rule as a player build.
public final class QuenchPlan{
 public record View(Map<BlockPos,BlockState> skin,QuenchFloor.Layout floor,int[] geometry,List<BlockPos> route){}
 public static View exhibit(boolean wide){return exhibit(wide,false);}
 public static View exhibit(boolean wide,boolean railway){
  var o=BlockPos.ZERO;var m=new LinkedHashMap<BlockPos,BlockState>();m.put(o,QUENCH_TROUGH.get().defaultBlockState());m.put(o.south(),QUENCH_TROUGH.get().defaultBlockState());
  if(wide){m.put(o.west(),QUENCH_TROUGH.get().defaultBlockState());m.put(o.west().south(),QUENCH_TROUGH.get().defaultBlockState());m.put(o.south(2),QUENCH_TROUGH.get().defaultBlockState());}
  if(wide)m.put(o.west(2).south(),QUENCH_DRAIN.get().defaultBlockState().setValue(QuenchParts.Face.FACING,Direction.WEST));
  m.put(o.north(),QUENCH_APRON.get().defaultBlockState().setValue(QuenchParts.Face.FACING,Direction.NORTH));
  m.put(o.south().east(),QUENCH_MANIFOLD.get().defaultBlockState().setValue(QuenchParts.Face.FACING,Direction.EAST));
  var h=o.above(wide?2:1);m.put(h,QUENCH_HOOK.get().defaultBlockState().setValue(QuenchParts.Face.FACING,Direction.NORTH));
  if(wide){for(int i=0;i<=2;i++)m.put(o.east().above(i),PLANT_FRAME.get().defaultBlockState());}
  var saddle=o.west(2).north(2);
  if(railway){
   for(var pos:List.of(h.west(),h.west(2),h.west(2).north(),h.west(2).north(2)))m.put(pos,QUENCH_RAIL.get().defaultBlockState());
   m.put(saddle,FORGE_PICKUP.get().defaultBlockState().setValue(QuenchParts.Face.FACING,Direction.WEST));
   if(wide)for(int y=0;y<=2;y++)m.put(saddle.north().above(y),PLANT_FRAME.get().defaultBlockState());
  }
  var s=VoxelPlant.preview(h,m.get(h),p->m.getOrDefault(p,Blocks.AIR.defaultBlockState()));var f=QuenchFloor.read(s);
  if(!s.formed()||f==null||wide!=(f.ring().size()==4))throw new IllegalStateException("Unworkable quench exhibit");
  var skin=new LinkedHashMap<BlockPos,BlockState>();for(var t:s.parts().values())skin.put(t.pos(),VoxelPlant.projected(s,t,m.get(t.pos())));
  var path=new ArrayList<BlockPos>();
  if(railway){var track=ForgeTongs.Track.build(s,f);var pt=track.berths().get(saddle);if(pt==null)throw new IllegalStateException("The pickup is not on the displayed rail");while(!pt.equals(h)){path.add(pt.subtract(h));pt=track.parent().get(pt);}path.add(BlockPos.ZERO);Collections.reverse(path);}
  return new View(Map.copyOf(skin),f,f.geometry(),List.copyOf(path));
 }
 private QuenchPlan(){}
}
