package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import java.util.List;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
@EventBusSubscriber(modid="veilmatics")
public final class ThreeJawChuckTest{
 static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","hob_a_ring_in_three_independent_jaws");
 @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,ThreeJawChuckTest::run));}
 @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1500,0,true)));}
 static void tighten(GameTestHelper t,ServerLevel l,BlockPos p,Player who){
    GearboxWorksTests.put(l,p,INDEX_BEARING.get());
    who.setPos(Vec3.atBottomCenterOf(p.east()));who.setShiftKeyDown(true);
    var old=l.getBlockState(p);var status=INDEX_BEARING.get().useWithoutItem(old,l,p,who,new BlockHitResult(Vec3.atCenterOf(p),UP,p,false));
    t.assertTrue(status.consumesAction()&&l.getBlockState(p).getValue(IndexBearing.SCREW),"The survival player actually tightened the screw at "+p);
 }
 static void run(GameTestHelper t){
   var l=t.getLevel();var at=t.absolutePos(new BlockPos(7,2,6));var cell=RimHandlingTest.build(l,at,false);var core=at.below();
   for(var d:List.of(NORTH,SOUTH,EAST,WEST))for(int i=1;i<=2;i++)GearboxWorksTests.put(l,at.relative(d,i),PLANT_FRAME.get());
   for(int x=-3;x<=3;x++)GearboxWorksTests.put(l,at.offset(x,0,2),PLANT_FRAME.get());
   var who=new net.neoforged.neoforge.common.util.FakePlayer(l,new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(),"Machine Operator"));who.setGameMode(GameType.SURVIVAL);
   tighten(t,l,at.offset(3,0,2),who);tighten(t,l,at.offset(-3,0,2),who);tighten(t,l,at.south(2),who);
   GearboxWorksTests.put(l,cell.power(),Blocks.AIR);l.setBlockAndUpdate(cell.power(),STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,EAST));
   var boiler=l.getBlockState(cell.power());MachinePorts.resolve(l,cell.power(),boiler).with(MachinePorts.Role.WATER,WEST).with(MachinePorts.Role.FUEL,SOUTH).with(MachinePorts.Role.POWER_OUT,EAST).write(l,cell.power(),boiler);
   var coal=GearboxWorksTests.barrel(l,cell.power().south());var water=GearboxWorksTests.barrel(l,cell.power().west());
   SpindleTurnoutTest.fill(coal,new ItemStack(Items.COAL));SpindleTurnoutTest.fill(water,new ItemStack(Items.WATER_BUCKET));SpindleTurnoutTest.fill(cell.stock(),new ItemStack(TurnWork.forgedRing()),new ItemStack(PRECISION_BEARING.get()));
   VoxelPlant.refresh(l,core);
   t.startSequence().thenExecuteAfter(24,()->{
      t.assertTrue(TurnWork.Ring.fit(VoxelPlant.read(l,core),at)==null&&coal.countItem(Items.COAL)==1&&cell.stock().countItem(TurnWork.forgedRing())==1,"Three screw contacts all on one side cannot grip or burn fuel");
      GearboxWorksTests.put(l,at.south(2),PLANT_FRAME.get());tighten(t,l,at.north(3),who);
      var ring=TurnWork.Ring.fit(VoxelPlant.refresh(l,core),at);
      t.assertTrue(ring!=null&&ring.rx()==0&&ring.rz()==0&&ring.plan().axes().isEmpty()&&ring.plan().singles().size()==3&&ring.plan().clearance()>1.54&&ring.plan().clearance()<1.55&&ring.tariff()==600&&ring.fits(FormedBoring.WHEEL_RIM),"Three independent screws surround the spindle without a fourth mirrored arm");
      t.assertTrue(!ring.parked().get(0).contains(at.south(3).above())&&ring.parked().get(0).contains(at.north(3).above()),"A triangular chuck leaves the uncovered opposite of its northern jaw empty");
   }).thenWaitUntil(()->t.assertTrue(ProcessBuffer.get(l,at,false).joules()>=6000,"First cuts on open three-jaw table"))
     .thenExecute(()->{
       var b=ProcessBuffer.get(l,at,false);var copy=(ProcessBuffer)BlockEntity.loadStatic(at,l.getBlockState(at),b.saveWithFullMetadata(l.registryAccess()),l.registryAccess());
       var ring=TurnWork.Ring.fit(VoxelPlant.read(l,core),at);t.assertTrue(copy.turn.fits(ring)&&copy.turn.skewArms().length==3&&java.util.Arrays.stream(copy.turn.skewArms()).allMatch(TurnIndex::singleArm),"Each one-sided contact survives save/load with its real sign");
     }).thenWaitUntil(()->t.assertTrue(cell.finished().countItem(BULL_WHEEL_ITEM.get())==1,"Wait for one physical wheel"))
       .thenExecute(()->{int energy=SkewFaceplateTest.cost(l,cell.power());t.assertTrue(energy==28800&&coal.isEmpty()&&water.countItem(Items.BUCKET)==1&&cell.stock().isEmpty(),"Exactly one blank and bearing, real bill 28800 J but read "+energy);
          System.out.println("THREE_JAW_PASS actual_screws=3 opposed_pairs=0 contacts=(0,-3),(3,2),(-3,2) collinear_burn=0 model_arms=3 usable_diameter=3.08 blocks=7x6 machining_J=24000 angular_J=4800 actual_24t_wheels=1");}).thenSucceed();
 }
}
