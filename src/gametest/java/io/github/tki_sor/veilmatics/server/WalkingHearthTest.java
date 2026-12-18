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
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class WalkingHearthTest{
 static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","variable_walking_reheat");
 @SubscribeEvent static void fn(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,WalkingHearthTest::go));}
 @SubscribeEvent static void test(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1400,0,true)));}
 static void face(ServerLevel l,BlockPos p,Block b,Direction d){l.setBlockAndUpdate(p,b.defaultBlockState().setValue(ReheatParts.Port.FACING,d));}
 static void floor(ServerLevel l,BlockPos p){QuenchWorksTest.put(l,p,WALKING_HEARTH.get());}
 static void hood(ServerLevel l,BlockPos p){QuenchWorksTest.put(l,p.above(),SOAK_ARCH.get());}
 static void go(GameTestHelper t){
    var l=t.getLevel();var c=t.absolutePos(new BlockPos(3,4,4)).above(6);var b=c.offset(6,0,2);var hook=b.above();var store=b.south(4);var pins=new ArrayList<ChunkPos>();
    for(int x=(c.getX()-7)>>4;x<=(c.getX()+11)>>4;x++)for(int z=(c.getZ()-6)>>4;z<=(c.getZ()+10)>>4;z++){if(l.setChunkForced(x,z,true))pins.add(new ChunkPos(x,z));l.getChunk(x,z);}
    var core=new WalkingHearth[1];var bath=new QuenchBath[1];var stock=new Container[1];var coal=new Container[1];var goods=new Container[1];var quoted=new int[2];
    t.startSequence().thenWaitUntil(()->t.assertTrue(MechanicalPressBlock.active(l,c),"awake factory chunk")).thenExecute(()->{
       face(l,c,HEARTH_CHARGER.get(),NORTH);floor(l,c.south());for(int x=0;x<4;x++)floor(l,c.offset(x,0,2));hood(l,c.south(2));
       face(l,c.south(3),HEARTH_FIREBOX.get(),SOUTH);face(l,c.offset(4,0,2),HEARTH_EXIT.get(),EAST);
       stock[0]=EnginePumpTest.bin(l,c.north());coal[0]=EnginePumpTest.bin(l,c.south(4));
       stock[0].setItem(0,new ItemStack(STEPPED_SHAFT.get(),2));stock[0].setItem(1,new ItemStack(FORGED_RING.get()));stock[0].setChanged();
       QuenchWorksTest.face(l,b.west(),QUENCH_APRON.get(),WEST);QuenchWorksTest.put(l,b,QUENCH_TROUGH.get());QuenchWorksTest.put(l,b.south(),QUENCH_TROUGH.get());
       QuenchWorksTest.face(l,b.south(2),QUENCH_MANIFOLD.get(),SOUTH);EnginePumpTest.tank(l,b.south(3),NORTH);
       // The tank inlet is its real configured side, so inject from that same face.
       var p=b.south(3);var st=l.getBlockState(p);MachinePorts.resolve(l,p,st).with(MachinePorts.Role.WATER,WEST).write(l,p,st);QuenchWorksTest.pour(l,p,1500);MachinePorts.resolve(l,p,l.getBlockState(p)).with(MachinePorts.Role.WATER,NORTH).write(l,p,l.getBlockState(p));
       QuenchWorksTest.face(l,hook,QUENCH_HOOK.get(),NORTH);goods[0]=EnginePumpTest.bin(l,hook.north());
       QuenchReturnWaterTest.boiler(l,hook.above(),SOUTH);QuenchReturnWaterTest.boiler(l,c.west(),WEST);
       var v=VoxelPlant.refresh(l,c);var shape=ReheatRoute.read(v);VoxelPlant.refresh(l,hook);
       t.assertTrue(v.formed()&&shape!=null&&shape.ring()==null,"one narrow bent bed carries shafts but cannot take an intact ring");
       quoted[0]=(shape.shaft().way().size()-1)*200;core[0]=(WalkingHearth)l.getBlockEntity(c);bath[0]=(QuenchBath)l.getBlockEntity(hook);
    }).thenWaitUntil(()->t.assertValueEqual(core[0].charges(),2,"cold forgings queue behind the unfired soak hood")).thenIdle(50).thenExecute(()->{
       t.assertTrue(core[0].output()==0&&core[0].fuel()==0&&goods[0].isEmpty()&&stock[0].countItem(FORGED_RING.get())==1&&bath[0].spentWater()==0,"no coal, no invented heat; narrow bend leaves wide ring in the actual bin");
       var saved=core[0].saveWithFullMetadata(l.registryAccess());var read=(WalkingHearth)BlockEntity.loadStatic(c,l.getBlockState(c),saved,l.registryAccess());
       t.assertTrue(read!=null&&read.charges()==2&&read.work()==core[0].work(),"both physical bed positions and paid drive persist");
       coal[0].setItem(0,new ItemStack(Items.CHARCOAL));coal[0].setChanged();
    }).thenWaitUntil(()->t.assertValueEqual(goods[0].countItem(HARDENED_MANDREL.get()),2,"two cold shafts come back through the furnace and real quench")).thenExecute(()->{
       t.assertTrue(core[0].output()==2&&core[0].work()==2L*quoted[0]&&core[0].peak()>=2&&core[0].fuel()==1&&coal[0].isEmpty()&&bath[0].spentWater()==500&&bath[0].spentWork()==400,"fuel, powered strokes and the two wet lifts all reconcile");
       // Keep the firebox and drive. Place three real bed tiles and widen the
       // refractory hood; the same loaded order now fits all the way to the exit.
       for(int x=1;x<=3;x++)floor(l,c.offset(x,0,1));for(int x=0;x<2;x++)for(int z=1;z<=2;z++)hood(l,c.offset(x,0,z));
       QuenchWorksTest.put(l,b.east(),QUENCH_TROUGH.get());QuenchWorksTest.put(l,b.east().south(),QUENCH_TROUGH.get());VoxelPlant.refresh(l,hook);
       var r=ReheatRoute.read(VoxelPlant.refresh(l,c));t.assertTrue(r!=null&&r.ring()!=null,"a continuous two-tile-wide hot path now admits the stored wide ring");
       quoted[1]=(r.ring().way().size()-1)*400;
    }).thenWaitUntil(()->{if(goods[0].countItem(HARDENED_RACE.get())!=1)t.assertTrue(false,"wide reheat: in="+stock[0].getItem(1)+" active="+core[0].charges()+" paid="+core[0].work()+" handled="+core[0].output()+" water="+bath[0].liquid()+" dip="+bath[0].id()+" retired="+bath[0].spentWater());}).thenExecute(()->{
       t.assertTrue(core[0].output()==3&&core[0].work()==2L*quoted[0]+quoted[1]&&core[0].fuel()==1&&bath[0].spentWater()==1500&&bath[0].spentWork()==1000&&stock[0].isEmpty(),"no phantom fuel or forged stock, same one piece of charcoal was exhausted by four+four+eight soak steps");
       System.out.println("WALKING_REHEAT_PASS L-shaped hearth reheated two real cold shafts simultaneously; ring waited in source until the bed and hood were widened. One charcoal fired 4+4+8 soak steps, actual walking drive "+core[0].work()+" J; true wet hoist spent 1500 mB and 1000 J for two hardened mandrels and one race.");
       for(var cp:pins)l.setChunkForced(cp.x(),cp.z(),false);
    }).thenSucceed();
 }
}
