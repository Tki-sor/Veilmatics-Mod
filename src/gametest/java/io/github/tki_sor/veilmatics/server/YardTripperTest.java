package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.UUID;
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
public final class YardTripperTest{
 static final Identifier ID=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"split_stock_gallery");
 @SubscribeEvent public static void reg(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,YardTripperTest::run));}
 @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"workshop_test"),1200,0,true)));}
 static void set(ServerLevel l,BlockPos p,Block b){l.setBlockAndUpdate(p,b.defaultBlockState());}
 static void aim(ServerLevel l,BlockPos p,Block b,Direction d){l.setBlockAndUpdate(p,b.defaultBlockState().setValue(Stockyard.FACE,d));}
 static void run(GameTestHelper t){
  var l=t.getLevel();var zero=t.absolutePos(new BlockPos(3,5,5));var core=zero.above(3);var feed=core.west();var power=core.south(2);
  var a=core.east().north();var b=core.east(3);var joint=core.east();var gap=core.east(2);
  var padA=a.below(2);var padB=b.below(2);
  // Disconnected yards on a common elevated structural building. The long
  // ground sill carries weight, not cargo; only the raised galleries move ore.
  for(int x=0;x<=3;x++)set(l,zero.east(x),PLANT_FRAME.get());for(int i=1;i<3;i++)set(l,zero.above(i),PLANT_FRAME.get());
  set(l,padA.below(),PLANT_FRAME.get());set(l,padA,STOCKYARD_APRON.get());set(l,padB,STOCKYARD_APRON.get());
  var toe=padB.east().above();set(l,toe.below(),PLANT_FRAME.get());aim(l,toe,TOE_RECLAIMER.get(),EAST);
  aim(l,core,AGGREGATE_STACKER.get(),WEST);set(l,joint,STOCKYARD_STACKWAY.get());set(l,gap,PLANT_FRAME.get());
  set(l,a,STOCKYARD_TRIPPER.get());set(l,b,STOCKYARD_TRIPPER.get());set(l,feed,Blocks.BARREL);var input=(Container)l.getBlockEntity(feed);
  l.setBlockAndUpdate(power,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,NORTH).setValue(SteamGeneratorBlock.CHARGE,2));set(l,core.south(),POWER_CABLE.get());
  var u=FakePlayerFactory.get(l,new GameProfile(UUID.fromString("d639ead2-422a-4a88-872b-82d3c020a268"),"Yard Operator"));
  u.setGameMode(GameType.SURVIVAL);u.setShiftKeyDown(true);
  java.util.function.BiConsumer<BlockPos,Item> sample=(p,i)->{u.setPos(Vec3.atCenterOf(p.above()));u.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(i));u.gameMode.useItemOn(u,l,u.getMainHandItem(),InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(p),UP,p,false));};
  sample.accept(a,Items.SAND);sample.accept(b,Items.GRAVEL);var g=VoxelPlant.refresh(l,core);var setup=Stockyard.layout(g);
  t.assertTrue(g.formed()&&setup.overhead()&&setup.tips().size()==1&&setup.tips().getFirst().bed().equals(padA)&&setup.tips().getFirst().sample()==Stockyard.Grain.SAND.ordinal()+1,"physical bent sand path, no structural-only gravel path; snapshot="+g.phase()+", tips="+setup.tips()+", sample/live="+l.getBlockState(a).getValue(YardStackway.Spout.SAMPLE));
  // A reclaimer at a second structurally supported bed, not the pad of the
  // isolated spur, keeps the accessible sand section operable after a break.
  var r2=padA.west().above();set(l,r2.below(),PLANT_FRAME.get());aim(l,r2,TOE_RECLAIMER.get(),WEST);VoxelPlant.refresh(l,core);
  input.setItem(0,new ItemStack(Items.GRAVEL,3));input.setItem(1,new ItemStack(Items.SAND,2));
  t.startSequence().thenWaitUntil(()->t.assertValueEqual(Stockyard.column(l,padA).units(),2,"sand crosses the gallery elbow to its drop")).thenExecuteAfter(45,()->{
   t.assertValueEqual(input.countItem(Items.GRAVEL),3,"no alternate path under the machine or into the sand pile");
   t.assertValueEqual(8000-EnergyBuffer.storedJ(l,power,l.getBlockState(power)),2*(40+2*10),"two sections to the sand chute were paid for on each grain");
   // Even with real track rebuilt, the designated chute is physically closed.
   set(l,b.above(),Blocks.REDSTONE_BLOCK);set(l,gap,STOCKYARD_STACKWAY.get());var restored=Stockyard.layout(VoxelPlant.refresh(l,core));
   t.assertTrue(restored.cap().size()==2&&restored.tips().size()==2&&restored.tips().get(1).steps()==3,"two separate apron islands now have correctly measured elevated routes");
  }).thenExecuteAfter(45,()->{
   t.assertTrue(input.countItem(Items.GRAVEL)==3&&Stockyard.column(l,padB).units()==0,"closed reserved outlet does not spill into the other bay");set(l,b.above(),Blocks.AIR);
  }).thenWaitUntil(()->t.assertValueEqual(Stockyard.column(l,padB).units(),3,"all three gravel pieces enter their own pile")).thenExecute(()->{
   t.assertTrue(Stockyard.column(l,padA).grain()==Stockyard.Grain.SAND&&Stockyard.column(l,padB).grain()==Stockyard.Grain.GRAVEL&&input.isEmpty(),"both physical bays keep their own material");
   t.assertValueEqual(8000-EnergyBuffer.storedJ(l,power,l.getBlockState(power)),330,"2 sand via two sections; 3 gravel via three; 40 base plus 10 per section, no uncharged or repeated hauling");
   System.out.println("VEIL_TRIPPER: 2 sand and 3 gravel from one chest formed two different physical heaps under a fork. Ordinary structural beam cannot move goods; replacing it with a true gallery restored the three-section branch, and only reopening its sampled chute delivered the gravel. Exact grid cost 330 J.");
  }).thenSucceed();
 }
}
