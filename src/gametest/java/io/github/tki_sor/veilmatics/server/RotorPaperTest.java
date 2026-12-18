package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.ReedTerraceTest.*;
import static net.minecraft.core.Direction.*;
import java.util.*;
import net.minecraft.core.*;import net.minecraft.resources.*;import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;import net.minecraft.world.item.*;import net.minecraft.world.level.ChunkPos;import net.minecraft.world.level.block.*;
import net.neoforged.bus.api.SubscribeEvent;import net.neoforged.fml.common.EventBusSubscriber;import net.neoforged.neoforge.event.RegisterGameTestsEvent;import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class RotorPaperTest{
 static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","paid_rotary_paper_floor");
 @SubscribeEvent static void fn(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,RotorPaperTest::go));}
 @SubscribeEvent static void test(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1000,0,true)));}
 static void go(GameTestHelper t){
  var l=t.getLevel();var p=t.absolutePos(new BlockPos(7,6,7)).above(5);var pins=new ArrayList<ChunkPos>();
  for(int x=(p.getX()-3)>>4;x<=(p.getX()+8)>>4;x++)for(int z=(p.getZ()-4)>>4;z<=(p.getZ()+5)>>4;z++){if(l.setChunkForced(x,z,true))pins.add(new ChunkPos(x,z));l.getChunk(x,z);}
  t.startSequence().thenWaitUntil(()->t.assertTrue(MechanicalPressBlock.active(l,p)&&MechanicalPressBlock.active(l,p.east(5)),"work floor loaded")).thenExecute(()->fit(t,l,p,pins));}
 static void fit(GameTestHelper t,ServerLevel l,BlockPos p,List<ChunkPos> pins){
  var table=p.north();var platen=table.below();var press=table.above();var water=p.west();var motor=p.east(3);
  face(l,p,CLAY_WASHER.get(),NORTH);bl(l,table,FORMING_WIRE.get());face(l,platen,FILTER_PLATEN.get(),EAST);face(l,press,COUCH_ROLL.get(),EAST);bl(l,press.above(),Blocks.STONE_BRICKS);
  var raw=EnginePumpTest.bin(l,p.south());var goods=EnginePumpTest.bin(l,platen.east());src(l,water,EAST);
  var shaft=SHAFT.get().defaultBlockState().setValue(RotatedPillarBlock.AXIS,Axis.X);put(l,p.east(),shaft);put(l,p.east(2),shaft);
  RotaryMachineTest.fit(l,motor,RotaryHall.show(false));var source=RotaryMachineTest.steam(l,motor.north(2),SOUTH);VoxelPlant.refresh(l,p);var unit=RotaryMachine.at(l,motor);
  t.assertTrue(unit!=null&&fund(l,water,WEST,250)==250,"finite physical water and a seated motor");
  t.startSequence().thenIdle(70).thenExecute(()->{
   t.assertTrue(unit.bought()==0&&source[0].countItem(Items.COAL)==1&&source[1].countItem(Items.WATER_BUCKET)==1,"empty paper mill must not start or prepay for a boiler");
   raw.setItem(0,new ItemStack(Items.SUGAR_CANE));raw.setItem(1,new ItemStack(Items.BAMBOO,2));raw.setChanged();
  }).thenWaitUntil(()->t.assertValueEqual(goods.countItem(Items.PAPER),2,"one sheet from cane and one from bamboo under a roof with a paid couch roll"))
  .thenExecute(()->{t.assertTrue(raw.isEmpty()&&AqueductCell.at(l,water).stored()==0&&unit.shaftOut()==800&&unit.bought()==1000&&source[1].countItem(Items.BUCKET)==1,
   "two pulping strokes and two pressing strokes are actually paid: shaft="+unit.shaftOut()+" grid="+unit.bought());
   System.out.println("ROTARY_PAPER_PASS Empty line paid 0 J and did not light the boiler. 1 cane + 2 bamboo + 250 mB water, 2 pulping and 2 couch-roll strokes, made 2 indoor sheets. 1,000 J electricity -> 800 J actual shaft work.");
   for(var c:pins)l.setChunkForced(c.x(),c.z(),false);
  }).thenSucceed();
 }
 private RotorPaperTest(){}
}
