package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.SteamTrainProductionTest.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import java.util.ArrayList;

/// Trip the rough-rolling feeder in the shared metal shop. Fresh stock stays on
/// its belt; the independently fed hobbing spindle continues receiving metered steam power.
@EventBusSubscriber(modid="veilmatics")
public final class RollingFeederIsolationTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","isolate_both_rolling_feeders");
    @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,RollingFeederIsolationTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1300,0,true)));}
    private static int rawIron(ServerLevel l,CopperStripLineTest.Yard m){
        var workpiece=((TransportBlockEntity)l.getBlockEntity(m.stand().below())).cargo();
        return CopperStripLineTest.bin(l,m.source()).countItem(Items.IRON_INGOT)+(workpiece.is(Items.IRON_INGOT)?workpiece.getCount():0);
    }
    private static void run(GameTestHelper t){
        var l=t.getLevel();var root=t.absolutePos(new BlockPos(8,6,8)).above(9);
        var pins=new ArrayList<ChunkPos>();
        for(int x=root.west(12).getX()>>4;x<=root.east(18).getX()>>4;x++)for(int z=root.north(10).getZ()>>4;z<=root.south(16).getZ()>>4;z++){if(l.setChunkForced(x,z,true))pins.add(new ChunkPos(x,z));l.getChunk(x,z);}
        var branches=new BlockPos[2]; // [0] hobbing feed, [1] roughing feed; each is a distinct real cable drop
        var saved=new net.minecraft.world.level.block.state.BlockState[branches.length];
        var plant=new SteamMetalworksYardTest.Yard[1];var stops=new long[1];
        t.startSequence()
          .thenWaitUntil(()->t.assertTrue(SteamMetalworksYardTest.yardTicking(l,root),"shop chunks ticking"))
          .thenExecute(()->{
              var y=SteamMetalworksYardTest.build(l,root,t::assertTrue);plant[0]=y;
              branches[0]=y.metals().sheets().above(3).north();
              branches[1]=y.metals().roughPower();
              for(int i=0;i<branches.length;i++){saved[i]=l.getBlockState(branches[i]);t.assertTrue(saved[i].is(POWER_CABLE.get()),"existing real cable branch");}
              set(l,branches[0],Blocks.AIR.defaultBlockState());
              SteamMetalworksYardTest.fuel(y);
              feed(CopperStripLineTest.bin(l,y.metals().source()),Items.IRON_INGOT,1);
          })
          .thenWaitUntil(()->t.assertTrue(plant[0].steelBuffer().countItem(STEEL_PLATE.get())==1,"rough roll, finish and induction furnace really produced the steel awaiting the disconnected hob"))
          .thenExecute(()->{
              var y=plant[0];t.assertTrue(y.gears().isEmpty()&&y.generator().wheel().deliveredJ()==6000,"6 kJ of real upstream work and no unpowered hobbing");
              set(l,branches[1],Blocks.AIR.defaultBlockState());
              set(l,branches[0],saved[0]);
              feed(CopperStripLineTest.bin(l,y.metals().source()),Items.IRON_INGOT,2);
          })
          .thenWaitUntil(()->t.assertTrue(plant[0].gears().countItem(STEEL_GEAR.get())==2,"hob finishes the old, physically produced steel while the roughing feeder is open"))
          .thenExecute(()->{
              var y=plant[0];var m=y.metals();
              t.assertTrue(y.generator().wheel().deliveredJ()==14000&&y.steelBuffer().isEmpty(),"only the independent hob drew the additional 8 kJ");
              t.assertTrue(rawIron(l,m)==2&&CopperStripLineTest.bin(l,m.sheets()).isEmpty(),"two fresh ingots remain upstream; neither was rolled");
              stops[0]=y.generator().wheel().strokes();
          })
          .thenExecuteAfter(32,()->{
              var y=plant[0];t.assertTrue(y.generator().wheel().strokes()==stops[0]&&y.generator().wheel().deliveredJ()==14000,"isolated rolling drive did not burn an extra steam admission");
              set(l,branches[1],saved[1]);
          })
          .thenWaitUntil(()->t.assertTrue(plant[0].gears().countItem(STEEL_GEAR.get())==6,"restored feeder ran both conserved ingots through both rolling passes, the furnace and hobbing"))
          .thenExecute(()->{
              var y=plant[0];t.assertTrue(y.generator().wheel().deliveredJ()==42000&&rawIron(l,y.metals())==0&&y.steelBuffer().isEmpty(),"three raw iron, six gears, zero duplicated workpieces, 42 kJ");
              System.out.println("ROLLING_FEEDER_ISOLATION_PASS: 6 kJ physical steel held; open rolling input, restore hob -> 2 gears at 14 kJ, 2 raw iron waiting, idle stroke delta zero. Restore roll feeder -> 6 gears at 42 kJ. No steel or accumulator injection.");
              for(var q:pins)l.setChunkForced(q.x(),q.z(),false);
          }).thenSucceed();
    }
}
