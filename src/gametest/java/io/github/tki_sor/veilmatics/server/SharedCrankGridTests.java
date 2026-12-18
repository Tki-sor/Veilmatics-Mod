package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
@EventBusSubscriber(modid="veilmatics")
public final class SharedCrankGridTests{
 static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","wheel_and_cylinder_generation");
 @SubscribeEvent static void fn(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,SharedCrankGridTests::run));}
 @SubscribeEvent static void test(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","press_test"),510,0,true)));}
 static void stator(ServerLevel l,BlockPos core){
  var drum=core.west(2);l.setBlockAndUpdate(drum,ROTOR_BED.get().defaultBlockState().setValue(RotorBedBlock.FACING,WEST));
  for(Direction d:List.of(NORTH,SOUTH)){l.setBlockAndUpdate(drum.relative(d),FIELD_COIL.get().defaultBlockState().setValue(FieldCoilBlock.FACING,d.getOpposite()));}
  l.setBlockAndUpdate(core.west(3),SHAFT_ALTERNATOR.get().defaultBlockState().setValue(AlternatorBlock.FACING,WEST));
  l.setBlockAndUpdate(core.west(4),INDUSTRIAL_ANALYZER.get().defaultBlockState());
 }
 static int draw(ServerLevel l,BlockPos core,int n,boolean pay){return PowerCableBlock.transfer(l,core.west(4),EAST,n,4000,pay);}
 static void run(GameTestHelper t){
  var l=t.getLevel();var wet=t.absolutePos(new BlockPos(7,4,4)).above(10);var hot=wet.south(8);var boiler=hot.north(2);var f=new Container[2];var pins=new ArrayList<ChunkPos>();
  for(int x=(wet.getX()-5)>>4;x<=(wet.getX()+3)>>4;x++)for(int z=(wet.getZ()-4)>>4;z<=(hot.getZ()+4)>>4;z++){if(l.setChunkForced(x,z,true))pins.add(new ChunkPos(x,z));l.getChunk(x,z);}
  t.startSequence().thenWaitUntil(()->t.assertTrue(MechanicalPressBlock.active(l,wet)&&MechanicalPressBlock.active(l,hot),"both powerhouses loaded")).thenExecute(()->{
   MillwheelGameTests.install(l,wet,false);MillwheelGameTests.tank(t,wet.east(2).above(),WEST,4000);MillwheelGameTests.tank(t,wet.east(2).below(),WEST,0);stator(l,wet);
   EngineHallLayout.sample(false).raw().forEach((p,s)->l.setBlockAndUpdate(hot.offset(p),s));VoxelPlant.refresh(l,hot);stator(l,hot);
   l.setBlockAndUpdate(boiler,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,SOUTH));f[0]=EnginePumpTest.bin(l,boiler.above());f[1]=EnginePumpTest.bin(l,boiler.north());f[0].setItem(0,new ItemStack(Items.COAL));f[1].setItem(0,new ItemStack(Items.WATER_BUCKET));f[0].setChanged();f[1].setChanged();
  }).thenWaitUntil(()->t.assertValueEqual(ProcessBuffer.water(l,wet.east(2).below()),4000,"water has actually fallen before a generator can quote or feed the grid")).thenExecute(()->{
   var shaft=MillwheelDrive.core(l,VoxelPlant.read(l,wet));var steam=EngineShaft.core(l,VoxelPlant.read(l,hot));
   t.assertTrue(shaft!=null&&steam!=null,"formed water and steam machines");int before=shaft.stored();
   t.assertTrue(AlternatorBlock.secondary(l,wet.west(3),l.getBlockState(wet.west(3)))&&!AlternatorBlock.secondary(l,hot.west(3),l.getBlockState(hot.west(3))),"the legacy steam-only storage inlet cannot mask pressure water");
   t.assertValueEqual(draw(l,wet,750,false),300,"a 1.5 kW alternator quotes only the two paid teeth this small rotor can provide this slice");
   t.assertValueEqual(draw(l,hot,405,false),405,"the steam shaft can cover three teeth");t.assertTrue(shaft.stored()==before&&steam.stored()==0&&f[0].countItem(Items.COAL)==1,"dry readings consumed nothing");
   t.assertValueEqual(draw(l,wet,750,true),300,"overshot wheel feeds real electrical load");t.assertValueEqual(draw(l,hot,405,true),405,"the player-built steam engine feeds an actual electrical load");
   t.assertValueEqual(draw(l,wet,1,true),0,"the same waterwheel capacity cannot be sold twice");t.assertValueEqual(draw(l,hot,45,true),45,"the commutator gives up only its 45 J paid remainder");
   t.assertTrue(shaft.stored()==before-400&&shaft.delivered()==400&&steam.stored()==4400&&f[0].isEmpty()&&f[1].countItem(Items.BUCKET)==1,"200 J mechanical for each 150 J of electricity; one real boiler admission");
   System.out.println("SHARED_CRANKS_PASS actual 4B wheel: 400J shaft -> 300J bus. Modular steam: one coal and water, 600J shaft -> 405+45J bus; do not sell the hydro as steam nor oversell either source.");
   for(var p:pins)l.setChunkForced(p.x(),p.z(),false);
  }).thenSucceed();
 }
}
