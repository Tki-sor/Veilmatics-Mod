package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class RetainingBankTest{
 static final Identifier ID=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"stockyard_wall_spill");
 @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,RetainingBankTest::run));}
 @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"workshop_test"),1500,0,true)));}
 static void set(ServerLevel l,BlockPos p,Block b){l.setBlockAndUpdate(p,b.defaultBlockState());}
 static void face(ServerLevel l,BlockPos p,Block b,Direction d){l.setBlockAndUpdate(p,b.defaultBlockState().setValue(Stockyard.FACE,d));}
 static int spill(ServerLevel l,BlockPos at){return l.getEntitiesOfClass(ItemEntity.class,new AABB(at).inflate(.2,1,.2)).stream().map(ItemEntity::getItem).filter(i->i.is(Items.SAND)).mapToInt(ItemStack::getCount).sum();}
 static void run(GameTestHelper t){
  var l=t.getLevel();var a=t.absolutePos(new BlockPos(4,5,4));var b=a.east();var head=a.west().above(2);var toe=b.east().above();var seam=a.north().above();
  for(var bed:new BlockPos[]{a,b})set(l,bed,STOCKYARD_APRON.get());
  set(l,toe.below(),PLANT_FRAME.get());face(l,toe,TOE_RECLAIMER.get(),EAST);
  for(var s:new Direction[]{NORTH,SOUTH,WEST}){var p=a.relative(s);set(l,p,PLANT_FRAME.get());set(l,p.above(),STOCKYARD_REVETMENT.get());}
  // A stone shoulder outside the yard catches the spill at the removed wall.
  set(l,seam.below(),Blocks.STONE);set(l,seam.north(),PLANT_FRAME.get());set(l,seam.north().below(),PLANT_FRAME.get());
  set(l,seam.below().east(),PLANT_FRAME.get());set(l,seam.east(),PLANT_FRAME.get()); // join the wall to the common machine above the stone sill
  face(l,head,AGGREGATE_STACKER.get(),WEST);set(l,head.west(),Blocks.BARREL);((Container)l.getBlockEntity(head.west())).setItem(0,new ItemStack(Items.SAND,16));
  var power=head.north(2);l.setBlockAndUpdate(power,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,SOUTH).setValue(SteamGeneratorBlock.CHARGE,1));set(l,head.north(),POWER_CABLE.get());
  var g=VoxelPlant.refresh(l,head);var sh=Stockyard.layout(g);
  t.assertTrue(g.formed()&&sh.cap().get(a)==12&&sh.cap().get(b)==4,"three real retaining walls and a low toe support two different slopes");
  int[] budget={0};
  t.startSequence().thenWaitUntil(()->t.assertTrue(Stockyard.column(l,a).units()==12&&Stockyard.column(l,b).units()==4,"sixteen units of real sand settled behind the wall")).thenExecute(()->{
    budget[0]=EnergyBuffer.storedJ(l,power,l.getBlockState(power));t.assertValueEqual(budget[0],4000-16*Stockyard.FEED_J,"only the 16 actual incoming units paid");
    set(l,seam,Blocks.AIR);VoxelPlant.refresh(l,head);
  }).thenWaitUntil(()->t.assertTrue(Stockyard.column(l,a).units()==4&&Stockyard.column(l,b).units()==4&&spill(l,seam)==8,"eight real sand items spill onto the exposed stone shoulder, eight remain in the two world heaps")).thenExecute(()->{
    t.assertValueEqual(EnergyBuffer.storedJ(l,power,l.getBlockState(power)),budget[0],"material settling after dismantling a wall is gravity, not an electrical cycle");
    t.assertTrue(l.getBlockState(seam.below()).is(Blocks.STONE),"existing ground was never carved away to make space");
    System.out.println("VEIL_STOCK_SLOPE: removing one real retaining course below a 12-unit bank released 8 recoverable sand onto its stone shoulder, 4+4 stayed on the aprons. No new electrical work, no overwritten ground.");
  }).thenSucceed();
 }
}
