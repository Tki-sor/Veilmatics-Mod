package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.vehicle.minecart.MinecartChest;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.AABB;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

/// A gravity-fed arrival viaduct and an isolated empty-wagon throat. The two return
/// pockets are selected by the first parked wagon's *real vanilla detector rail*.
/// No cart identity/state rewriting, timer, teleport, or tick service is involved.
public final class OreExchangeTracks {
 private OreExchangeTracks(){}
 private static BlockPos throat(BlockPos dock){return dock.east(7);}
 public static BlockPos pocket(BlockPos dock,Direction side){return throat(dock).relative(side).east(3);}
 private static AABB region(BlockPos a,BlockPos b){return new AABB(Math.min(a.getX(),b.getX()),Math.min(a.getY(),b.getY()),Math.min(a.getZ(),b.getZ()),Math.max(a.getX(),b.getX())+1,Math.max(a.getY(),b.getY())+1,Math.max(a.getZ(),b.getZ())+1);}
 static boolean parked(BlockPos dock,MinecartChest wagon){
   for(var d:new Direction[]{Direction.NORTH,Direction.SOUTH})
     if(region(pocket(dock,d),pocket(dock,d)).inflate(.12,0,.04).contains(wagon.position()) && wagon.getDeltaMovement().horizontalDistanceSqr() < .0036)return true;
   return false;
 }
 static boolean inboundClear(ServerLevel l,BlockPos dock){
   // Capacity belongs to two visible, finite pockets; never spawn a third unpaid replacement.
   var atTerminal=l.getEntitiesOfClass(MinecartChest.class,region(dock,dock.east(12).above(3)).inflate(.1,0,1.15),e->true);
   if(atTerminal.size()>=2 || atTerminal.stream().anyMatch(w->!parked(dock,w)))return false;
   for(var d:new Direction[]{Direction.NORTH,Direction.SOUTH}){
     var p=pocket(dock,d);
     if(l.getEntitiesOfClass(MinecartChest.class,region(p.west(),p),e->true).isEmpty())
       return l.getEntitiesOfClass(MinecartChest.class,region(dock.east(8).above(3),dock.east(12).above(3)),e->true).isEmpty()
         && l.getEntitiesOfClass(MinecartChest.class,region(dock.east(),dock.east(6)),e->true).isEmpty();
   }
   return false;
 }
 private static void fit(ServerLevel l, BlockPos p, BlockState s){
   if(l.getBlockState(p).equals(s))return;
   if(!l.isEmptyBlock(p))throw new IllegalStateException("Return siding cannot replace "+l.getBlockState(p)+" at "+p);
   l.setBlockAndUpdate(p,s);
 }
 private static void pad(ServerLevel l,BlockPos p){
   if(l.isEmptyBlock(p))fit(l,p,MILL_FLOOR.get().defaultBlockState());
   if(!Block.canSupportRigidBlock(l,p))throw new IllegalStateException("Rail needs a firm support at "+p);
 }
 private static void straight(ServerLevel l,BlockPos p){
   fit(l,p,Blocks.RAIL.defaultBlockState().setValue(RailBlock.SHAPE,RailShape.EAST_WEST));
 }
 private static void boost(ServerLevel l,BlockPos p){
   fit(l,p.below(),Blocks.REDSTONE_BLOCK.defaultBlockState());
   fit(l,p,Blocks.POWERED_RAIL.defaultBlockState().setValue(PoweredRailBlock.SHAPE,RailShape.EAST_WEST));
 }
 public static BlockPos lay(ServerLevel l,BlockPos d){
   var j=throat(d);
   // The ore area's iron belt crosses below x=9. Lay a thin track deck, never a pier through that belt.
   for(int x=1;x<=7;x++){
     var p=d.east(x);
     if(x==4){boost(l,p);continue;}
     if(x>2)pad(l,p.below());
     if(x<7)straight(l,p);
   }
   for(var side:new Direction[]{Direction.NORTH,Direction.SOUTH}){
     var corner=j.relative(side); var bend=side==Direction.NORTH?RailShape.SOUTH_EAST:RailShape.NORTH_EAST;
     for(int i=0;i<=3;i++)pad(l,corner.east(i).below());
     fit(l,corner,Blocks.RAIL.defaultBlockState().setValue(RailBlock.SHAPE,bend));
     for(int i=1;i<=3;i++)straight(l,corner.east(i));
     pad(l,corner.east(4).below());fit(l,corner.east(4),Blocks.REDSTONE_LAMP.defaultBlockState());
   }
   fit(l,j,Blocks.RAIL.defaultBlockState().setValue(RailBlock.SHAPE,RailShape.NORTH_WEST));
   for(int i=1;i<=3;i++){var w=j.east(i);pad(l,w.below());fit(l,w,Blocks.REDSTONE_WIRE.defaultBlockState());}
   var shape=l.getBlockState(j).getValue(RailBlock.SHAPE);
   if(shape!=RailShape.NORTH_WEST && shape!=RailShape.SOUTH_WEST)throw new IllegalStateException("Return points unavailable "+shape+" "+j);
   var first=pocket(d,shape==RailShape.NORTH_WEST?Direction.NORTH:Direction.SOUTH);
   // Only the primary pocket drives the points. Taking that cart home automatically reopens it.
   l.setBlockAndUpdate(first,Blocks.DETECTOR_RAIL.defaultBlockState().setValue(DetectorRailBlock.SHAPE,RailShape.EAST_WEST));
   // Three levels of elevation give both tracks working clearance. The incoming wagon
   // rolls off the rail lip and drops onto the westbound approach; returning empties pass underneath.
   for(int x=8;x<=12;x++){
     var high=d.east(x).above(3);
     if(x==9 || x==10){boost(l,high);continue;}
     pad(l,high.below());straight(l,high);
   }
   return d.east(12).above(3);
 }
}
