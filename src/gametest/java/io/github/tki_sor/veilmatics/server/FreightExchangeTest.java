package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class FreightExchangeTest{
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","weighed_lock_backhaul");
    @SubscribeEvent public static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,FreightExchangeTest::run));}
    @SubscribeEvent public static void cases(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
        new TestData<>(e.registerEnvironment(ID),Level.OVERWORLD,Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1800,0,true,Rotation.NONE,false,1,1,true,2)));}
    static void run(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(8,10,8));var forced=new ArrayList<ChunkPos>();
        for(int x=(p.getX()-8)>>4;x<=(p.getX()+8)>>4;x++)for(int z=(p.getZ()-8)>>4;z<=(p.getZ()+8)>>4;z++){if(l.setChunkForced(x,z,true))forced.add(new ChunkPos(x,z));l.getChunk(x,z);}
        var r=CanalLiftTest.build(l,p,false);var scale=r.low().below();CanalLiftTest.put(l,scale,LOCK_WEIGHBRIDGE.get().defaultBlockState());
        var returnLow=p.east();var returnHigh=returnLow.above(r.rise());CanalLiftTest.add(l,returnLow,LOCK_RETURN_DOCK.get(),EAST);CanalLiftTest.add(l,returnHigh,LOCK_RETURN_DOCK.get(),EAST);
        var returnFeed=returnHigh.east();var returnSink=returnLow.east();CanalLiftTest.put(l,returnFeed,Blocks.BARREL.defaultBlockState());CanalLiftTest.put(l,returnSink,Blocks.STONE.defaultBlockState());
        var returns=(Container)l.getBlockEntity(returnFeed);returns.setItem(0,new ItemStack(Items.BUCKET,2));
        ((Container)l.getBlockEntity(r.bin())).clearContent();CanalLiftTest.put(l,r.bin(),BELT.get().defaultBlockState().setValue(TransportBlock.FACING,NORTH));
        var feeder=r.bin().south();CanalLiftTest.put(l,feeder,Blocks.BARREL.defaultBlockState());var box=(Container)l.getBlockEntity(feeder);box.setItem(0,new ItemStack(Items.COPPER_INGOT));
        VoxelPlant.refresh(l,r.core());
        t.startSequence().thenWaitUntil(()->t.assertTrue(PowerCableBlock.activePosition(l,r.core()),"wait for loaded shaft"))
          .thenExecute(()->{var layout=LockCourses.find(VoxelPlant.read(l,r.core()));t.assertTrue(layout!=null&&layout.backLow()!=null&&scale.equals(layout.weighbridge()),"physical shores and lower weighbridge");t.assertValueEqual(AqueductGameTest.fill(l,r.faucet(),WEST,2000,true),2000,"two buckets of real headwater");})
          .thenWaitUntil(()->t.assertTrue(r.lift(l).cargo().getCount()==1,"first single belt parcel reaches weighbridge: "+r.lift(l).status().getString()+", source "+r.source(l)))
          .thenIdle(35).thenExecute(()->{t.assertTrue(r.lift(l).water()==0&&r.source(l)==2000&&box.isEmpty(),"single parcel held without spending water");box.setItem(0,new ItemStack(Items.COPPER_INGOT,3));})
          .thenWaitUntil(()->t.assertTrue(r.items(l,r.received())==4&&r.lift(l).water()==0&&r.lift(l).cargo().is(Items.BUCKET)&&r.lift(l).cargo().getCount()==2,
                      "four copper up, two genuine return buckets down: delivered "+r.items(l,r.received())+" return "+r.lift(l).cargo().getCount()+" wet "+r.lift(l).water()+" "+r.lift(l).status().getString()))
          .thenIdle(35).thenExecute(()->{t.assertTrue(returns.isEmpty()&&r.lift(l).cargo().getCount()==2&&r.items(l,r.received())==4,"blocked lower shore holds actual separate return freight");CanalLiftTest.put(l,returnSink,Blocks.BARREL.defaultBlockState());})
          .thenWaitUntil(()->t.assertTrue(((Container)l.getBlockEntity(returnSink)).countItem(Items.BUCKET)==2&&r.lift(l).cargo().isEmpty()&&r.remainder(l)==2000,"return receipt and all spent water: "+r.remainder(l)))
          .thenExecute(()->{t.assertTrue(r.source(l)==0&&r.items(l,r.received())==4,"no second headwater charge and no copper backfed into the return");for(var c:forced)l.setChunkForced(c.x(),c.z(),false);System.out.println("LOCK_EXCHANGE_PASS weighedBelt=1+3 partialLotWait=true forward=4copper return=2buckets blockedRetained=true headwater=2000 tailrace=2000");t.succeed();});
    }
}
