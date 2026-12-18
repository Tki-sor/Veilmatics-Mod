package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import static io.github.tki_sor.veilmatics.server.MechanicalPressBlock.DriveIntent.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
@EventBusSubscriber(modid="veilmatics")
public final class MillwheelGameTests{
 static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","bucket_wheel_house");
 @SubscribeEvent static void fn(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,MillwheelGameTests::run));}
 @SubscribeEvent static void test(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","press_test"),720,0,true)));}
 static void tank(GameTestHelper t,BlockPos p,Direction f,int water){var l=t.getLevel();EnginePumpTest.tank(l,p,f);
  if(water>0){var handler=l.getCapability(Capabilities.Fluid.BLOCK,p,f);try(var tx=Transaction.openRoot()){t.assertValueEqual(handler.insert(0,FluidResource.of(Fluids.WATER),water,tx),water,"real source water");tx.commit();}}
 }
 static Container[] mill(ServerLevel l,BlockPos port,Direction out){
  l.setBlockAndUpdate(port.relative(out),SHAFT.get().defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS,out.getAxis()));
  var p=port.relative(out,2);var st=WIRE_MILL.get().defaultBlockState();l.setBlockAndUpdate(p,st);
  MachinePorts.resolve(l,p,st).with(MachinePorts.Role.SHAFT,out.getOpposite()).with(MachinePorts.Role.POWER,out.getOpposite()).with(MachinePorts.Role.FEED,SOUTH).with(MachinePorts.Role.PRODUCT,NORTH).write(l,p,st);
  return new Container[]{EnginePumpTest.bin(l,p.south()),EnginePumpTest.bin(l,p.north())};
 }
 static void install(ServerLevel l,BlockPos c,boolean wide){MillwheelPlan.sample(wide).raw().forEach((p,s)->l.setBlockAndUpdate(c.offset(p),s));VoxelPlant.refresh(l,c);}
 static void run(GameTestHelper t){
  var l=t.getLevel();var s=t.absolutePos(new BlockPos(3,4,3)).above(8);var b=s.south(11);var rock=s.north().above();var pins=new ArrayList<ChunkPos>();
  for(int x=(s.getX()-4)>>4;x<=(s.getX()+5)>>4;x++)for(int z=(s.getZ()-4)>>4;z<=(b.getZ()+4)>>4;z++){if(l.setChunkForced(x,z,true))pins.add(new ChunkPos(x,z));l.getChunk(x,z);}
  var sSrc=s.east(2).above();var sDst=s.east(2).below();var bSrc1=b.west(2).above(2);var bDst1=b.west(2).below(2);var bSrc2=b.east(4).above(2);var bDst2=b.east(4).below(2);
  var mills=new Container[2][];int[] saved=new int[2];
  t.startSequence().thenWaitUntil(()->t.assertTrue(MechanicalPressBlock.active(l,s)&&MechanicalPressBlock.active(l,b),"physical plant loaded")).thenExecute(()->{
   l.setBlockAndUpdate(rock,Blocks.STONE.defaultBlockState());install(l,s,false);install(l,b,true);
   var small=VoxelPlant.read(l,s);var large=VoxelPlant.read(l,b);
   t.assertTrue(small.formed()&&small.bounds().x()==3&&small.bounds().y()==3&&small.bounds().z()==3,"compact real 3-cube envelope");
   t.assertTrue(large.formed()&&large.bounds().x()==5&&large.bounds().y()==5&&large.bounds().z()==5&&large.parts().size()<30,"asymmetric live 5-cube housing, most cells open");
   var rotor=MillwheelDrive.core(l,large);t.assertTrue(rotor.form.rows().size()==2&&rotor.form.spoons()==8&&rotor.form.jets().size()==2,"both hand-fitted rows have their own nozzle");
   l.setBlockAndUpdate(b.east(2).north(),Blocks.AIR.defaultBlockState());t.assertTrue(!VoxelPlant.refresh(l,b).formed(),"missing opposed bucket prevents a new rotor");
   install(l,b,true);
   tank(t,sSrc,WEST,4000);tank(t,sDst,WEST,0);tank(t,bSrc1,EAST,2000);tank(t,bSrc2,WEST,2000);
   // Only one tail is initially connected and elevated above the incoming
   // water. The second real, lower tail is opened in the next step.
   l.setBlockAndUpdate(bDst1,FLUID_PIPE.get().defaultBlockState());
   for(int n=0;n<6;n++)l.setBlockAndUpdate(bDst1.west().above(n),FLUID_PIPE.get().defaultBlockState());
   tank(t,bDst1.west().above(6),DOWN,0);
  }).thenIdle(60).thenExecute(()->{
   var small=MillwheelDrive.core(l,VoxelPlant.read(l,s));var big=MillwheelDrive.core(l,VoxelPlant.read(l,b));
   t.assertTrue(small!=null&&small.water()==0&&ProcessBuffer.water(l,sSrc)==4000,"a solid block in the sweep prevents water and power");
   t.assertTrue(big!=null&&big.water()==0&&ProcessBuffer.water(l,bSrc1)+ProcessBuffer.water(l,bSrc2)==4000,"a flooded outlet cannot generate head");
   for(int n=0;n<=6;n++)l.setBlockAndUpdate(bDst1.west().above(n),Blocks.AIR.defaultBlockState());
   tank(t,bDst1,EAST,0);tank(t,bDst2,WEST,0);
   l.setBlockAndUpdate(rock,Blocks.AIR.defaultBlockState());
   mills[0]=mill(l,s.west(),WEST);mills[1]=mill(l,b.west(),WEST);
  }).thenWaitUntil(()->{
   var se=MillwheelDrive.core(l,VoxelPlant.read(l,s));var be=MillwheelDrive.core(l,VoxelPlant.read(l,b));
   t.assertTrue(se!=null&&se.water()==4000,"all 4 buckets pass compact rotor; state "+(se==null?"unformed":se.condition+" "+se.water()+" tanks="+ProcessBuffer.water(l,sSrc)+","+ProcessBuffer.water(l,sDst)));
   t.assertTrue(be!=null&&be.water()==4000,"both actual inlets drain into the large wheel; state "+(be==null?"unformed":be.condition+" "+be.water()+" tanks="+ProcessBuffer.water(l,bSrc1)+","+ProcessBuffer.water(l,bSrc2)+","+ProcessBuffer.water(l,bDst1)+","+ProcessBuffer.water(l,bDst2)));
  }).thenExecute(()->{
   var se=MillwheelDrive.core(l,VoxelPlant.read(l,s));var be=MillwheelDrive.core(l,VoxelPlant.read(l,b));saved[0]=se.stored();saved[1]=be.stored();
   t.assertTrue(saved[0]>0&&saved[1]>saved[0],"the deeper useful fall captures more work from the same four buckets");
   t.assertValueEqual(ProcessBuffer.water(l,sDst),4000,"small tail got its real water");t.assertValueEqual(ProcessBuffer.water(l,bDst1)+ProcessBuffer.water(l,bDst2),4000,"large tails got all real water");
   t.assertTrue(!MillwheelDrive.turn(l,s.west(),WEST,3,PREVIEW).running()&&MillwheelDrive.turn(l,b.west(),WEST,3,PREVIEW).running(),"larger active diameter passes a three-tooth load; compact wheel cannot");
   for(var line:mills){line[0].setItem(0,new ItemStack(COPPER_STRIP.get(),1));line[0].setChanged();}
  }).thenWaitUntil(()->t.assertTrue(mills[0][1].countItem(COPPER_WIRE.get())==2&&mills[1][1].countItem(COPPER_WIRE.get())==2,"each real waterwheel draws one strip into two wires without electricity")).thenExecute(()->{
   var se=MillwheelDrive.core(l,VoxelPlant.read(l,s));var be=MillwheelDrive.core(l,VoxelPlant.read(l,b));
   t.assertValueEqual(se.stored()+se.delivered(),(long)saved[0],"smaller wheel conserved work");t.assertValueEqual(be.stored()+be.delivered(),(long)saved[1],"larger wheel conserved work");
   System.out.println("MILLWHEEL_HOUSE_PASS true 3^3 one row vs open 5^3 two unequal rows, each actually passed 4000 mB; recovered "+saved[0]+"/"+saved[1]+" J, paid "+se.delivered()+"/"+be.delivered()+" J, four real copper wires, rock and flooded tail caused no debit.");
   for(var p:pins)l.setChunkForced(p.x(),p.z(),false);
  }).thenSucceed();
 }
}
