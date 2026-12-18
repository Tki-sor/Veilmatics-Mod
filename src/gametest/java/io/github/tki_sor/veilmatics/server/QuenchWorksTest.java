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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
@EventBusSubscriber(modid="veilmatics")
public final class QuenchWorksTest {
 static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","hot_forgings_in_a_widened_bath");
 @SubscribeEvent static void fn(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,QuenchWorksTest::go));}
 @SubscribeEvent static void test(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1000,0,true)));}
 static void put(ServerLevel l,BlockPos p,Block b){l.setBlockAndUpdate(p,b.defaultBlockState());}
 static void face(ServerLevel l,BlockPos p,Block b,Direction d){l.setBlockAndUpdate(p,b.defaultBlockState().setValue(QuenchParts.Face.FACING,d));}
 static void pour(ServerLevel l,BlockPos p,int mb){try(var tx=Transaction.openRoot()){var tap=l.getCapability(Capabilities.Fluid.BLOCK,p,WEST);if(tap==null||tap.insert(0,FluidResource.of(Fluids.WATER),mb,tx)!=mb)throw new AssertionError("Tank rejected actual water");tx.commit();}}
 static void go(GameTestHelper t){var l=t.getLevel();var a=t.absolutePos(new BlockPos(5,4,4)).above(6);var bed=a.south(2);var hook=bed.above();var lip=a.south();var tap=bed.south().east();var store=tap.east();var plant=hook.above().south();var pins=new ArrayList<ChunkPos>();
  var y=new GantryForgeTests.Yard[1];var b=new QuenchBath[1];var output=new Container[1];
  for(int x=(a.getX()-6)>>4;x<=(a.getX()+6)>>4;x++)for(int z=(a.getZ()-5)>>4;z<=(a.getZ()+8)>>4;z++){if(l.setChunkForced(x,z,true))pins.add(new ChunkPos(x,z));l.getChunk(x,z);}
  t.startSequence().thenWaitUntil(()->t.assertTrue(MechanicalPressBlock.active(l,a),"actual loaded forging floor")).thenExecute(()->{
    y[0]=GantryForgeTests.stand(l,a,true);face(l,lip,QUENCH_APRON.get(),NORTH);for(int i=0;i<4;i++)put(l,bed.south(i),QUENCH_TROUGH.get());face(l,tap,QUENCH_MANIFOLD.get(),EAST);face(l,hook,QUENCH_HOOK.get(),NORTH);
    output[0]=EnginePumpTest.bin(l,hook.north());EnginePumpTest.tank(l,store,WEST);pour(l,store,1000);var s=VoxelPlant.refresh(l,hook);
    t.assertTrue(s.formed()&&QuenchFloor.read(s).ring().isEmpty(),"Straight 4-cell trough holds 1 B but cannot immerse a broad ring.");b[0]=(QuenchBath)l.getBlockEntity(hook);
  }).thenWaitUntil(()->t.assertValueEqual(b[0].liquid(),1000,"one real bucket enters the working bath")).thenIdle(25).thenExecute(()->{
    t.assertTrue(y[0].motor(l).work()==0&&y[0].in().countItem(ROLLED_STEEL_SLEEVE.get())==1,"width mismatch cannot spend stock, coolant or a paid blow");
    put(l,bed.west(),QUENCH_TROUGH.get());put(l,bed.west().south(),QUENCH_TROUGH.get());
    l.removeBlock(bed.south(3),false);l.removeBlock(bed.south(2),false);var s=VoxelPlant.refresh(l,hook);
    t.assertTrue(s.formed()&&QuenchFloor.read(s).ring().size()==4&&b[0].liquid()==1000,"the same four sections are now assembled into a square beneath the hook");
  }).thenWaitUntil(()->t.assertValueEqual(b[0].spentWater(),1000L,"actually immersing the single hot ring retires one bucket of coolant")).thenIdle(32).thenExecute(()->{
    t.assertTrue(output[0].isEmpty()&&b[0].id()==2&&b[0].spentWork()==0&&b[0].liquid()==0&&ProcessBuffer.water(l,store)==0&&y[0].motor(l).products()==1,"cooled ring remains held without paid power; no duplicate or water");
    var saved=b[0].saveWithFullMetadata(l.registryAccess());var copy=(QuenchBath)BlockEntity.loadStatic(hook,l.getBlockState(hook),saved,l.registryAccess());t.assertTrue(copy!=null&&copy.id()==2&&copy.spentWater()==1000,"paid water and cooled stock survive serialization before output");
    l.setBlockAndUpdate(plant,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,NORTH));put(l,hook.above(),POWER_CABLE.get());var c=EnginePumpTest.bin(l,plant.above());var w=EnginePumpTest.bin(l,plant.south());c.setItem(0,new ItemStack(Items.COAL));w.setItem(0,new ItemStack(Items.WATER_BUCKET));w.setChanged();c.setChanged();
  }).thenWaitUntil(()->t.assertValueEqual(output[0].countItem(HARDENED_RACE.get()),1,"hoist delivers the quenched ring with real power")).thenExecute(()->{
    t.assertTrue(b[0].spentWork()==600,"a ring needs three genuine 200 J lift increments at one block of height");for(var d:List.of(WEST,EAST))put(l,a.relative(d),PLANT_FRAME.get());
    VoxelPlant.refresh(l,y[0].head());l.removeBlock(bed.west(),false);l.removeBlock(bed.west().south(),false);VoxelPlant.refresh(l,hook);
    y[0].in().setItem(0,new ItemStack(IRON_BLANK.get(),2));y[0].in().setItem(1,new ItemStack(STEEL_PLATE.get()));y[0].in().setChanged();pour(l,store,250);
  }).thenWaitUntil(()->{if(output[0].countItem(HARDENED_MANDREL.get())!=1){var forge=VoxelPlant.read(l,y[0].head());var frame=ForgeFrame.read(forge);var bath=VoxelPlant.read(l,hook);t.assertTrue(false,"narrow shaft: forge="+forge.phase()+" ring="+(frame==null?"unformed":frame.ring())+" motorJ="+y[0].motor(l).work()+" in="+y[0].in().getItem(0)+" made="+y[0].motor(l).products()+" bath="+bath.phase()+" wet="+b[0].liquid()+" used="+b[0].spentWater()+" hold="+b[0].id()+" draw="+b[0].spentWork()+" tank="+ProcessBuffer.water(l,store)+" fixture="+b[0].read(l).getString());}}).thenExecute(()->{
    t.assertTrue(output[0].countItem(HARDENED_RACE.get())==1&&b[0].spentWater()==1250&&b[0].spentWork()==800&&b[0].liquid()==0&&y[0].motor(l).products()==2&&y[0].motor(l).work()==2400&&y[0].in().isEmpty(),"water, lift and forgings exactly conserved");
    System.out.println("QUENCH_PLANT_PASS same four sections: straight full bath rejects wide ring; square 2x2 immerses forged sleeve using 1000mB actual water and 600J hoist, narrow load uses 250mB/200J. Both from full powered three-pier hot forge; no forged stock spawned. Power cut held finished ring without duplication; repeated forge energy=2400J.");for(var z:pins)l.setChunkForced(z.x(),z.z(),false);
  }).thenSucceed();
 }
}
