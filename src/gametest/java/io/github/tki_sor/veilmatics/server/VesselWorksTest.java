package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class VesselWorksTest {
    private static final Identifier TEST=id("waterworks_volumes");
    private static Identifier id(String path){return Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,path);}
    @SubscribeEvent public static void functions(RegisterEvent e){
        e.register(Registries.TEST_FUNCTION,r->r.register(TEST,VesselWorksTest::yard));
    }
    @SubscribeEvent public static void tests(RegisterGameTestsEvent event){
        var env=event.registerEnvironment(TEST);
        event.registerTest(TEST,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,TEST),
                new TestData<>(env,id("workshop_test"),160,0,true)));
    }
    static int put(ServerLevel l,BlockPos port,Direction facing,int mb,boolean commit){
        var cap=l.getCapability(Capabilities.Fluid.BLOCK,port,facing);
        if(cap==null)return 0;
        try(var tx=Transaction.openRoot()){
            int accepted=cap.insert(0,FluidResource.of(Fluids.WATER),mb,tx);
            if(commit)tx.commit();
            return accepted;
        }
    }
    static void receiver(ServerLevel l,BlockPos pos,Direction intake){
        var state=ELECTROLYSIS_CELL.get().defaultBlockState();
        l.setBlock(pos,state,Block.UPDATE_ALL);
        MachinePorts.resolve(l,pos,state).with(MachinePorts.Role.MEDIUM,intake).write(l,pos,state);
    }
    static void yard(GameTestHelper t){
        var l=t.getLevel();
        var a=VesselYard.install(l,t.absolutePos(new BlockPos(2,2,5)),3);
        var b=VesselYard.install(l,t.absolutePos(new BlockPos(8,2,5)),5);
        var small=(WaterworksEntity)l.getBlockEntity(a.core());
        var large=(WaterworksEntity)l.getBlockEntity(b.core());
        // The generic test room also has shell/clearance barriers; a real flat site starts empty.
        for(int x=0;x<5;x++)for(int y=0;y<5;y++)for(int z=0;z<5;z++)
            if(!VesselYard.occupied(5,x,y,z))l.setBlock(b.core().offset(x,y,z),Blocks.AIR.defaultBlockState(),Block.UPDATE_ALL);
        t.assertTrue(small!=null && large!=null,"both machines have physical controllers");
        var lview=VoxelPlant.refresh(l,b.core());
        t.assertTrue(lview.formed() && lview.parts().size()==96 && large.rack.courses().capacity()==177000,"irregular five-storey tank has 96 real cells; usable capacity is 177 buckets");
        var sview=VoxelPlant.refresh(l,a.core());
        t.assertTrue(sview.formed() && sview.parts().size()==25 && small.rack.courses().capacity()==57000,"three-storey open tank holds 57 buckets, not 27 cubes");
        t.assertTrue(l.isEmptyBlock(b.core().offset(2,1,2)) && l.isEmptyBlock(b.core().offset(3,3,0)),"through gallery and missing wing are physical air");
        t.assertTrue(put(l,b.inlet(),EAST,84000,false)==84000 && large.volume()==0,"rollback leaves no water in the vessel");
        t.assertTrue(put(l,b.inlet(),WEST,1000,true)==0 && put(l,b.highOutlet(),EAST,1000,true)==0,"wrong face and output do not accept supply");
        t.assertTrue(put(l,b.inlet(),EAST,65000,true)==65000 && put(l,a.inlet(),EAST,100000,true)==57000,"real capabilities admit only the actual installed capacity");
        // Empty/full changes never copy or erase fluid. A stale capability must be unable to insert while cut off.
        var extra=b.core().offset(3,1,0);
        l.setBlock(extra,VESSEL_CHAMBER.get().defaultBlockState(),Block.UPDATE_ALL);
        VoxelPlant.refresh(l,b.core());
        t.assertTrue(large.rack.courses().capacity()==185000 && large.volume()==65000,"adding one bay in the open wing adds precisely eight buckets");
        l.setBlock(extra,Blocks.AIR.defaultBlockState(),Block.UPDATE_ALL);VoxelPlant.refresh(l,b.core());
        var ch=sview.parts().values().stream().filter(p->p.role().equals("chamber")).findFirst().orElseThrow().pos();
        l.setBlock(ch,PLANT_FRAME.get().defaultBlockState(),Block.UPDATE_ALL);VoxelPlant.refresh(l,a.core());
        t.assertTrue(small.volume()==57000 && small.rack.courses().capacity()==49000 && put(l,a.inlet(),EAST,1,true)==0,"shrinking an occupied tank keeps its stock, blocks refills");
        l.setBlock(ch,VESSEL_CHAMBER.get().defaultBlockState(),Block.UPDATE_ALL);VoxelPlant.refresh(l,a.core());
        var low=b.lowOutlet().west(); var high=b.highOutlet().east();var wire=b.motors().get(1).west();var battery=wire.west();
        receiver(l,low,EAST);receiver(l,high,WEST);
        t.runAtTickTime(45,()->{
            int gravity=ProcessBuffer.water(l,low);
            t.assertTrue(gravity>0 && ProcessBuffer.water(l,high)==0 && large.volume()+gravity==65000,
                    "unpowered low outlet feeds a working line; dry high outlet cannot lift water (low="+gravity+", high="+ProcessBuffer.water(l,high)+", stored="+large.volume()+")");
            t.assertTrue(l.getBlockState(b.windows().getFirst()).getValue(WaterworksBlock.Glass.LEVEL)>0 && l.getBlockState(b.windows().getLast()).getValue(WaterworksBlock.Glass.LEVEL)==0,"filled low sight glass, empty upper sight glass");
            var lowValve=l.getBlockState(b.lowOutlet());
            l.setBlock(b.lowOutlet(),lowValve.setValue(WaterworksBlock.Port.OUTLET,false),Block.UPDATE_ALL);
            // Powered booster now has a finite charge through its own exposed western face.
            l.setBlock(wire,POWER_CABLE.get().defaultBlockState(),Block.UPDATE_ALL);
            l.setBlock(battery,POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,EAST),Block.UPDATE_ALL);
            t.assertTrue(EnergyBuffer.storeJ(l,battery,l.getBlockState(battery),8000),"commission a real 8 kJ source");
        });
        t.runAtTickTime(110,()->{
            int gravity=ProcessBuffer.water(l,low), lift=ProcessBuffer.water(l,high);
            int remaining=EnergyBuffer.storedJ(l,battery,l.getBlockState(battery));
            t.assertTrue(lift>0 && remaining<8000 && remaining>=0 && large.volume()+gravity+lift==65000,
                    "upper drain needs paid motor work; water conserved (low="+gravity+", high="+lift+", stored="+large.volume()+", remainingJ="+remaining+")");
            System.out.println("WATERWORKS_VOLUME_PASS small_cells=25 small_mB=57000 large_cells=96 large_mB=177000 expanded_mB=185000 wet_stock="+large.volume()+" gravity_mB="+gravity+" powered_lift_mB="+lift+" left_J="+remaining+" prepaid_J="+large.prepayment());
            t.succeed();
        });
    }
}
