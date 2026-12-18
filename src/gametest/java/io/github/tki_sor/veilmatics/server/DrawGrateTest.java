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
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class DrawGrateTest{
 static final Identifier ID=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"underground_reclaim_gallery");
 @SubscribeEvent public static void reg(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,DrawGrateTest::run));}
 @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"workshop_test"),1800,0,true)));}
 static void s(ServerLevel l,BlockPos p,Block b){l.setBlockAndUpdate(p,b.defaultBlockState());}
 static void f(ServerLevel l,BlockPos p,Block b,Direction d){l.setBlockAndUpdate(p,b.defaultBlockState().setValue(Stockyard.FACE,d));}
 static void run(GameTestHelper t){
   var l=t.getLevel();var p=t.absolutePos(new BlockPos(4,5,4));var head=p.west().above(2);var feed=head.west();var gen=head.north(2);
   var inPit=p.below();var elbow=inPit.east();var back=elbow.south();var toe=back.south();var out=toe.south();
   // One original open head, a buried elbow, and an isolated floor away from
   // the material bay. Each stock unit enters from an actual feed chest.
   for(var d:new Direction[]{WEST,NORTH,EAST,SOUTH}){
      var b=p.relative(d);s(l,b,PLANT_FRAME.get());s(l,b.above(),STOCKYARD_REVETMENT.get());
   }
   s(l,p,STOCKYARD_DRAW_GRATE.get());f(l,head,AGGREGATE_STACKER.get(),WEST);s(l,feed,Blocks.BARREL);var source=(Container)l.getBlockEntity(feed);
   source.setItem(0,new ItemStack(CRUSHED_COPPER.get(),5));
   s(l,inPit,STOCKYARD_STACKWAY.get());s(l,elbow,STOCKYARD_STACKWAY.get());s(l,back,STOCKYARD_STACKWAY.get());
   f(l,toe,TOE_RECLAIMER.get(),SOUTH);s(l,out,Blocks.BARREL);var dest=(Container)l.getBlockEntity(out);
   for(int i=0;i<dest.getContainerSize();i++)dest.setItem(i,new ItemStack(Items.COBBLESTONE,64));
   l.setBlockAndUpdate(gen,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,SOUTH).setValue(SteamGeneratorBlock.CHARGE,2));s(l,head.north(),POWER_CABLE.get());
   var snapshot=VoxelPlant.refresh(l,head);var sh=Stockyard.layout(snapshot);
   t.assertTrue(snapshot.formed()&&sh.toes().stream().anyMatch(m->m.distance()==3&&m.bed().equals(p)),"three genuine below-floor segments reach the loaded grate");
   t.startSequence().thenWaitUntil(()->t.assertValueEqual(Stockyard.column(l,p).units(),5,"five real crushed copper loaded above the grate")).thenExecuteAfter(30,()->{
      t.assertValueEqual(8000-EnergyBuffer.storedJ(l,gen,l.getBlockState(gen)),200,"blocked discharge reserves neither material nor reclaim energy");
      // Make the old excavation structurally continuous but physically
      // incapable of transporting material across its missing corner.
      s(l,elbow,PLANT_FRAME.get());VoxelPlant.refresh(l,head);dest.setItem(0,ItemStack.EMPTY);
   }).thenExecuteAfter(45,()->{
      t.assertTrue(Stockyard.column(l,p).units()==5&&dest.countItem(CRUSHED_COPPER.get())==0,"a plain support cannot silently convey ore through the corner");
      s(l,elbow,STOCKYARD_STACKWAY.get());VoxelPlant.refresh(l,head);
   }).thenWaitUntil(()->t.assertValueEqual(dest.countItem(CRUSHED_COPPER.get()),5,"the normal barrel receives all five real copper portions from beneath the floor")).thenExecute(()->{
      t.assertTrue(Stockyard.column(l,p).units()==0&&source.isEmpty(),"nothing remains counted twice in the feed or on the grate");
      t.assertValueEqual(8000-EnergyBuffer.storedJ(l,gen,l.getBlockState(gen)),450,"5*40 to load; 5*(20+3*10) for the three-section buried reclaim line");
      System.out.println("VEIL_BURIED_RECLAIM: 5 crushed copper into a real yard pile; blocked downstream and a missing below-ground elbow held all five without drain. Restoring the three-segment return under the grate delivered 5, total 450 J.");
   }).thenSucceed();
 }
}
