package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static net.minecraft.core.Direction.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.vehicle.minecart.MinecartChest;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.server.level.ServerLevel;
import java.util.*;


/// Actual A-yard fixture, parameterized by the terminal position. No camera, player, weather,
/// command, GameTestHelper, time hook or inter-stage item injection. External consumers may
/// attach a real hopper beneath the furnace. Where false, commissioningBuffers requires
/// the campus to supply real power to the four physical connection points instead.
public final class OreYardFlightLine {
 private OreYardFlightLine(){}
 public record Line(ServerLevel level,BlockPos dock,BlockPos arrival,BlockPos pit,BlockPos head,BlockPos ore,BlockPos sand,
                    BlockPos furnace,BlockPos gate,BlockPos motorCable,BlockPos terminalCable,BlockPos headCable,BlockPos rollCable){
   public void openSampleGate(){if(level.getBlockState(gate).is(Blocks.REDSTONE_BLOCK))level.removeBlock(gate,false);}
   public MinecartChest sendIron(int count){return send(Items.RAW_IRON,count);}
   public MinecartChest send(Item ore,int count){
      if(count<1||count>64 || ore!=Items.RAW_IRON && ore!=Items.RAW_COPPER)throw new IllegalArgumentException("cart load");
      if(arrival.getY()>dock.getY() && !inboundClear())throw new IllegalStateException("Clear the arrival bridge or take away an empty wagon");
      var car=new MinecartChest(EntityTypes.CHEST_MINECART,level);
      // This is a commissioning origin only. Real wagons can enter the same elevated rail from the east.
      car.setPos(Vec3.atBottomCenterOf(arrival).add(0,.08,0));car.setDeltaMovement(-.275,0,0);
      car.setItem(0,new ItemStack(ore,count));if(!level.addFreshEntity(car))throw new IllegalStateException("wagon did not enter inbound rail");return car;
   }
   public boolean parked(MinecartChest car){return car.isAlive() && car.isEmpty() && OreExchangeTracks.parked(dock,car);}
   public boolean inboundClear(){return OreExchangeTracks.inboundClear(level,dock);}
   public BlockPos productTakeoff(){return furnace.below();}
 }
 static void set(ServerLevel l, BlockPos p,Block b){l.setBlockAndUpdate(p,b.defaultBlockState());}
 static void power(ServerLevel l,BlockPos p,net.minecraft.core.Direction facing){
 var state=POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,facing).setValue(PowerAccumulatorBlock.CHARGE,1);
 l.setBlockAndUpdate(p,state);EnergyBuffer.storeJ(l,p,state,32_000);
 }

 public static Line attach(ServerLevel l,BlockPos D,boolean commissioningBuffers,boolean sampleGate,int coal){
  return attach(l,D,commissioningBuffers,sampleGate,coal,false);
 }
 public static Line attach(ServerLevel l,BlockPos D,boolean commissioningBuffers,boolean sampleGate,int coal,boolean exchange){
  if(coal<0||coal>64)throw new IllegalArgumentException("furnace fuel");
  var R=D.east();var B=R.below();var DRIVE=B.south();var PIT=B.north().below();
  var BOOT=PIT.north();var TOP=BOOT.above(4);var CHUTE_POS=TOP.east();var FEED=CHUTE_POS.below();var ROLL=FEED.below();var MILL=ROLL.north();var ORE=ROLL.east();var SAND=ROLL.below();
  var HOPPER=ORE.below();var FURNACE=HOPPER.below();var GATE=HOPPER.east();
  // No clearance fill: leave transport corridors and nearby campus branches intact.
  var apron=D.below(4);
  for(int x=-3;x<8;x++)for(int z=-5;z<=4;z++){var p=apron.offset(x,0,z);if(l.isEmptyBlock(p))set(l,p,MILL_FLOOR.get());}
  for(int x=0;x<=6;x++)for(int y=1;y<=2;y++){var p=apron.offset(x,y,0);if(l.isEmptyBlock(p))set(l,p,MILL_FLOOR.get());}
  for(var p:List.of(apron.offset(-2,1,0),apron.offset(-1,1,0),apron.offset(-1,2,0),apron.offset(1,1,-2)))if(l.isEmptyBlock(p))set(l,p,MILL_FLOOR.get());
  for(var p:List.of(D.below(),B.east()))l.setBlockAndUpdate(p,TIPPLER_RING.get().defaultBlockState().setValue(TipplerPart.FACE,EAST));
  l.setBlockAndUpdate(B,TIPPLER_CRADLE.get().defaultBlockState().setValue(TipplerPart.FACE,EAST));
  l.setBlockAndUpdate(DRIVE,TIPPLER_DRIVE.get().defaultBlockState().setValue(TipplerPart.FACE,NORTH));
  BlockPos inlet;
  if(exchange) inlet=OreExchangeTracks.lay(l,D); else {
  for(int i=0;i<6;i++){
    if(i>1)set(l,R.east(i).below(),MILL_FLOOR.get());
    l.setBlockAndUpdate(R.east(i),Blocks.RAIL.defaultBlockState().setValue(RailBlock.SHAPE,RailShape.EAST_WEST));
  }
  for(int i:new int[]{4,5})l.setBlockAndUpdate(R.east(i),Blocks.POWERED_RAIL.defaultBlockState().setValue(PoweredRailBlock.SHAPE,RailShape.EAST_WEST)); // unpowered arrival brake for the original empty cart
   inlet=R.east(2);
  }
  set(l,PIT,WORKS_CRATE.get());l.setBlockAndUpdate(D,SHUTTLE_DOCK.get().defaultBlockState().setValue(ShuttleDockBlock.FACING,EAST));
  var station=(ShuttleDockEntity)l.getBlockEntity(D);station.prime(0,false,null);
  set(l,D.north(),POWER_CABLE.get());set(l,DRIVE.south(),POWER_CABLE.get());
  if(commissioningBuffers){power(l,DRIVE.south(2),NORTH);power(l,D.north(2),SOUTH);}
  l.setBlockAndUpdate(BOOT,BUCKET_BOOT.get().defaultBlockState().setValue(PalletFrameBlock.FACE,SOUTH));
  for(int k=1;k<4;k++)set(l,BOOT.above(k),BUCKET_CHAIN_SECTION.get());
  l.setBlockAndUpdate(TOP,BUCKET_ELEVATOR_HEAD.get().defaultBlockState().setValue(PalletFrameBlock.FACE,EAST));if(commissioningBuffers)power(l,TOP.west(),EAST);else set(l,TOP.west(),POWER_CABLE.get());
  set(l,CHUTE_POS,CHUTE.get());set(l,FEED,Blocks.BARREL);set(l,MILL,ORE_CRUSHER.get());if(commissioningBuffers)power(l,MILL.west(),EAST);else set(l,MILL.west(),POWER_CABLE.get());
  l.setBlockAndUpdate(ROLL,CRUSHER_ROLL.get().defaultBlockState().setValue(CrusherRollBlock.FACING,NORTH));
  var mb=l.getBlockState(MILL);var mp=MachinePorts.resolve(l,MILL,mb).with(POWER,WEST);if(!mp.holds(l,MILL,mb))mp.write(l,MILL,mb);
  var rb=l.getBlockState(ROLL);var rp=MachinePorts.resolve(l,ROLL,rb).with(MachinePorts.Role.FEED,UP).with(PRODUCT,EAST).with(BYPRODUCT,DOWN);if(!rp.holds(l,ROLL,rb))rp.write(l,ROLL,rb);
  if(sampleGate)set(l,GATE,Blocks.REDSTONE_BLOCK);set(l,FURNACE,Blocks.BLAST_FURNACE);
  if(coal>0)((Container)l.getBlockEntity(FURNACE)).setItem(1,new ItemStack(Items.COAL,coal));
  set(l,HOPPER,Blocks.HOPPER);set(l,ORE,Blocks.BARREL);set(l,SAND,Blocks.BARREL);

  return new Line(l,D.immutable(),inlet,PIT,TOP,ORE,SAND,FURNACE,GATE,DRIVE.south(),D.north(),TOP.west(),MILL.west());
 }
}
