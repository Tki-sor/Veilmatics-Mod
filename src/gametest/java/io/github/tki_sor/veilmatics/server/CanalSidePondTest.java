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
public final class CanalSidePondTest{
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","lock_side_pond");
    @SubscribeEvent public static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,CanalSidePondTest::run));}
    @SubscribeEvent public static void cases(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
        new TestData<>(e.registerEnvironment(ID),Level.OVERWORLD,Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1600,0,true,Rotation.NONE,false,1,1,true,2)));}
    static void run(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(9,10,9));var forced=new ArrayList<ChunkPos>();for(int x=(p.getX()-8)>>4;x<=(p.getX()+8)>>4;x++)for(int z=(p.getZ()-8)>>4;z<=(p.getZ()+8)>>4;z++){if(l.setChunkForced(x,z,true))forced.add(new ChunkPos(x,z));l.getChunk(x,z);}
        var a=CanalLiftTest.build(l,p,false,4);var s=p.south().above();var e=p.east().above();CanalLiftTest.add(l,s,LOCK_SLUICE.get(),SOUTH);CanalLiftTest.add(l,e,LOCK_SLUICE.get(),EAST);var pond=CanalSidePondYard.install(l,p);VoxelPlant.refresh(l,a.core());
        final int[] cold={0},hot={0},firstTail={0};
        t.startSequence().thenWaitUntil(()->t.assertTrue(PowerCableBlock.activePosition(l,a.core())&&PowerCableBlock.activePosition(l,pond.core()),"wait for lock and pond"))
          .thenExecute(()->{var shape=LockCourses.find(VoxelPlant.read(l,a.core()));t.assertTrue(shape!=null&&shape.rise()==4&&shape.balancing().size()==2,"four-tier well and two independent side gates");t.assertValueEqual(pond.water(l),0,"cold side basin starts dry");t.assertValueEqual(AqueductGameTest.fill(l,a.faucet(),WEST,8000,true),8000,"two trips of finite feedwater");})
          .thenWaitUntil(()->t.assertTrue(a.items(l,a.received())==4&&a.lift(l).water()==0&&pond.water(l)>0,"first freight descended; pond "+pond.water(l)+", deck "+a.lift(l).water()+", source "+a.source(l)+", "+a.lift(l).status().getString()))
          .thenExecute(()->{cold[0]=pond.water(l);firstTail[0]=a.remainder(l);t.assertTrue(a.source(l)==4000&&cold[0]+firstTail[0]==4000&&pond.available(l)>0,"cold trip used 4B and split the return without creating water");((Container)l.getBlockEntity(a.bin())).setItem(0,new ItemStack(Items.COPPER_INGOT,4));})
          .thenWaitUntil(()->t.assertTrue(a.items(l,a.received())==8,"second paid cargo reaches upper factory; "+a.lift(l).status().getString()+" rem "+a.source(l)+"/"+pond.water(l)))
          .thenExecute(()->{hot[0]=4000-a.source(l);t.assertTrue(hot[0]>0&&hot[0]<4000&&pond.water(l)<cold[0],"stored middle water helped, but could not pay the entire upper head: upper used="+hot[0]+", pond="+pond.water(l));})
          .thenWaitUntil(()->t.assertTrue(a.lift(l).water()==0&&a.source(l)+a.remainder(l)+pond.water(l)==8000,"second full descent and no lost water"))
          .thenExecute(()->{for(var c:forced)l.setChunkForced(c.x(),c.z(),false);System.out.println("CANAL_SIDE_POND_PASS parcels=8 coldFresh=4000 firstPond="+cold[0]+" firstTail="+firstTail[0]+" secondFresh="+hot[0]+" secondSaving="+(4000-hot[0])+" finalPond="+pond.water(l)+" tail="+a.remainder(l)+" upper="+a.source(l)+" total=8000");t.succeed();});
    }
}
