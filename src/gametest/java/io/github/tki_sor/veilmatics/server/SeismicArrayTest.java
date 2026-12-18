package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class SeismicArrayTest{
 private static final Identifier ID=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"field_seismic_survey");
 @SubscribeEvent public static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,SeismicArrayTest::run));}
 @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
  new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"workshop_test"),12000,0,true)));}
 static void place(ServerLevel l,Set<BlockPos> touched,BlockPos p,BlockState state){touched.add(p);l.setBlockAndUpdate(p,state);}
 static void place(ServerLevel l,Set<BlockPos> touched,BlockPos p,Block b){place(l,touched,p,b.defaultBlockState());}
 static int stored(ServerLevel l,BlockPos b){return EnergyBuffer.storedJ(l,b,l.getBlockState(b));}
 static int code(long seed,int x,int z){return switch(DeepLodes.at(seed,x*64+32,z*64+32).material()){case IRON->1;case COPPER->2;default->0;};}
 static BlockPos isolate(ServerLevel l,BlockPos origin){
  for(int n=0;n<200;n++){
   int cx=DeepLodes.cell(origin.getX())+36+n,cz=DeepLodes.cell(origin.getZ())+33;int a=code(l.getSeed(),cx+1,cz);
   if(a==0||a==(code(l.getSeed(),cx+1,cz+1)|code(l.getSeed(),cx+1,cz-1)|a)||l.hasChunk((cx+1)*4+2,cz*4+2))continue;
   return new BlockPos(cx*64+6,229,cz*64+7);
  }throw new IllegalStateException("No mixed natural district suitable for a narrow-vs-wide comparison");
 }
 static void run(GameTestHelper t){
  var l=t.getLevel();var h=isolate(l,t.absolutePos(BlockPos.ZERO));var p=h.south();var tmp=h.east(2);var end=h.east(5);
  var boiler=p.south(2);var wire=p.south();int x=h.getX()>>4,z=h.getZ()>>4;var owned=new ArrayList<net.minecraft.world.level.ChunkPos>();for(int ix=x-1;ix<=x+1;ix++)for(int iz=z-1;iz<=z+1;iz++){if(l.setChunkForced(ix,iz,true))owned.add(new net.minecraft.world.level.ChunkPos(ix,iz));l.getChunk(ix,iz);}
  int ox=DeepLodes.cell(h.getX()),oz=DeepLodes.cell(h.getZ());long seed=l.getSeed();var cells=new LinkedHashSet<BlockPos>();
  var viewer=new FakePlayer(l,new GameProfile(UUID.randomUUID(),"field_geologist"));viewer.setPos(Vec3.atBottomCenterOf(p.south()));
  var face=new BlockHitResult(Vec3.atCenterOf(p),Direction.SOUTH,p,false);
  int[] paid={0};SeismicSection.Record[] broad={null};
  t.startSequence().thenWaitUntil(()->t.assertTrue(MechanicalPressBlock.active(l,h),"Original district loaded, observation districts not loaded"))
   .thenExecute(()->{
    for(int dx=0;dx<=5;dx++)for(int dy=-1;dy<=2;dy++)for(int dz=-1;dz<=3;dz++)
        t.assertTrue(l.getBlockState(h.offset(dx,dy,dz)).isAir(),"Do not overwrite another test or the landscape");
    place(l,cells,h,DROP_HAMMER.get());place(l,cells,h.above(),PLANT_FRAME.get());place(l,cells,h.below(),Blocks.STONE);
    place(l,cells,p,SEISMIC_RECORDER.get());place(l,cells,h.east(),PLANT_FRAME.get());place(l,cells,tmp,GEOPHONE.get());
    place(l,cells,wire,POWER_CABLE.get());place(l,cells,boiler,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,Direction.NORTH).setValue(SteamGeneratorBlock.CHARGE,3));
    var shape=VoxelPlant.refresh(l,p);t.assertTrue(shape.formed(),"One tall frame and a two-block baseline form the compact array");
    var recorder=SEISMIC_RECORDER.get();recorder.useWithoutItem(l.getBlockState(p),l,p,viewer,face);
   }).thenExecuteAfter(45,()->{
    var b=ProcessBuffer.get(l,p,false);t.assertTrue(b.seismic==null||b.seismic.sheet==null,"A suspended geophone does not measure the ground");
    t.assertValueEqual(stored(l,boiler),12000,"No phantom sweep energy");
    place(l,cells,tmp.below(),Blocks.ANDESITE);SEISMIC_RECORDER.get().useWithoutItem(l.getBlockState(p),l,p,viewer,face);
   }).thenWaitUntil(()->{
    var b=ProcessBuffer.get(l,p,false);t.assertTrue(b.seismic!=null&&b.seismic.sheet!=null,"First ground survey completed");
   }).thenExecute(()->{
    var b=ProcessBuffer.get(l,p,false);broad[0]=b.seismic.sheet;
    int actual=code(seed,ox+1,oz)|code(seed,ox+1,oz+1)|code(seed,ox+1,oz-1);
    t.assertTrue(broad[0].thermal().isEmpty(),"unmodified geophones do not promise a thermal survey");
    t.assertValueEqual(broad[0].echoes(),List.of(new SeismicSection.Echo(2,1,actual,false)),"Single geophone reports the actual mixed three-district corridor");
    t.assertValueEqual(stored(l,boiler),10000,"Exactly 2 kJ for the one-high impact");
    t.assertTrue(l.getBlockState(h).getValue(SeismicArray.STRUCK),"Actual paid impulse selects lowered weight");
    viewer.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.PAPER));
    SEISMIC_RECORDER.get().useItemOn(viewer.getMainHandItem(),l.getBlockState(p),l,p,viewer,InteractionHand.MAIN_HAND,face);
    t.assertValueEqual(SeismicSection.read(viewer.getMainHandItem()),broad[0],"A real blank sheet becomes the carried historical survey");
    t.assertTrue(!PaperCopy.plain(viewer.getMainHandItem()),"Printed section cannot be used as free blank paper");
    viewer.setItemInHand(InteractionHand.OFF_HAND,viewer.getMainHandItem());viewer.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
    place(l,cells,h.above(2),PLANT_FRAME.get());for(int i=2;i<=5;i++)place(l,cells,h.east(i),PLANT_FRAME.get());
    for(var q:List.of(end.north(),end.south())){place(l,cells,q,GEOPHONE.get());place(l,cells,q.below(),Blocks.STONE);}
    for(var q:List.of(end.north(),end.south())){
        place(l,cells,q.below(2),BORE_EXCHANGER.get());place(l,cells,q.below(3),Blocks.ANDESITE);
    }
    var enlarged=VoxelPlant.refresh(l,p);t.assertTrue(enlarged.formed()&&enlarged.bounds().x()==6&&enlarged.bounds().y()==3,"Actual T-shaped array six wide, three tall instead of a filled bounding box");
    SeismicArray.arm(l,enlarged,h);
   }).thenWaitUntil(()->{var b=ProcessBuffer.get(l,p,false);t.assertTrue(b.joules()>0&&b.seismic.armed!=null,"Second impulse is part-paid");})
   .thenExecute(()->{
    var b=ProcessBuffer.get(l,p,false);paid[0]=b.joules();place(l,cells,wire,Blocks.AIR);
    var reg=l.registryAccess();var state=b.saveWithoutMetadata(reg);b.seismic=null;b.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING,reg,state));
    t.assertTrue(h.equals(b.seismic.armed)&&broad[0].equals(b.seismic.sheet),"Old sheet and true selected source survive reload");
   }).thenExecuteAfter(40,()->{
    var b=ProcessBuffer.get(l,p,false);t.assertValueEqual(b.joules(),paid[0],"No scan or unpaid recharge during outage");
    t.assertTrue(!l.getBlockState(h).getValue(SeismicArray.STRUCK),"Raised until an actual second impact");
    place(l,cells,wire,POWER_CABLE.get());
   }).thenWaitUntil(()->t.assertTrue(ProcessBuffer.get(l,p,false).seismic.armed==null,"Second impulse finished"))
   .thenExecute(()->{
    var b=ProcessBuffer.get(l,p,false);var chart=b.seismic.sheet;
    t.assertValueEqual(chart.echoes(),List.of(new SeismicSection.Echo(2,1,code(seed,ox+1,oz),true),new SeismicSection.Echo(2,2,code(seed,ox+2,oz),true)),
            "Two splayed geophones and extra mast resolve the true single-cell section at 64 and 128 blocks");
    t.assertTrue(!chart.equals(broad[0])&&SeismicSection.read(viewer.getOffhandItem()).equals(broad[0]),"Historical field copy is not overwritten by the new shot");
    t.assertValueEqual(chart.thermal().size(),2,"two calibrated geophones resolve two heated beds in the measured direction");
    for(var mark:chart.thermal()){
        var field=FormationHeat.at(seed,new BlockPos((ox+mark.band())*64+32,0,oz*64+32));
        t.assertTrue(mark.narrow()&&mark.dir()==2&&mark.low()<=field.top()&&mark.high()>=field.top()
                &&mark.high()-mark.low()==7&&mark.wattsLow()==field.flux()*20&&mark.wattsHigh()==mark.wattsLow(),"heat survey matches the real well depth and sustained thermal rate in that field");
    }
    t.assertValueEqual(SeismicSection.read(chart.sheet()),chart,"paper preserves the thermal cross-section");
    t.assertTrue(chart.thermal().size()>0&&!ThermalSection.navigate(chart,l,h).getString().isBlank(),"field bearings can be read from a carried report");
    t.assertValueEqual(stored(l,boiler),6000,"2 kJ first shot plus 4 kJ second shot, including saved charge");
    t.assertTrue(!l.hasChunk((ox+1)*4+2,oz*4+2)&&!l.hasChunk((ox+2)*4+2,oz*4+2),"Survey must not load remote terrain");
    System.out.println("VEIL_THERMAL: paid two-channel seismic profile, substantive eight-block heat depth interval and actual sustained watts at 64/128 blocks, no remote chunk loaded: "+chart.thermal());
    System.out.println("VEIL_SEISMIC: three cells wide -> one cell wide, one -> two measured bands at 64 and 128 blocks. 2000J+4000J, 1 copied sheet, grounded T-geometry, outage + save retained charge; distant districts never loaded. East masks "+broad[0].echoes()+" -> "+chart.echoes());
    for(var q:new ArrayList<>(cells).reversed())l.setBlockAndUpdate(q,Blocks.AIR.defaultBlockState());for(var cp:owned)l.setChunkForced(cp.x(),cp.z(),false);
   }).thenSucceed();
 }
}
