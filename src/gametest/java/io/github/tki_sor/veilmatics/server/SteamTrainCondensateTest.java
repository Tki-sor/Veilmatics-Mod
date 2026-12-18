package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static net.minecraft.core.Direction.*;
import io.github.tki_sor.veilmatics.simulation.Expansion;
import java.util.ArrayList;
import java.util.HashSet;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class SteamTrainCondensateTest {
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","compound_turbine_integrated_return");
    @SubscribeEvent static void f(RegisterEvent e){e.register(Registries.TEST_FUNCTION,d->d.register(ID,SteamTrainCondensateTest::work));}
    @SubscribeEvent static void register(RegisterGameTestsEvent e){
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
                new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),900,0,true)));
    }
    static void work(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(8,4,8)).above(9);var pins=new ArrayList<ChunkPos>();
        for(int x=(p.getX()-9)>>4;x<=(p.getX()+14)>>4;x++)for(int z=(p.getZ()-11)>>4;z<=(p.getZ()+13)>>4;z++){
            if(l.setChunkForced(x,z,true))pins.add(new ChunkPos(x,z));l.getChunk(x,z);
        }
        var yard=new SteamTrainProductionTest.Works[1];var blockers=new HashSet<BlockPos>();
        var fin=p.east().south(2);var high=fin.above();var tap=fin.east();var returnTank=tap.east(2);
        t.startSequence().thenWaitUntil(()->t.assertTrue(PowerCableBlock.activePosition(l,p)&&PowerCableBlock.activePosition(l,returnTank),"loaded shop"))
                .thenExecute(()->{
                    var w=SteamTrainProductionTest.build(l,p,SteamTrainDrawings.Arrangement.OFFSET,t::assertTrue);
                    yard[0]=w;
                    // The former external exhaust becomes a real attached
                    // bank. The former independent condenser stays entirely dry.
                    SteamTrainProductionTest.put(l,fin,TRAIN_COOLER.get());
                    SteamTrainProductionTest.put(l,high,TRAIN_COOLER.get());
                    SteamTrainProductionTest.set(l,tap,TRAIN_RETURN_TAP.get().defaultBlockState().setValue(SteamTrainBlock.Port.FACE,EAST));
                    SteamTrainProductionTest.put(l,returnTank,SURGE_TANK.get());
                    MachinePorts.resolve(l,returnTank,l.getBlockState(returnTank)).with(WATER,WEST).write(l,returnTank,l.getBlockState(returnTank));
                    VoxelPlant.refresh(l,p);
                    var line=tap.east();
                    SteamTrainProductionTest.set(l,line,FluidPipeBlock.connections(l,line,FLUID_PIPE.get().defaultBlockState(),java.util.Set.of()));
                    var s=VoxelPlant.refresh(l,p);
                    var tail=SteamTrainCondenser.layout(s,SteamTrainLayout.read(s));
                    t.assertTrue(tail.fins().size()==2&&tail.drains().size()==1
                            &&l.getBlockState(fin).getValue(SteamTrainBlock.IN_MODEL),"two real fin modules form one vertical cold deck");
                    for(var point:java.util.List.of(fin,high))for(var d:Direction.values()){
                        var wall=point.relative(d);
                        if(!s.parts().containsKey(wall)&&l.isEmptyBlock(wall)&&blockers.add(wall))
                            SteamTrainProductionTest.put(l,wall,Blocks.STONE);
                    }
                    SteamTrainProductionTest.feed(w.copper(),Items.COPPER_INGOT,1);
                }).thenWaitUntil(()->t.assertValueEqual(yard[0].product().countItem(ETCHED_CRYSTAL.get()),1,"the actual assembled machine generates power for one actual etched crystal"))
                .thenExecute(()->{
                    var w=yard[0];var r=w.wheel();
                    t.assertTrue(r.condenser().hot()==Expansion.FEED_MB&&r.condenser().cold()==0
                            &&w.returnWater().waterMb()==0&&ProcessBuffer.water(l,returnTank)==0,
                            "enclosed fins cannot make cold water or deliver the same steam twice");
                    for(var wall:blockers)SteamTrainProductionTest.put(l,wall,Blocks.AIR);
                }).thenWaitUntil(()->t.assertValueEqual(ProcessBuffer.water(l,returnTank),Expansion.FEED_MB,"real gravity tap and pipe recovered the paid steam"))
                .thenExecute(()->{
                    var w=yard[0];
                    t.assertTrue(w.wheel().condenser().stored()==0&&w.returnWater().waterMb()==0
                            &&w.wheel().admittedJ()==5000&&w.wheel().deliveredJ()==4000&&w.wheel().strokes()==1,
                            "single actual steam pulse finishes both power production and water return");
                    System.out.println("TURBINE_INTERNAL_CONDENSER_PASS: sealed two-bank cold end holds 125mB warm; opening two real vents cools and transfers all 125mB to one tank, with 4000J actual work from the same steam payment.");
                    for(var q:pins)l.setChunkForced(q.x(),q.z(),false);
                }).thenSucceed();
    }
}
