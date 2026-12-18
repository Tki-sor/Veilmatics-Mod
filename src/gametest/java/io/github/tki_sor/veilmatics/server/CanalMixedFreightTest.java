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
public final class CanalMixedFreightTest{
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","lock_mixed_belt");
    @SubscribeEvent public static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,CanalMixedFreightTest::run));}
    @SubscribeEvent public static void cases(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Level.OVERWORLD,Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1500,0,true,Rotation.NONE,false,1,1,true,2)));}
    static void run(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(9,10,9));var forced=new ArrayList<ChunkPos>();for(int x=(p.getX()-8)>>4;x<=(p.getX()+8)>>4;x++)for(int z=(p.getZ()-8)>>4;z<=(p.getZ()+8)>>4;z++){if(l.setChunkForced(x,z,true))forced.add(new ChunkPos(x,z));l.getChunk(x,z);}
        var a=CanalLiftTest.build(l,p,false);var scale=a.low().below();CanalLiftTest.put(l,scale,LOCK_WEIGHBRIDGE.get().defaultBlockState());((Container)l.getBlockEntity(a.bin())).clearContent();
        CanalLiftTest.put(l,a.bin(),BELT.get().defaultBlockState().setValue(TransportBlock.FACING,NORTH));var feed=a.bin().south();CanalLiftTest.put(l,feed,Blocks.BARREL.defaultBlockState());var supply=(Container)l.getBlockEntity(feed);var upper=(Container)l.getBlockEntity(a.received());supply.setItem(0,new ItemStack(Items.COPPER_INGOT));VoxelPlant.refresh(l,a.core());
        t.startSequence().thenWaitUntil(()->t.assertTrue(PowerCableBlock.activePosition(l,a.core()),"factory ready"))
          .thenExecute(()->t.assertValueEqual(AqueductGameTest.fill(l,a.faucet(),WEST,4000,true),4000,"finite headwater for two distinct batches"))
          .thenWaitUntil(()->t.assertTrue(a.lift(l).cargo().is(Items.COPPER_INGOT)&&a.lift(l).water()==0,"first copper sits on its real platform"))
          .thenIdle(25).thenExecute(()->{t.assertTrue(a.source(l)==4000&&a.lift(l).water()==0,"idle never dispatched a short lot");supply.setItem(0,new ItemStack(Items.LAPIS_LAZULI,3));})
          .thenWaitUntil(()->t.assertTrue(upper.countItem(Items.COPPER_INGOT)==1&&a.lift(l).cargo().is(Items.LAPIS_LAZULI)&&a.lift(l).cargo().getCount()==3,"next type released copper and was not swept into the wrong batch: "+a.lift(l).status().getString()))
          .thenIdle(25).thenExecute(()->{t.assertTrue(a.source(l)==2000&&a.lift(l).water()==0&&upper.countItem(Items.LAPIS_LAZULI)==0,"second partial batch waits without wasting water");CanalLiftTest.put(l,scale.south(),Blocks.REDSTONE_BLOCK.defaultBlockState());})
          .thenWaitUntil(()->t.assertTrue(upper.countItem(Items.LAPIS_LAZULI)==3&&a.lift(l).water()==0&&a.remainder(l)==4000,"second manually released lot and return of 4B"))
          .thenExecute(()->{t.assertTrue(upper.countItem(Items.COPPER_INGOT)==1&&a.source(l)==0&&supply.isEmpty(),"two finite trips preserved every parcel");for(var c:forced)l.setChunkForced(c.x(),c.z(),false);System.out.println("MIXED_LOCK_PASS 1copperReleasedBy3Lapis 3LapisWaitedForSignal 4BSpent 4BReturned noMixedDuplicate=true");t.succeed();});
    }
}
