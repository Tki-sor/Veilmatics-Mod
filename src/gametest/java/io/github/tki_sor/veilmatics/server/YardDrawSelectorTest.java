package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.UUID;
import java.util.List;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class YardDrawSelectorTest{
 static final Identifier ID=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"shared_reclaim_shutters");
 @SubscribeEvent public static void reg(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,YardDrawSelectorTest::run));}
 @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"workshop_test"),1200,0,true)));}
 static void set(ServerLevel l,BlockPos p,Block b){l.setBlockAndUpdate(p,b.defaultBlockState());}
 static void aim(ServerLevel l,BlockPos p,Block b,Direction d){l.setBlockAndUpdate(p,b.defaultBlockState().setValue(Stockyard.FACE,d));}
 static void run(GameTestHelper t){
  var l=t.getLevel();var zero=t.absolutePos(new BlockPos(3,5,5));var core=zero.above(3);var feed=core.west();var power=core.south(2);
  var a=core.east().north();var b=core.east(3);var joint=core.east();var gap=core.east(2);
  var padA=a.below(2);var padB=b.below(2);
  // Each loading spout supplies a separate apron. Both underside mouths join
  // one culvert. The redstone sources are tucked to the side of the grates,
  // not next to the loading spouts or the shared exit.
  for(int x=0;x<=3;x++)set(l,zero.east(x),PLANT_FRAME.get());for(int i=1;i<3;i++)set(l,zero.above(i),PLANT_FRAME.get());
  set(l,padA,STOCKYARD_DRAW_GRATE.get());set(l,padB,STOCKYARD_DRAW_GRATE.get());set(l,padA.north(),Blocks.REDSTONE_BLOCK);set(l,padB.south(),Blocks.REDSTONE_BLOCK);
  for(var pos:List.of(padA.below(),padA.east().below(),padB.west().below(),padB.below()))set(l,pos,STOCKYARD_STACKWAY.get());
  var toe=padB.below().east();aim(l,toe,TOE_RECLAIMER.get(),EAST);set(l,toe.east(),Blocks.BARREL);var out=(Container)l.getBlockEntity(toe.east());
  aim(l,core,AGGREGATE_STACKER.get(),WEST);set(l,joint,STOCKYARD_STACKWAY.get());set(l,gap,STOCKYARD_STACKWAY.get());set(l,a,STOCKYARD_TRIPPER.get());set(l,b,STOCKYARD_TRIPPER.get());set(l,feed,Blocks.BARREL);var input=(Container)l.getBlockEntity(feed);
  l.setBlockAndUpdate(power,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,NORTH).setValue(SteamGeneratorBlock.CHARGE,2));set(l,core.south(),POWER_CABLE.get());
  var u=FakePlayerFactory.get(l,new GameProfile(UUID.fromString("d639ead2-422a-4a88-872b-82d3c020a268"),"Yard Operator"));
  u.setGameMode(GameType.SURVIVAL);u.setShiftKeyDown(true);
  java.util.function.BiConsumer<BlockPos,Item> sample=(p,i)->{u.setPos(Vec3.atCenterOf(p.above()));u.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(i));u.gameMode.useItemOn(u,l,u.getMainHandItem(),InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(p),UP,p,false));};
  sample.accept(a,Items.SAND);sample.accept(b,Items.GRAVEL);var g=VoxelPlant.refresh(l,core);var setup=Stockyard.layout(g);
  t.assertTrue(g.formed()&&setup.tips().size()==2&&setup.toes().size()==2&&setup.toes().stream().allMatch(m->m.pos().equals(toe)),"one real discharge tunnel connects both separate shutters and both overhead feeds");
  input.setItem(0,new ItemStack(Items.SAND,2));input.setItem(1,new ItemStack(Items.GRAVEL,3));
  t.startSequence().thenWaitUntil(()->t.assertTrue(Stockyard.column(l,padA).units()==2&&Stockyard.column(l,padB).units()==3,"two real piles behind their respective closed shutters")).thenExecuteAfter(40,()->{
   t.assertTrue(l.getBlockState(padA).getValue(YardReclaimGallery.SHUT)&&l.getBlockState(padB).getValue(YardReclaimGallery.SHUT)&&out.isEmpty(),"both physical shutter panels closed without blocking the two raw-material feeds");
   t.assertValueEqual(8000-EnergyBuffer.storedJ(l,power,l.getBlockState(power)),330,"no idle reclaim charge");set(l,padB.south(),Blocks.AIR);
  }).thenWaitUntil(()->t.assertValueEqual(out.countItem(Items.GRAVEL),3,"all the gravel, but not the sand, goes through the common exit")).thenExecuteAfter(35,()->{
   t.assertTrue(out.countItem(Items.SAND)==0&&Stockyard.column(l,padA).units()==2&&Stockyard.column(l,padB).units()==0,"selecting one physical leg does not mine or reserve the other one");
   set(l,padB.south(),Blocks.REDSTONE_BLOCK);set(l,padA.north(),Blocks.AIR);
  }).thenWaitUntil(()->t.assertValueEqual(out.countItem(Items.SAND),2,"two sand units arrive from the other lane")).thenExecute(()->{
   t.assertTrue(Stockyard.column(l,padA).units()==0&&input.isEmpty()&&out.countItem(Items.GRAVEL)==3,"live heaps and receiving barrel conserve all five units");
   t.assertValueEqual(8000-EnergyBuffer.storedJ(l,power,l.getBlockState(power)),540,"upper costs 330 J, lower costs 90 J for gravel and 120 J for sand");
   System.out.println("VEIL_GRATE_SELECTION: 2 sand and 3 gravel loaded physically into separate draws. Selecting bottom shutters one at a time delivered only 3 gravel, then only 2 sand through the same tunnel discharge. Both branches and zero-charge waiting accounted: 540 J.");
  }).thenSucceed();
 }
}
