package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import java.util.ArrayList;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
@EventBusSubscriber(modid="veilmatics")
public final class EnginePumpTest{
 static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","steam_pumping_station");
 @SubscribeEvent static void fn(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,EnginePumpTest::run));}
 @SubscribeEvent static void test(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","press_test"),440,0,true)));}
 static void tank(ServerLevel l,BlockPos pos,Direction face){var st=SURGE_TANK.get().defaultBlockState();l.setBlockAndUpdate(pos,st);MachinePorts.resolve(l,pos,st).with(MachinePorts.Role.WATER,face).write(l,pos,st);}
 static Container bin(ServerLevel l,BlockPos p){l.setBlockAndUpdate(p,Blocks.BARREL.defaultBlockState());return (Container)l.getBlockEntity(p);}
 static void run(GameTestHelper t){
  var l=t.getLevel();var c=t.absolutePos(new BlockPos(5,4,5)).above(6);var p=c.east().south(2);var lower=p.below();var upper=p.above(5);var boiler=c.north(2);var pin=new ArrayList<ChunkPos>();
  for(int x=(c.getX()-4)>>4;x<=(c.getX()+4)>>4;x++)for(int z=(c.getZ()-4)>>4;z<=(c.getZ()+4)>>4;z++){if(l.setChunkForced(x,z,true))pin.add(new ChunkPos(x,z));l.getChunk(x,z);}
  t.startSequence().thenWaitUntil(()->t.assertTrue(MechanicalPressBlock.active(l,c),"pumping station in loaded chunks")).thenExecute(()->{
   EngineHallLayout.sample(false).raw().forEach((q,s)->l.setBlockAndUpdate(c.offset(q),s));
   l.setBlockAndUpdate(c.west(),Blocks.AIR.defaultBlockState());l.setBlockAndUpdate(c.east().south(),CROSSHEAD_GUIDE.get().defaultBlockState().setValue(EngineHouseBlock.Axial.AXIS,Axis.Z));
   l.setBlockAndUpdate(p,CROSSHEAD_PUMP.get().defaultBlockState().setValue(EnginePumpBlock.ROD,NORTH).setValue(EnginePumpBlock.VALVES,1));
   var shape=VoxelPlant.refresh(l,c);var e=EngineShaft.core(l,shape);t.assertTrue(e!=null&&e.works.shafts().isEmpty()&&e.works.waterEnds().size()==1,"a power cylinder and axial water end form without an output bearing");
   tank(l,lower,UP);tank(l,upper,DOWN);for(int n=1;n<5;n++)l.setBlockAndUpdate(p.above(n),FLUID_PIPE.get().defaultBlockState());
   var feed=l.getCapability(Capabilities.Fluid.BLOCK,lower,UP);t.assertTrue(feed!=null,"real water tank can accept a metered load");
   try(var tr=Transaction.openRoot()){t.assertValueEqual(feed.insert(0,FluidResource.of(Fluids.WATER),1200,tr),1200,"one finite measured water stock");tr.commit();}
   l.setBlockAndUpdate(boiler,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,SOUTH));var f=bin(l,boiler.above());var w=bin(l,boiler.north());f.setItem(0,new ItemStack(Items.COAL));w.setItem(0,new ItemStack(Items.WATER_BUCKET));f.setChanged();w.setChanged();
  }).thenIdle(42).thenExecute(()->{
   t.assertValueEqual(ProcessBuffer.water(l,upper),0,"sideways checks cannot fill the overhead tank");var f=(Container)l.getBlockEntity(boiler.above());t.assertValueEqual(f.countItem(Items.COAL),1,"no steam drawn for the disconnected line");l.setBlockAndUpdate(p,l.getBlockState(p).setValue(EnginePumpBlock.VALVES,0));VoxelPlant.refresh(l,p);
  }).thenWaitUntil(()->t.assertValueEqual(ProcessBuffer.water(l,upper),1200,"all 1200 mB reach a five-block riser")).thenExecute(()->{
   var e=EngineShaft.core(l,VoxelPlant.read(l,c));t.assertTrue(e!=null,"same machine still formed");t.assertValueEqual(ProcessBuffer.water(l,lower),0,"nothing remains at intake");t.assertValueEqual(e.pumped,1200L,"every recorded stroke delivered water");t.assertValueEqual(e.usedTeeth()*200-e.pumpCredit,3600L,"three actual joules paid per mB of delivered water");t.assertValueEqual(e.stored(),1400,"one wet 5kJ admission, all remaining shaft credit retained");t.assertValueEqual(((Container)l.getBlockEntity(boiler.north())).countItem(Items.BUCKET),1,"real boiler water vessel returned");
   System.out.println("ENGINE_PUMP_PASS self-built single-cylinder steam pump: 1200 mB lifted 5 blocks; 3600 J charged for water, 1400 J unspent steam. Wrong valves did not open boiler or move water.");for(var z:pin)l.setChunkForced(z.x(),z.z(),false);
  }).thenSucceed();
 }
}
