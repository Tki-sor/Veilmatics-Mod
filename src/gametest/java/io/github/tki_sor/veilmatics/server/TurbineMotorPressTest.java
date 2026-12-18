package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.SteamTrainProductionTest.*;
import static net.minecraft.core.Direction.*;
import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class TurbineMotorPressTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","steam_motor_shaft_flywheel_press");
    @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,TurbineMotorPressTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(
        ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1600,0,true)));}
    static void run(GameTestHelper t){
        var l=t.getLevel();var root=t.absolutePos(new BlockPos(6,6,6)).above(12);
        var pins=new ArrayList<ChunkPos>();
        for(int x=root.west(12).getX()>>4;x<=root.east(12).getX()>>4;x++)for(int z=root.north(9).getZ()>>4;z<=root.south(14).getZ()>>4;z++){
            if(l.setChunkForced(x,z,true))pins.add(new ChunkPos(x,z));l.getChunk(x,z);
        }
        Works[] w={null};TurbineMotorPressLine.Line[] work={null};long[] paid={0};
        t.startSequence().thenWaitUntil(()->t.assertTrue(PowerCableBlock.activePosition(l,root.west(7).south(10)),"The shared plant is loaded"))
         .thenExecute(()->{
             w[0]=build(l,root,SteamTrainDrawings.Arrangement.FLOOR,t::assertTrue);
             // The turbine witness normally has an electrolysis demand. This test meters 00 alone.
             l.removeBlock(w[0].cell(),false);
             work[0]=TurbineMotorPressLine.attach(l,root);var line=work[0];
             t.assertTrue(line.press().source==null && line.detents()==0 && EnergyBuffer.storedJ(l,line.motor().west(),l.getBlockState(line.motor().west()))==0,"No private steam, accumulator or starter charge");
             t.assertTrue(MechanicalPressBlock.shopCoupled(l,line.press().drive,WEST),"Motor is physically coupled through the installed horizontal axle");
             line.shaft(false);line.load(2);
         }).thenIdle(35).thenExecute(()->{
             var line=work[0];t.assertTrue(!MechanicalPressBlock.shopCoupled(l,line.press().drive,WEST) && line.plates()==0 && w[0].wheel().deliveredJ()==0,"No mechanical shaft means no work or electric charge");
             line.shaft(true);
         }).thenWaitUntil(()->t.assertTrue(work[0].press().run().actualJ()>0,"The motor actually paid a forming stroke: generator="+w[0].wheel().deliveredJ()+" starter="+EnergyBuffer.storedJ(l,work[0].motor().west(),l.getBlockState(work[0].motor().west()))+" motor="+work[0].detents()+" phase="+work[0].press().run().working()+" source="+PowerCableBlock.supplyForMotor(l,work[0].motor(),work[0].motor(),null,false)))
         .thenExecute(()->{paid[0]=work[0].press().run().actualJ();work[0].shaft(false);})
         .thenIdle(30).thenExecute(()->{
             var line=work[0];t.assertTrue(line.press().run().actualJ()==paid[0],"Opening a live axle freezes the die instead of buying a phantom stroke");
             line.shaft(true);
         }).thenWaitUntil(()->t.assertTrue(work[0].plates()==2,"Two real plates in the unloading crate; phase="+work[0].press().run().working()+" motor="+work[0].detents()+" paid="+work[0].press().run().actualJ()+" gen="+w[0].wheel().deliveredJ()))
         .thenExecute(()->{var line=work[0];
             t.assertTrue(line.press().run().actualJ()==7200 && w[0].wheel().deliveredJ()==10_000 && line.detents()==0,"Two real 5 kJ winds yield two 4 kJ electric pulses and 36 mechanical detents and exactly two 3.6 kJ stampings");
             t.assertTrue(line.press().box(line.press().in(0)).countItem(Items.IRON_INGOT)==0 && line.press().laneWip(0)==0 && w[0].wheel().strokes()>0,"No hidden input or stranded billet; finite turbine actually admitted steam");
             System.out.println("TURBINE_00_PASS ingots=2 plates=2 turbine=10000J motor=8000J shaft=7200J feed=oneBoiler actualMotor=original cutHold="+paid[0]);
             for(var c:pins)l.setChunkForced(c.x(),c.z(),false);
         }).thenSucceed();
    }
}
