package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import static io.github.tki_sor.veilmatics.server.MechanicalPressBlock.DriveIntent.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
@EventBusSubscriber(modid="veilmatics")
public final class ThroughBearingTest{
 static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","double_ended_field_machine");
 @SubscribeEvent static void fn(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,ThroughBearingTest::go));}
 @SubscribeEvent static void test(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1500,0,true)));}
 static void feed(Container c){c.setItem(0,new ItemStack(COPPER_STRIP.get()));c.setChanged();}
 static void go(GameTestHelper t){
  var l=t.getLevel();var c=t.absolutePos(new BlockPos(4,5,4)).above(7);var tail=c.east(2);var pins=new ArrayList<ChunkPos>();
  for(int x=(c.getX()-4)>>4;x<=(c.getX()+7)>>4;x++)for(int z=(c.getZ()-5)>>4;z<=(c.getZ()+5)>>4;z++){if(l.setChunkForced(x,z,true))pins.add(new ChunkPos(x,z));l.getChunk(x,z);}
  t.startSequence().thenWaitUntil(()->t.assertTrue(MechanicalPressBlock.active(l,c)&&MechanicalPressBlock.active(l,tail.east(3)),"woodworking floor ready")).thenExecute(()->{
   RotaryMachineTest.fit(l,c,RotaryHall.show(false));var m=RotaryMachine.at(l,c);var boiler=c.north(2);var old=RotaryMachineTest.steam(l,boiler,SOUTH);
   var west=EngineHallTest.mill(l,c,WEST);var east=EngineHallTest.mill(l,tail,EAST);feed(west[0]);feed(east[0]);
   t.startSequence().thenWaitUntil(()->t.assertValueEqual(west[1].countItem(COPPER_WIRE.get()),2,"original front shaft paid for the first reel")).thenExecute(()->{
    t.assertTrue(east[1].isEmpty()&&east[0].countItem(COPPER_STRIP.get())==1,"plain bearing has no drive on its outside face");
    l.setBlockAndUpdate(tail,THROUGH_BEARING.get().defaultBlockState().setValue(RotaryParts.Face.FACE,EAST));VoxelPlant.refresh(l,c);
    t.assertTrue(m.coupled()&&RotaryMachine.output(l,tail,EAST)&&!RotaryMachine.output(l,tail,WEST),"only actual outward jaw is a new takeoff");feed(west[0]);
   }).thenWaitUntil(()->t.assertTrue(west[1].countItem(COPPER_WIRE.get())==4&&east[1].countItem(COPPER_WIRE.get())==2,"both independent mills now pull real stock from the same rotor")).thenIdle(12).thenExecute(()->{
    t.assertTrue(m.bought()>0&&m.shaftOut()*5==m.bought()*4&&old[0].isEmpty(),"two ends share the one paid energy account");
    int before=(int)m.shaftOut();
    t.assertTrue(RotaryMachine.turn(l,c,WEST,1,RUN).running()&&RotaryMachine.turn(l,tail,EAST,1,RUN).running()&&!RotaryMachine.turn(l,c,WEST,1,RUN).running()&&m.shaftOut()==before+400,"one two-tooth window across both ends, not two free ratings");
    for(var p:List.of(boiler,boiler.north(),boiler.above(),tail.east(),tail.east(2),tail.east(2).north(),tail.east(2).south()))l.removeBlock(p,false);
    l.setBlockAndUpdate(c,l.getBlockState(c).setValue(RotaryParts.Bearing.GENERATING,true));VoxelPlant.refresh(l,c);
    l.setBlockAndUpdate(tail.east(),STEAM_ENGINE.get().defaultBlockState().setValue(SteamEngineBlock.FACING,WEST));
    var back=RotaryMachineTest.steam(l,tail.east(2),WEST);var load=c.north(2);var st=WIRE_MILL.get().defaultBlockState();l.setBlockAndUpdate(load,st);
    MachinePorts.resolve(l,load,st).with(MachinePorts.Role.FEED,WEST).with(MachinePorts.Role.PRODUCT,EAST).with(MachinePorts.Role.POWER,SOUTH).with(MachinePorts.Role.SHAFT,NORTH).write(l,load,st);
    var material=EnginePumpTest.bin(l,load.west());var dest=EnginePumpTest.bin(l,load.east());feed(material);
    t.startSequence().thenWaitUntil(()->t.assertValueEqual(dest.countItem(COPPER_WIRE.get()),2,"the rear steam crank now drives the grid, not the disconnected front shaft")).thenExecute(()->{
     t.assertTrue(back[0].countItem(Items.COAL)==0&&back[1].countItem(Items.BUCKET)==1&&m.sold()>0&&m.shaftIn()*3/4-m.sold()<150,"the rear pays actual steam teeth, retained electricity is below one tooth");
     System.out.println("THROUGH_BEARING_PASS field with standard tail only drives front; physical jaw uncovers second working shaft; both mills made six wires collectively, global rolling limit enforced. Reversed, only the rear crank provided "+m.shaftIn()+" J to export "+m.sold()+" J and draw two more wires.");
     for(var k:pins)l.setChunkForced(k.x(),k.z(),false);
    }).thenSucceed();
   });
  });
 }
 private ThroughBearingTest(){}
}
