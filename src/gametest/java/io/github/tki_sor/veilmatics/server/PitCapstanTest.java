package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class PitCapstanTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"geared_mine_winder");
    @SubscribeEvent public static void register(RegisterEvent e){
        e.register(Registries.TEST_FUNCTION,r->r.register(ID,PitCapstanTest::run));
    }
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
            new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"workshop_test"),12000,0,true)));
    }
    private static BlockPos find(ServerLevel l,BlockPos center){
        int cx=DeepLodes.cell(center.getX()),cz=DeepLodes.cell(center.getZ());
        for(int radius=0;radius<6;radius++)for(int x=-radius;x<=radius;x++)for(int z=-radius;z<=radius;z++){
            if(Math.max(Math.abs(x),Math.abs(z))!=radius)continue;
            var p=new BlockPos((cx+x)*64+24,234,(cz+z)*64+24);
            if(DeepLodes.at(l.getSeed(),p.getX(),p.getZ()).grade()==3)return p;
        }
        throw new IllegalStateException("No natural grade-three sample in test region");
    }
    private static void run(GameTestHelper t){
        var l=t.getLevel();var p=find(l,t.absolutePos(BlockPos.ZERO));var gearbox=p;
        var takeoff=p.east(2);var cap=takeoff.north(2);var collar=takeoff.north(3);var core=collar.east();var wheel=collar.above(4);
        var tip=wheel.east();var bin=tip.east();var boiler=core.east(2);
        var runner=p.west(2);var tank=runner.above();var pipe=runner.north();var first=runner.north(2);var second=pipe.east();
        int cx=p.getX()>>4,cz=p.getZ()>>4;boolean forced=l.setChunkForced(cx,cz,true);l.getChunk(cx,cz);
        var dep=DeepLodes.at(l.getSeed(),collar.getX(),collar.getZ());var item=dep.material()==DeepLodes.Material.IRON?Items.RAW_IRON:Items.RAW_COPPER;
        int[] original={0};long[] start={0};
        t.startSequence().thenWaitUntil(()->t.assertTrue(MechanicalPressBlock.active(l,p),"Natural seam chunk active"))
        .thenExecute(()->{
            for(int x=-3;x<=6;x++)for(int z=-4;z<=1;z++)for(int y=-1;y<=5;y++)t.assertTrue(l.getBlockState(p.offset(x,y,z)).isAir(),"A clear site");
            start[0]=t.getTick();original[0]=DeepLodeReserves.remaining(l,collar);
            var turbine=HEAD_RUNNER.get().defaultBlockState();l.setBlockAndUpdate(runner,turbine);
            MachinePorts.resolve(l,runner,turbine).with(MachinePorts.Role.PRODUCT,Direction.NORTH).with(MachinePorts.Role.POWER_OUT,Direction.EAST).write(l,runner,turbine);
            GearboxWorksTests.put(l,tank,SURGE_TANK.get());for(int i=1;i<=4;i++)GearboxWorksTests.put(l,tank.above(i),RISER_GLASS.get());
            receiver(l,first,Direction.SOUTH);GearboxWorksTests.put(l,pipe,FLUID_PIPE.get());GearboxWorksTests.fill(t,tank,Direction.DOWN,48000);
            GearboxWorksTests.fill(t,first,Direction.SOUTH,1000);
            GearboxWorksTests.shaft(l,p.west(),Direction.Axis.X);GearboxWorksTests.port(l,p,GEARBOX_INLET.get(),Direction.WEST);
            GearboxWorksTests.put(l,p.above(),BULL_WHEEL.get());GearboxWorksTests.put(l,p.east(),PLANT_FRAME.get());GearboxWorksTests.port(l,takeoff,GEARBOX_TAKEOFF.get(),Direction.NORTH);
            GearboxWorksTests.put(l,takeoff.above(),PINION_WHEEL.get());GearboxWorksTests.shaft(l,takeoff.north(),Direction.Axis.Z);
            GearboxWorksTests.put(l,collar.below(),Blocks.STONE);GearboxWorksTests.put(l,collar,SHAFT_COLLAR.get());GearboxWorksTests.put(l,core,PIT_WINDER.get());
            for(int i=1;i<=3;i++)GearboxWorksTests.put(l,collar.above(i),SKIP_GUIDE.get());GearboxWorksTests.put(l,wheel,HEAD_SHEAVE.get());
            l.setBlockAndUpdate(tip,ORE_TIPPLER.get().defaultBlockState().setValue(PitWorks.Tippler.FACE,Direction.EAST));GearboxWorksTests.put(l,bin,Blocks.BARREL);
            l.setBlockAndUpdate(cap,PIT_CAPSTAN.get().defaultBlockState().setValue(PitCapstan.FACE,Direction.SOUTH));
            GearboxWorksTests.put(l,core.east(),POWER_CABLE.get());l.setBlockAndUpdate(boiler,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,Direction.WEST).setValue(SteamGeneratorBlock.CHARGE,3));
            t.assertTrue(VoxelPlant.refresh(l,p).formed()&&VoxelPlant.refresh(l,core).formed(),"The gearbox and shaft are two independent real machines");
            var g=(GearHead)l.getBlockEntity(p);t.assertValueEqual(g.layout.driven().get(takeoff),new GearTrain.Rotation(1,true),"24 to 8 teeth makes a high-speed shaft");
            t.assertTrue(PitWorks.coupled(l,VoxelPlant.read(l,core),cap)!=null,"Socket is seated directly against a surveyed collar");
        }).thenWaitUntil(()->t.assertValueEqual(head(l,runner).joules(),3000,"Three buckets of head saved"))
        .thenExecuteAfter(31,()->{
            t.assertValueEqual(DeepLodeReserves.remaining(l,collar),original[0],"High-speed shafts cannot launch a heavy skip");
            t.assertValueEqual(ProcessBuffer.get(l,collar,false).joules(),0,"No fictitious winding credit");
            t.assertValueEqual(EnergyBuffer.storedJ(l,boiler,l.getBlockState(boiler)),12000,"Wrong gearing does not silently buy electricity");
            GearboxWorksTests.put(l,p.above(),PINION_WHEEL.get());GearboxWorksTests.put(l,takeoff.above(),BULL_WHEEL.get());
            t.assertTrue(VoxelPlant.refresh(l,p).formed(),"The same pair of shafts accepts new gearing");
        }).thenWaitUntil(()->t.assertValueEqual(ProcessBuffer.get(l,collar,false).joules(),2400,"Three real 800J pulls from the reduction"))
        .thenExecute(()->{
            t.assertValueEqual(head(l,runner).joules(),600,"Real hydro work left at the input");
            receiver(l,second,Direction.WEST);GearboxWorksTests.fill(t,second,Direction.WEST,2000);
        }).thenWaitUntil(()->t.assertValueEqual(((Container)l.getBlockEntity(bin)).countItem(item),3,"Four-storey landing receives three ores; shaft credit="+ProcessBuffer.get(l,collar,false).joules()+" water head="+head(l,runner).joules()))
        .thenExecute(()->{
            t.assertValueEqual(DeepLodeReserves.remaining(l,collar),original[0]-3,"Exactly one full geological skip debited");
            t.assertValueEqual(EnergyBuffer.storedJ(l,boiler,l.getBlockState(boiler)),12000,"Boiler paid zero for a mechanical lift");
            t.assertValueEqual(((GearHead)l.getBlockEntity(gearbox)).work(),25L,"5kJ passed through this shaft train");
            t.assertValueEqual(ProcessBuffer.get(l,tank,false).stock(l),43000,"5B of real head left the tank");
            t.assertValueEqual(head(l,runner).joules(),0,"No extra mechanical energy was created");
            t.assertTrue(t.getTick()-start[0]<650,"A finite movement budget after actual terrain loading");
            System.out.println("VEIL_SHAFT_HOIST: natural grade-3 seam, four-storey skip, 24:8 high gears stall despite 12kJ connected electric reserve; inverted 8:24 teeth do 25 real shaft strokes using 5B head/5kJ and deliver 3 ore; boiler still 12kJ.");
            // The ore survey lives outside the managed GameTest structure. Restore
            // the exact air volume checked before building, before releasing its ticket.
            for(int x=-3;x<=6;x++)for(int z=-4;z<=1;z++)for(int y=5;y>=-1;y--){
                var cell=p.offset(x,y,z);
                if(!l.getBlockState(cell).isAir())l.setBlockAndUpdate(cell,Blocks.AIR.defaultBlockState());
            }
            if(forced)l.setChunkForced(cx,cz,false);
        }).thenSucceed();
    }
    private static HeadRunnerBlock.Spindle head(ServerLevel l,BlockPos p){return (HeadRunnerBlock.Spindle)l.getBlockEntity(p);}
    private static void receiver(ServerLevel l,BlockPos p,Direction in){GearboxWorksTests.put(l,p,ELECTROLYSIS_CELL.get());var c=l.getBlockState(p);
        MachinePorts.resolve(l,p,c).with(MachinePorts.Role.MEDIUM,in).write(l,p,c);}
}
