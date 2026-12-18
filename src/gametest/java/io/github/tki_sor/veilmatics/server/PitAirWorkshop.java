package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.GearboxWorksTests.*;
import static net.minecraft.core.Direction.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
@EventBusSubscriber(modid="veilmatics")
public final class PitAirWorkshop {
 static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","pneumatic_pit_freight");
 @SubscribeEvent static void fn(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,PitAirWorkshop::yard));}
 @SubscribeEvent static void test(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),2700,0,true)));}
 static BlockPos site(ServerLevel l,BlockPos p){int cx=DeepLodes.cell(p.getX()),cz=DeepLodes.cell(p.getZ());
  for(int r=0;r<9;r++)for(int i=-r;i<=r;i++)for(int j=-r;j<=r;j++)if(Math.max(Math.abs(i),Math.abs(j))==r){var q=new BlockPos(64*(cx+i)+54,218,64*(cz+j)+52);if(DeepLodes.at(l.getSeed(),q.getX(),q.getZ()).present())return q;}throw new IllegalStateException("No natural deposit in survey area");}
 static Container store(ServerLevel l,BlockPos p){return (Container)l.getBlockEntity(p);}
 static void yard(GameTestHelper t){
  var l=t.getLevel();var p=site(l,t.absolutePos(BlockPos.ZERO));var well=p.south();var coalFire=well.south(2);var seam=p.below().north(2);var dump=p.above(2).east(2);
  var kind=DeepLodes.at(l.getSeed(),seam.getX(),seam.getZ());var ore=kind.material()==DeepLodes.Material.COPPER?Items.RAW_COPPER:Items.RAW_IRON;
  var high=p.above(2).west(2);var low=p.below().west(2);var A=high.west();var H=A.north();var compressor=H.west();
  var B=low.below();var remote=B.south();var out=remote.south();var mill=out.south(2);var generation=compressor.west(2);var tank=generation.above();
  int x=p.getX()>>4,z=p.getZ()>>4;var forced=new ArrayList<net.minecraft.world.level.ChunkPos>();
  for(int dx=-1;dx<2;dx++)for(int dz=-1;dz<2;dz++){if(l.setChunkForced(x+dx,z+dz,true))forced.add(new net.minecraft.world.level.ChunkPos(x+dx,z+dz));l.getChunk(x+dx,z+dz);}
  int[] initial={0};boolean[] inFlight={false};
  t.startSequence().thenWaitUntil(()->t.assertTrue(MechanicalPressBlock.active(l,p),"workroom loaded")).thenExecute(()->{
   initial[0]=DeepLodeReserves.remaining(l,seam);
   put(l,p,SHAFT_COLLAR.get());put(l,p.above(),SKIP_GUIDE.get());put(l,p.above(2),HEAD_SHEAVE.get());l.setBlockAndUpdate(dump.west(),ORE_TIPPLER.get().defaultBlockState().setValue(PitWorks.Tippler.FACE,EAST));barrel(l,dump);
   put(l,p.below(),MINE_GALLERY.get());l.setBlockAndUpdate(p.below().north(),ORE_DRAWBELL.get().defaultBlockState().setValue(MineDrifts.Drawbell.FACE,NORTH));put(l,seam,Blocks.STONE);
   var landing=COUNTERCAGE_DOCK.get().defaultBlockState().setValue(PitBackhaul.FACE,WEST);l.setBlockAndUpdate(high.east(),landing);l.setBlockAndUpdate(low.east(),landing);barrel(l,high);barrel(l,low);
   put(l,well,PIT_WINDER.get());put(l,well.south(),POWER_CABLE.get());l.setBlockAndUpdate(coalFire,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,NORTH));
   var boilerFuel=barrel(l,coalFire.above());var boilerWater=barrel(l,coalFire.south());boilerWater.setItem(0,new ItemStack(Items.WATER_BUCKET));boilerWater.setChanged();
   var pgraph=VoxelPlant.refresh(l,well);t.assertTrue(pgraph.formed()&&PitWorks.survey(pgraph).getFirst().returnDocks().size()==1,"surface mine and real return cage reach tunnel");
   l.setBlockAndUpdate(A,AIR_BOTTLE_DOCK.get().defaultBlockState().setValue(PneumaticBlock.Dock.FACING,EAST));var shells=barrel(l,A.above());shells.setItem(0,new ItemStack(EMPTY_CANISTER.get()));shells.setChanged();
   put(l,H,AIR_MANIFOLD.get());put(l,H.above(),AIR_RECEIVER.get());port(l,compressor,PISTON_COMPRESSOR.get(),WEST);shaft(l,compressor.west(),Direction.Axis.X);
   put(l,generation,HEAD_RUNNER.get());var water=l.getBlockState(generation);MachinePorts.resolve(l,generation,water).with(MachinePorts.Role.PRODUCT,NORTH).with(MachinePorts.Role.POWER_OUT,EAST).write(l,generation,water);
   put(l,tank,SURGE_TANK.get());for(int i=1;i<=4;i++)put(l,tank.above(i),RISER_GLASS.get());
   put(l,generation.north(2),ELECTROLYSIS_CELL.get());var state=l.getBlockState(generation.north(2));MachinePorts.resolve(l,generation.north(2),state).with(MachinePorts.Role.MEDIUM,SOUTH).write(l,generation.north(2),state);put(l,generation.north(),FLUID_PIPE.get());fill(t,tank,DOWN,48000);
   l.setBlockAndUpdate(B,AIR_BOTTLE_DOCK.get().defaultBlockState().setValue(PneumaticBlock.Dock.FACING,NORTH).setValue(PneumaticBlock.Dock.DECANT,true));barrel(l,B.north());
   put(l,remote,AIR_MANIFOLD.get());put(l,remote.above(),AIR_RECEIVER.get());port(l,out,AIR_EXPANDER.get(),SOUTH);var supply=shop(l,out,SOUTH)[0];supply.setItem(0,new ItemStack(COPPER_STRIP.get(),4));supply.setChanged();
   t.assertTrue(VoxelPlant.refresh(l,H).formed()&&VoxelPlant.refresh(l,remote).formed(),"independent air sites and only surface water power");
  }).thenWaitUntil(()->t.assertValueEqual(store(l,high).countItem(COMPRESSED_AIR_FLASK.get()),1,"surface hydraulics filled the physical flask"))
  .thenExecuteAfter(32,()->{
   t.assertTrue(store(l,low).isEmpty()&&store(l,dump).isEmpty()&&store(l,mill.east()).isEmpty(),"an idle ore skip cannot send material or run the mine workshop");
   var f=store(l,coalFire.above());f.setItem(0,new ItemStack(Items.COAL));f.setChanged();
  }).thenWaitUntil(()->{var state=ProcessBuffer.get(l,p,false);if(state!=null&&state.pitCargo!=null&&state.pitCargo.item.is(COMPRESSED_AIR_FLASK.get()))inFlight[0]=true;t.assertTrue(inFlight[0],"a real ore haul picks up the surface-charged canister");})
  .thenWaitUntil(()->t.assertValueEqual(store(l,mill.east()).countItem(COPPER_WIRE.get()),6,"physical underground motor drives the mill with a shipped canister only"))
  .thenExecuteAfter(35,()->{
   int mined=store(l,dump).countItem(ore);int used=48000-ProcessBuffer.get(l,tank,false).stock(l);
   t.assertTrue(mined>=kind.grade()&&DeepLodeReserves.remaining(l,seam)==initial[0]-mined,"finite deposit paid for all actual unloading");
   t.assertTrue(store(l,coalFire.above()).isEmpty()&&store(l,coalFire.south()).countItem(Items.BUCKET)==1,"real coal and one water bucket ran the hoist");
   t.assertTrue(used==4000&&store(l,A.above()).isEmpty()&&store(l,high).isEmpty()&&store(l,low).isEmpty()&&store(l,B.north()).countItem(EMPTY_CANISTER.get())==1,"one empty shell remaining underground, no consumable duplication");
   t.assertValueEqual(store(l,mill.west()).countItem(COPPER_STRIP.get()),1,"only three strips milled");System.out.println("PIT_AIR_PASS: actual ore="+mined+", surface water="+used+"mB, 1 coal + 1 boiler bucket; mine actually lowered 1 full canister, underground workshop 6 copper wire and 1 returned empty shell, no underground power lead.");
   for(var c:forced)l.setChunkForced(c.x(),c.z(),false);
  }).thenSucceed();}
}
