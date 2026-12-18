package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class ForgeTravelTest{
 static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","carry_a_hot_forging_around_a_corner");
 @SubscribeEvent static void a(RegisterEvent e){e.register(Registries.TEST_FUNCTION,b->b.register(ID,ForgeTravelTest::go));}
 @SubscribeEvent static void b(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1800,0,true)));}
 static void go(GameTestHelper t){
  var l=t.getLevel();var a=t.absolutePos(new BlockPos(5,4,4)).above(7);var pick=a.south();var bed=a.south(4).east(3);var hook=bed.above();var store=bed.south().east(2);
  var cart=new QuenchBath[1];var y=new GantryForgeTests.Yard[1];var out=new Container[1];var pins=new ArrayList<ChunkPos>();
  for(int x=(a.getX()-5)>>4;x<=(a.getX()+10)>>4;x++)for(int z=(a.getZ()-5)>>4;z<=(a.getZ()+8)>>4;z++){if(l.setChunkForced(x,z,true))pins.add(new ChunkPos(x,z));l.getChunk(x,z);}
  t.startSequence().thenWaitUntil(()->t.assertTrue(MechanicalPressBlock.active(l,a)&&MechanicalPressBlock.active(l,hook),"loaded works")).thenExecute(()->{
   y[0]=GantryForgeTests.stand(l,a,false);QuenchWorksTest.face(l,pick,FORGE_PICKUP.get(),NORTH);
   QuenchWorksTest.put(l,bed,QUENCH_TROUGH.get());QuenchWorksTest.put(l,bed.south(),QUENCH_TROUGH.get());QuenchWorksTest.face(l,bed.south().east(),QUENCH_MANIFOLD.get(),EAST);
   QuenchWorksTest.face(l,hook,QUENCH_HOOK.get(),EAST);
   // Three cells across, then three to the saddle beneath the last beam.
   for(int dz=1;dz<=4;dz++)QuenchWorksTest.put(l,a.above().south(dz),QUENCH_RAIL.get());
   for(int dx=1;dx<=2;dx++)QuenchWorksTest.put(l,a.above().south(4).east(dx),QUENCH_RAIL.get());
   EnginePumpTest.tank(l,store,WEST);QuenchWorksTest.pour(l,store,500);out[0]=EnginePumpTest.bin(l,hook.east());
   var gen=hook.above().south();l.setBlockAndUpdate(gen,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,NORTH));
   QuenchWorksTest.put(l,hook.above(),POWER_CABLE.get());var coal=EnginePumpTest.bin(l,gen.above());coal.setItem(0,new ItemStack(Items.COAL));coal.setChanged();var w=EnginePumpTest.bin(l,gen.south());w.setItem(0,new ItemStack(Items.WATER_BUCKET));w.setChanged();
   var snap=VoxelPlant.refresh(l,hook);cart[0]=(QuenchBath)l.getBlockEntity(hook);var fl=QuenchFloor.read(snap);
   t.assertTrue(snap.formed()&&fl!=null&&ForgeTongs.Track.build(snap,fl).berths().containsKey(pick),"six real rail cells form a bent run from the dock to the anvil with no special direct apron");
  }).thenWaitUntil(()->{var b=cart[0];t.assertTrue(out[0].countItem(HARDENED_MANDREL.get())==1,"first hot delivery; forge="+y[0].motor(l).products()+", water="+b.liquid()+", carry="+b.tongs.cargo+" at="+b.tongs.at+", cart work="+b.tongs.spent+", empty="+b.tongs.emptySteps+", loaded="+b.tongs.loadSteps+", dip="+b.spentWater());}).thenExecute(()->{
   var b=cart[0];t.assertTrue(b.tongs.emptySteps==6&&b.tongs.loadSteps==6&&b.tongs.spent==2400&&b.spentWork()==200&&b.spentWater()==250&&b.liquid()==250,"six paid hops each way; 250mB quench and 200J separate hoist");
   y[0].in().setItem(0,new ItemStack(IRON_BLANK.get(),2));y[0].in().setItem(1,new ItemStack(STEEL_PLATE.get()));y[0].in().setChanged();
  }).thenWaitUntil(()->t.assertTrue(cart[0].tongs.cargo==1&&cart[0].tongs.at!=null&&!cart[0].tongs.at.equals(hook),"second hot forging physically suspended away from bath")).thenExecute(()->{
   l.removeBlock(hook.above(),false);var b=cart[0];var n=b.saveWithFullMetadata(l.registryAccess());var copy=(QuenchBath)BlockEntity.loadStatic(hook,l.getBlockState(hook),n,l.registryAccess());t.assertTrue(copy!=null&&copy.tongs.cargo==1&&copy.tongs.at.equals(b.tongs.at)&&copy.tongs.deadline==b.tongs.deadline&&copy.tongs.spent==b.tongs.spent,"load, cell, cooling deadline and actual cost persist");
  }).thenIdle(380).thenExecute(()->{
   var b=cart[0];t.assertTrue(b.tongs.cargo==1&&l.getGameTime()>b.tongs.deadline&&out[0].countItem(HARDENED_MANDREL.get())==1&&b.spentWater()==250,"unpowered tongs hold stock; cooling does not quench it for free");
   QuenchWorksTest.put(l,hook.above(),POWER_CABLE.get());
  }).thenWaitUntil(()->{var b=cart[0];t.assertTrue(out[0].countItem(STEPPED_SHAFT.get())==1,"cold shaft transferred unchanged; trolley at "+b.tongs.at+" cargo="+b.tongs.cargo+" empty/loaded="+b.tongs.emptySteps+"/"+b.tongs.loadSteps);}).thenExecute(()->{
   var b=cart[0];t.assertTrue(out[0].countItem(HARDENED_MANDREL.get())==1&&b.tongs.spent==4800&&b.tongs.emptySteps==12&&b.tongs.loadSteps==12&&b.spentWater()==250&&b.spentWork()==200&&b.liquid()==250&&y[0].motor(l).products()==2&&y[0].in().isEmpty(),"two whole track cycles conserve both pieces, water and paid mechanical work");
   System.out.println("TONGS_PASS real open gantry -> six-cell bent traveling tongs -> open quench. Two paid empty round trips + two loaded paths: 12 empty + 12 loaded steps, 4800J. First real shaft hardened with 250mB+200J, second cooled in a 380-tick power cut and returned unchanged, 250mB remained.");for(var c:pins)l.setChunkForced(c.x(),c.z(),false);
  }).thenSucceed();
 }
}
