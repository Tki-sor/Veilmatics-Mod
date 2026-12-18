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
import net.minecraft.world.level.block.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
@EventBusSubscriber(modid="veilmatics")
public final class RiggingTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","reeved_drop_forge");
    @SubscribeEvent static void fn(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,RiggingTest::go));}
    @SubscribeEvent static void test(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),900,0,true)));}
    static void go(GameTestHelper t){var l=t.getLevel();var p=t.absolutePos(new BlockPos(8,4,7)).above(7);var pins=new ArrayList<ChunkPos>();
        for(int x=(p.getX()-4)>>4;x<=(p.getX()+14)>>4;x++)for(int z=(p.getZ()-7)>>4;z<=(p.getZ()+5)>>4;z++){if(l.setChunkForced(x,z,true))pins.add(new ChunkPos(x,z));l.getChunk(x,z);}
        t.startSequence().thenWaitUntil(()->t.assertTrue(MechanicalPressBlock.active(l,p)&&MechanicalPressBlock.active(l,p.east(9)),"both work floors tick")).thenExecute(()->run(t,l,p,pins));
    }
    static void stock(Container box,boolean coal){box.setItem(0,new ItemStack(ROLLED_STEEL_SLEEVE.get()));box.setItem(1,new ItemStack(STEEL_PLATE.get(),2));if(coal)box.setItem(2,new ItemStack(Items.CHARCOAL));box.setChanged();}
    static void run(GameTestHelper t,ServerLevel l,BlockPos p,List<ChunkPos> pins){
        ForgePlan.sample(true).forEach((k,s)->l.setBlockAndUpdate(p.offset(k),s));var c=p.above(4);var drum=c.east(2).south().above();var m=drum.east(5);
        var sh=SHAFT.get().defaultBlockState().setValue(RotatedPillarBlock.AXIS,Axis.X);l.setBlockAndUpdate(drum,FORGE_ROPE_DRUM.get().defaultBlockState().setValue(ForgeParts.Face.FACING,EAST));for(int i=1;i<5;i++)l.setBlockAndUpdate(drum.east(i),sh);
        var small=RotaryHall.show(false);RotaryMachineTest.fit(l,m,small);var power=RotaryMachineTest.steam(l,m.north(2),SOUTH);VoxelPlant.refresh(l,c);var rotor=RotaryMachine.at(l,m);var hammer=(ForgingHammer)l.getBlockEntity(c);
        var feed=EnginePumpTest.bin(l,p.north(2));var out=EnginePumpTest.bin(l,p.south());stock(feed,true);
        var pulley=FORGE_RUNNING_BLOCK.get().defaultBlockState().setValue(ForgeParts.Face.FACING,SOUTH);var left=c.west().above();var center=c.above();
        t.startSequence().thenIdle(40).thenExecute(()->{
            t.assertTrue(hammer.work()==0&&rotor.bought()==0&&feed.countItem(ROLLED_STEEL_SLEEVE.get())==1,"small field cannot directly start a three-weight hammer; stock is not consumed");
            l.setBlockAndUpdate(left,pulley);VoxelPlant.refresh(l,c);
        }).thenIdle(24).thenExecute(()->{
            t.assertTrue(hammer.work()==0&&rotor.bought()==0,"one return needs two teeth, still more than this compact field");
            l.setBlockAndUpdate(center,pulley);l.setBlockAndUpdate(left.south().below(2),Blocks.STONE.defaultBlockState());VoxelPlant.refresh(l,c);
        }).thenIdle(22).thenExecute(()->{
            t.assertTrue(Arrays.equals(hammer.crown(),new int[]{2,1,2,0,-1,0}),"one continuous roof cable turns around the actual offset east beam; its route avoids unsupported air");
            t.assertTrue(hammer.work()==0&&feed.countItem(Items.CHARCOAL)==1,"stone in the running line arrests a load before fuel or shaft work is spent");
            l.removeBlock(left.south().below(2),false);VoxelPlant.refresh(l,c);
        }).thenWaitUntil(()->t.assertValueEqual(out.countItem(FORGED_RING.get()),1,"two real running blocks allow the small field to lift all three weights"))
        .thenExecute(()->{t.assertTrue(hammer.work()==1200&&hammer.drumPulls()==6&&rotor.bought()==1500&&rotor.shaftOut()==1200,"six one-tooth pulls pay the full fall");
            l.removeBlock(left,false);l.removeBlock(center,false);VoxelPlant.refresh(l,c);
            var big=RotaryHall.show(true);small.raw().keySet().forEach(k->{if(!big.raw().containsKey(k))l.removeBlock(m.offset(k),false);});
            RotaryMachineTest.fit(l,m,big);stock(feed,false);
        }).thenWaitUntil(()->t.assertValueEqual(out.countItem(FORGED_RING.get()),2,"enlarged field drives the same hammer without return pulleys"))
        .thenExecute(()->{
            t.assertTrue(hammer.work()==2400&&hammer.drumPulls()==8&&rotor.bought()==3000&&rotor.shaftOut()==2400&&power[1].countItem(Items.BUCKET)==1&&feed.isEmpty(),"two three-tooth pulls and six one-tooth pulls have identical real cost");
            System.out.println("REEVED_FORGE_PASS single-return field cannot start three weights direct. The drum sat on the offset beam; the roof rope turned at its real corner to both sheaves. Six 200 J pulls made a ring. With shaft field enlarged and ropes removed, two 600 J pulls made a second ring. Grid 3000 J -> shaft 2400 J; one boiler water bucket, charcoal charged once.");
            for(var k:pins)l.setChunkForced(k.x(),k.z(),false);
        }).thenSucceed();
    }
    private RiggingTest(){}
}
