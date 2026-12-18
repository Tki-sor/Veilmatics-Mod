package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import java.util.List;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class SkewFaceplateTest{
 static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","machine_on_a_dogleg_faceplate");
 @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,SkewFaceplateTest::run));}
 @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1400,0,true)));}
 static final int[][] ROOTS={{2,1},{-2,-1},{-1,2},{1,-2}};
 static void roots(ServerLevel l,BlockPos bed,int mirror,boolean set){for(var xy:ROOTS)GearboxWorksTests.put(l,bed.offset(xy[0],0,mirror*xy[1]),set?INDEX_BEARING.get():Blocks.AIR);}
 static int cost(ServerLevel l,BlockPos p){var f=EnergyBuffer.storedJ(l,p,l.getBlockState(p));return f==0?0:32000-f;}
 static void run(GameTestHelper t){
   var l=t.getLevel();var at=t.absolutePos(new BlockPos(6,2,5));var cell=RimHandlingTest.build(l,at,false);var core=at.below();
   for(var d:List.of(NORTH,SOUTH,EAST,WEST))for(int i=1;i<=2;i++)GearboxWorksTests.put(l,at.relative(d,i),PLANT_FRAME.get());
   roots(l,at,1,true);GearboxWorksTests.put(l,at.offset(-2,0,-1),Blocks.AIR);
   // Unbalanced footing can remain in the player's build, but is not treated as a rotating jaw.
   GearboxWorksTests.put(l,at.offset(2,0,2),INDEX_BEARING.get());
   GearboxWorksTests.put(l,cell.power(),Blocks.AIR);var st=STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,EAST);
   l.setBlockAndUpdate(cell.power(),st);MachinePorts.resolve(l,cell.power(),st).with(MachinePorts.Role.WATER,WEST).with(MachinePorts.Role.FUEL,SOUTH).with(MachinePorts.Role.POWER_OUT,EAST).write(l,cell.power(),st);
   var coal=GearboxWorksTests.barrel(l,cell.power().south());var water=GearboxWorksTests.barrel(l,cell.power().west());
   SpindleTurnoutTest.fill(coal,new ItemStack(Items.COAL));SpindleTurnoutTest.fill(water,new ItemStack(Items.WATER_BUCKET));
   SpindleTurnoutTest.fill(cell.stock(),new ItemStack(TurnWork.forgedRing()),new ItemStack(PRECISION_BEARING.get()));
   var thin=TurnWork.Ring.fit(VoxelPlant.refresh(l,core),at);
   t.assertTrue(thin!=null&&thin.plan().axes().size()==1&&thin.plan().clearance()==0&&!thin.fits(FormedBoring.WHEEL_RIM),"Outer box 5x5, but only one balanced diagonal: no supported aperture");
   int[] before={0};var original=new TurnWork.Ring[1];var saved=new TurnIndex[1];
   t.startSequence().thenExecuteAfter(35,()->{
     t.assertTrue(coal.countItem(Items.COAL)==1&&!RimHandling.clamped(l,at),"A wide AABB without opposing feet consumes no coal and never claims the forging");
     GearboxWorksTests.put(l,at.offset(-2,0,-1),INDEX_BEARING.get());var s=VoxelPlant.refresh(l,core);var ring=TurnWork.Ring.fit(s,at);original[0]=ring;
     t.assertTrue(ring!=null&&ring.rx()==0&&ring.rz()==0&&ring.plan().skew().length==2&&ring.plan().axes().size()==2&&ring.plan().clearance()>1.57&&ring.plan().clearance()<1.59&&ring.tariff()==540&&ring.fits(FormedBoring.WHEEL_RIM),"Four real diagonal jaws grip a 3.16-block diameter disc via dogleg frames");
     t.assertTrue(FormedBoring.fittedRing(l,at.offset(2,0,1),s)!=null&&FormedBoring.fittedRing(l,at.offset(2,0,2),s)==null,"The inactive fifth shoe doesn't show a fictitious rotating arm");
   }).thenWaitUntil(()->t.assertTrue(ProcessBuffer.get(l,at,false).joules()>=6000,"Two real sectors on the skew table"))
     .thenExecute(()->{
       var bed=ProcessBuffer.get(l,at,false);before[0]=cost(l,cell.power());
       var copy=(ProcessBuffer)BlockEntity.loadStatic(at,l.getBlockState(at),bed.saveWithFullMetadata(l.registryAccess()),l.registryAccess());saved[0]=copy.turn;
       t.assertTrue(saved[0].fits(original[0])&&saved[0].skewArms().length==2&&bed.turn.hasRing,"The actual signed support geometry and stock survive serialization");
       roots(l,at,1,false);roots(l,at,-1,true);var mirror=TurnWork.Ring.fit(VoxelPlant.refresh(l,core),at);
       t.assertTrue(mirror!=null&&mirror.fits(FormedBoring.WHEEL_RIM)&&Math.abs(mirror.plan().clearance()-original[0].plan().clearance())<.0001&&!saved[0].fits(mirror),"A mirrored setup has equal diameter but is not the workpiece's original angular datum");
     }).thenExecuteAfter(34,()->{
       var bed=ProcessBuffer.get(l,at,false);t.assertTrue(cost(l,cell.power())==before[0]&&bed.joules()==6000&&bed.turn.hasRing&&cell.finished().isEmpty(),"A shape swap cannot advance, lose or duplicate a partly cut ring");
       roots(l,at,-1,false);roots(l,at,1,true);VoxelPlant.refresh(l,core);
     }).thenWaitUntil(()->t.assertTrue(cell.finished().countItem(BULL_WHEEL_ITEM.get())==1,"Finish after restoring actual shoe positions; J="+cost(l,cell.power())))
     .thenExecute(()->{t.assertTrue(cost(l,cell.power())==28320&&coal.isEmpty()&&water.countItem(Items.BUCKET)==1&&cell.stock().isEmpty(),"One real coal batch pays for longer diagonal index, with only one set of parts");
        System.out.println("SKEW_FACEPLATE_PASS bounding_box=5x5 missing_mate_burn=0 balanced_tips=(2,1),(-2,-1),(-1,2),(1,-2) axes=2 empty_cardinals=true supported_diameter=3.16 inactive_unpaired=1 mirrored_equal_size_pauses=true machining_J=24000 angular_J=4320 gear_24t=1 fuel_coal=1");}).thenSucceed();
 }
}
