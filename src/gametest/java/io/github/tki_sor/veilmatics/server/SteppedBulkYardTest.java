package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.core.*;import net.minecraft.core.registries.Registries;import net.minecraft.gametest.framework.*;import net.minecraft.resources.*;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.Container;import net.minecraft.world.item.*;import net.minecraft.world.level.block.*;
import net.neoforged.bus.api.SubscribeEvent;import net.neoforged.fml.common.EventBusSubscriber;import net.neoforged.neoforge.event.RegisterGameTestsEvent;import net.neoforged.neoforge.registries.RegisterEvent;
@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class SteppedBulkYardTest{
 static final Identifier ID=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"stepped_stockyard_spillway");
 @SubscribeEvent public static void reg(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,SteppedBulkYardTest::run));}
 @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"workshop_test"),2000,0,true)));}
 static void set(ServerLevel l,BlockPos p,Block b){l.setBlockAndUpdate(p,b.defaultBlockState());}
 static void face(ServerLevel l,BlockPos p,Block b,Direction d){l.setBlockAndUpdate(p,b.defaultBlockState().setValue(Stockyard.FACE,d));}
 static int pile(ServerLevel l,BlockPos p){return Stockyard.column(l,p).units();}
 static void run(GameTestHelper t){
  var l=t.getLevel();var high=t.absolutePos(new BlockPos(4,8,4));var core=high.west().above(2);var lip=high.east().above();var low=high.east(2).below(2);var toe=low.east().above();var wall=high.east();
  set(l,high,STOCKYARD_APRON.get());set(l,low,STOCKYARD_APRON.get());
  for(var d:new Direction[]{NORTH,SOUTH,WEST}){set(l,high.relative(d),PLANT_FRAME.get());set(l,high.relative(d).above(),STOCKYARD_REVETMENT.get());}
  for(int i=0;i<3;i++)set(l,wall.below(i),PLANT_FRAME.get());
  face(l,lip,STOCKYARD_SPILLWAY.get(),EAST);set(l,lip.above(),Blocks.REDSTONE_BLOCK);
  set(l,toe.below(),PLANT_FRAME.get());face(l,toe,TOE_RECLAIMER.get(),EAST);set(l,toe.above(),Blocks.REDSTONE_BLOCK);set(l,toe.east(),Blocks.BARREL);
  face(l,core,AGGREGATE_STACKER.get(),WEST);set(l,core.west(),Blocks.BARREL);var src=(Container)l.getBlockEntity(core.west());var out=(Container)l.getBlockEntity(toe.east());src.setItem(0,new ItemStack(Items.GRAVEL,16));
  var b=core.north(2);l.setBlockAndUpdate(b,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,SOUTH).setValue(SteamGeneratorBlock.CHARGE,1));set(l,core.north(),POWER_CABLE.get());
  var graph=VoxelPlant.refresh(l,core);var site=Stockyard.layout(graph);
  t.assertTrue(graph.formed()&&site.spills().size()==1&&site.spills().getFirst().upper().equals(high)&&site.spills().getFirst().lower().equals(low)&&site.spills().getFirst().keep()==8&&site.toes().size()==1,"actual two-level yard with an independently reachable low reclaimer");
  t.startSequence().thenWaitUntil(()->t.assertTrue(pile(l,high)==9&&src.countItem(Items.GRAVEL)==7,"upper reserves eight plus the physical grain waiting at the closed lip")).thenExecuteAfter(35,()->{
   t.assertTrue(l.getBlockState(lip).getValue(YardCascade.CLOSED)&&pile(l,low)==0,"closed upper gate holds the full bank and nothing appears below");
   set(l,low.above(),Blocks.STONE);set(l,lip.above(),Blocks.AIR);
  }).thenExecuteAfter(45,()->{
   t.assertTrue(pile(l,high)==9&&src.countItem(Items.GRAVEL)==7&&l.getBlockState(low.above()).is(Blocks.STONE),"a rock in the real falling path is never replaced or passed through");set(l,low.above(),Blocks.AIR);
  }).thenWaitUntil(()->t.assertTrue(pile(l,low)==4&&pile(l,high)==9&&src.countItem(Items.GRAVEL)==3,"the downhill toe fills to four, the high bank waits, and three remain in the supply barrel")).thenExecute(()->{set(l,toe.above(),Blocks.AIR);})
  .thenWaitUntil(()->t.assertTrue(out.countItem(Items.GRAVEL)==8&&src.isEmpty(),"eight surplus units reach the low outfeed; the crest physically retains the other eight")).thenExecuteAfter(35,()->{
   t.assertTrue(pile(l,high)==8&&pile(l,low)==0&&out.countItem(Items.GRAVEL)==8,"not one grain jumped to a remote bed or remained counted after delivery");
   t.assertValueEqual(4000-EnergyBuffer.storedJ(l,b,l.getBlockState(b)),800,"paid 16 loads and 8 reclaims; downhill spill consumes no electricity");
   set(l,lip,STOCKYARD_REVETMENT.get());face(l,lip.above(),STOCKYARD_SPILLWAY.get(),EAST);
   var raised=Stockyard.layout(VoxelPlant.refresh(l,core));t.assertTrue(raised.spills().size()==1&&raised.spills().getFirst().keep()==24&&raised.spills().getFirst().lower().equals(low),"a real additional retaining course raises the spill reserve by 16 units without flattening either terrace");
   System.out.println("VEIL_TERRACED_BULK: upper and lower aprons separated by 2 real blocks. Of 16 gravel, 8 physically stayed behind the spill lip, 8 reached lower storage. Signal and natural rock both stopped the real flow, no terrain removed; 800 J only for loading/reclaim. Raising the lip one retaining course changed reserve to 24.");
  }).thenSucceed();
 }
}
