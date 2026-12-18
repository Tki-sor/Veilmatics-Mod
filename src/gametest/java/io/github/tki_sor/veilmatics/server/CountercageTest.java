package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.*;
import net.minecraft.core.*;import net.minecraft.core.registries.Registries;import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.*;import net.minecraft.network.chat.Component;import net.minecraft.resources.*;import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;import net.minecraft.world.entity.item.ItemEntity;import net.minecraft.world.item.*;import net.minecraft.world.level.block.*;import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;import net.neoforged.fml.common.EventBusSubscriber;import net.neoforged.neoforge.event.RegisterGameTestsEvent;import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class CountercageTest{
 private static final Identifier ID=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"mine_freight_return");
 @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,CountercageTest::run));}
 @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
   new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"workshop_test"),12000,0,true)));}
 private static BlockPos site(ServerLevel l,BlockPos p){
  // The pneumatic mine also uses a genuine deposit and preserves its world.
  // Own a different district and chunk ticket instead of reusing its lift bay.
  int cx=DeepLodes.cell(p.getX())+23,cz=DeepLodes.cell(p.getZ())-37;
  for(int r=0;r<9;r++)for(int i=-r;i<=r;i++)for(int j=-r;j<=r;j++)if(Math.max(Math.abs(i),Math.abs(j))==r){
   var q=new BlockPos(64*(cx+i)+54,213,64*(cz+j)+52);var d=DeepLodes.at(l.getSeed(),q.getX(),q.getZ());if(d.present())return q;
  }throw new IllegalStateException("No available natural mineral deposit");
 }
 private static void set(ServerLevel l,Set<BlockPos> cells,BlockPos p,BlockState s){cells.add(p);l.setBlockAndUpdate(p,s);}
 private static void set(ServerLevel l,Set<BlockPos> cells,BlockPos p,Block b){set(l,cells,p,b.defaultBlockState());}
 private static Container box(ServerLevel l,BlockPos p){return (Container)l.getBlockEntity(p);}
 private static int count(ServerLevel l,BlockPos p,Item item){var c=box(l,p);return c==null?-1:c.countItem(item);}
 private static int power(ServerLevel l,BlockPos p){return EnergyBuffer.storedJ(l,p,l.getBlockState(p));}
 private static void run(GameTestHelper t){
  var l=t.getLevel();var foot=site(l,t.absolutePos(BlockPos.ZERO));var core=foot.south();var sheave=foot.above(2);var tip=sheave.east();
  var high=sheave.west();var low=foot.below().west();var src=high.west();var dst=low.west();
  var seam=foot.below().north(2);var bin=tip.east();var boiler=core.south(2);var cells=new LinkedHashSet<BlockPos>();
  var dep=DeepLodes.at(l.getSeed(),seam.getX(),seam.getZ());var item=dep.material()==DeepLodes.Material.COPPER?Items.RAW_COPPER:Items.RAW_IRON;
  var piece=new ItemStack(MINE_GALLERY_ITEM.get(),2);piece.set(DataComponents.CUSTOM_NAME,Component.literal("A-17 mine rail"));
  int[] original={0};int x=foot.getX()>>4,z=foot.getZ()>>4;var forced=new ArrayList<net.minecraft.world.level.ChunkPos>();
  for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++){
   if(l.setChunkForced(x+dx,z+dz,true))forced.add(new net.minecraft.world.level.ChunkPos(x+dx,z+dz));
   l.getChunk(x+dx,z+dz);
  }
  t.startSequence().thenWaitUntil(()->t.assertTrue(MechanicalPressBlock.active(l,foot),"Natural deposit chunk active"))
  .thenExecute(()->{
   for(int xx=-2;xx<=2;xx++)for(int y=-1;y<=3;y++)for(int zz=-2;zz<=3;zz++)t.assertTrue(l.getBlockState(foot.offset(xx,y,zz)).isAir(),"Isolated, unoccupied shaft");
   original[0]=DeepLodeReserves.remaining(l,seam);set(l,cells,foot,SHAFT_COLLAR.get());set(l,cells,foot.above(),SKIP_GUIDE.get());set(l,cells,sheave,HEAD_SHEAVE.get());
   set(l,cells,tip,ORE_TIPPLER.get().defaultBlockState().setValue(PitWorks.Tippler.FACE,Direction.EAST));set(l,cells,bin,Blocks.BARREL);
   set(l,cells,foot.below(),MINE_GALLERY.get());set(l,cells,foot.below().north(),ORE_DRAWBELL.get().defaultBlockState().setValue(MineDrifts.Drawbell.FACE,Direction.NORTH));set(l,cells,seam,Blocks.STONE);
   var dock=COUNTERCAGE_DOCK.get().defaultBlockState().setValue(PitBackhaul.FACE,Direction.WEST);set(l,cells,high,dock);set(l,cells,low,dock);
   set(l,cells,src,Blocks.BARREL);set(l,cells,dst,Blocks.BARREL);box(l,src).setItem(0,piece.copy());
   set(l,cells,core,PIT_WINDER.get());set(l,cells,core.south(),POWER_CABLE.get());set(l,cells,boiler,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,Direction.NORTH).setValue(SteamGeneratorBlock.CHARGE,4));
   var body=VoxelPlant.refresh(l,core);t.assertTrue(body.formed()&&PitWorks.survey(body).getFirst().returnDocks().size()==1,"Same physical shaft joins upper return gear and underground store rail");
   t.assertTrue(l.getBlockState(low).getValue(PitBackhaul.LOWER)&&!l.getBlockState(high).getValue(PitBackhaul.LOWER),"Actual lower gallery selects the right model");
  }).thenWaitUntil(()->t.assertValueEqual(count(l,bin,item),dep.grade(),"First real ore skip delivered"))
  .thenExecute(()->{
   var h=ProcessBuffer.get(l,foot,false);t.assertTrue(h.pitCargo!=null&&h.pitCargo.item.getCount()==1,"One real workpiece leaves the upper warehouse");
   t.assertValueEqual(power(l,boiler),11600,"No brake discount before freight has actually descended");
   t.assertValueEqual(box(l,src).countItem(MINE_GALLERY_ITEM.get()),1,"Two supplied, one remaining before descent");
   set(l,cells,tip.above(),Blocks.REDSTONE_BLOCK);set(l,cells,high.below(),Blocks.STONE);
   var r=l.registryAccess();var saved=h.saveWithoutMetadata(r);h.pitCargo=null;h.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING,r,saved));
   t.assertTrue(h.pitCargo!=null&&ItemStack.isSameItemSameComponents(h.pitCargo.item,piece),"Named rail survives save/reload while in flight");
   t.assertTrue(!h.getUpdateTag(r).toString().contains("A-17"),"Public cage model sync never leaks custom item data");
  }).thenExecuteAfter(55,()->{
   var h=ProcessBuffer.get(l,foot,false);t.assertTrue(h.pitCargo!=null&&!h.pitCargo.moving,"A blocked shaft visibly parks its paid cargo");
   t.assertTrue(box(l,dst).isEmpty()&&h.pitBrakeJ==0,"A stopped crate does not earn braking work");
   set(l,cells,high.below(),Blocks.AIR);for(int i=0;i<box(l,dst).getContainerSize();i++)box(l,dst).setItem(i,new ItemStack(Items.COBBLESTONE,64));
  }).thenExecuteAfter(65,()->{
   var h=ProcessBuffer.get(l,foot,false);t.assertTrue(h.pitCargo!=null&&h.pitCargo.elapsed==h.pitCargo.time&&!h.pitCargo.moving&&h.pitBrakeJ==0,
       "Full receiving store stops the cage at the bottom; rail stays in real escrow");
   box(l,dst).removeItem(0,64);
  }).thenWaitUntil(()->t.assertValueEqual(count(l,dst,MINE_GALLERY_ITEM.get()),1,"Actual supply rail arrives"))
  .thenExecute(()->{
   var h=ProcessBuffer.get(l,foot,false);t.assertTrue(h.pitCargo==null&&h.pitBrakeJ==300&&ItemStack.isSameItemSameComponents(box(l,dst).getItem(0),piece),"Physical three-block descent banks 300J, preserves item components exactly");
   set(l,cells,tip.above(),Blocks.AIR);
  }).thenWaitUntil(()->t.assertValueEqual(count(l,bin,item),2*dep.grade(),"Powered second ore trip discharges"))
  .thenExecute(()->{
   var h=ProcessBuffer.get(l,foot,false);t.assertTrue(h.pitCargo!=null&&h.pitBrakeJ==0,"Second rail departs, first brake credit fully spent");
   t.assertValueEqual(power(l,boiler),7500,"Two 4.4kJ lifts minus one actual 300J braking return");
   t.assertValueEqual(DeepLodeReserves.remaining(l,seam),original[0]-2*dep.grade(),"Finite deposit is paid only for real shipped ore");
   set(l,cells,foot,Blocks.AIR);
   var drops=l.getEntitiesOfClass(ItemEntity.class,new net.minecraft.world.phys.AABB(foot).inflate(2),e->ItemStack.isSameItemSameComponents(e.getItem(),piece));
   t.assertValueEqual(drops.stream().mapToInt(e->e.getItem().getCount()).sum(),1,"Dismantled loaded collar drops the one actual in-flight rail, not a copy");
   t.assertTrue(box(l,src).isEmpty()&&count(l,dst,MINE_GALLERY_ITEM.get())==1,"Exactly two named construction pieces accounted");
   System.out.println("VEIL_COUNTERCAGE: two real ore batches, 4400J + 4100J; three-block descent banked 300J only on physical named rail delivery; blocked shaft+full store pause, save reload preserved cargo, dismantling dropped second rail exactly once.");
   for(var p:new ArrayList<>(cells).reversed())l.setBlockAndUpdate(p,Blocks.AIR.defaultBlockState());for(var c:forced)l.setChunkForced(c.x(),c.z(),false);
  }).thenSucceed();
 }
}
