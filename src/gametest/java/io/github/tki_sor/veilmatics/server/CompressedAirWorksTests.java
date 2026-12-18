package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.GearboxWorksTests.*;
import static net.minecraft.core.Direction.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class CompressedAirWorksTests {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","shipped_air_workshop");
    private static final Identifier VALVE=Identifier.fromNamespaceAndPath("veilmatics","pneumatic_workshop_reserve");
    @SubscribeEvent static void fn(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->{r.register(ID,CompressedAirWorksTests::works);r.register(VALVE,CompressedAirWorksTests::reserve);});}
    @SubscribeEvent static void test(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
        new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","press_test"),900,0,true)));
        e.registerTest(VALVE,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,VALVE),new TestData<>(e.registerEnvironment(VALVE),Identifier.fromNamespaceAndPath("veilmatics","press_test"),1200,0,true)));}
    static void works(GameTestHelper t){
        var l=t.getLevel();var compressor=t.absolutePos(new BlockPos(5,4,5)).above(7);var supply=compressor.east();
        var bottle=supply.east();var barrelA=bottle.south();var hopper=barrelA.below();
        var upper=hopper.south();var release=upper.below();var remote=release.south();var out=remote.south();
        port(l,compressor,PISTON_COMPRESSOR.get(),WEST);put(l,supply,AIR_MANIFOLD.get());put(l,supply.above(),AIR_RECEIVER.get());
        // A second tank, farther along a bridge, makes the source an open L, not a box.
        put(l,supply.north(),PLANT_FRAME.get());put(l,supply.north().east(),AIR_RECEIVER.get());
        l.setBlockAndUpdate(bottle,AIR_BOTTLE_DOCK.get().defaultBlockState().setValue(PneumaticBlock.Dock.FACING,SOUTH));
        var freight=barrel(l,barrelA);var shells=barrel(l,bottle.above());var receiving=barrel(l,upper);
        l.setBlockAndUpdate(release,AIR_BOTTLE_DOCK.get().defaultBlockState().setValue(PneumaticBlock.Dock.FACING,WEST).setValue(PneumaticBlock.Dock.DECANT,true));
        var returns=barrel(l,release.west());put(l,remote,AIR_MANIFOLD.get());put(l,remote.above(),AIR_RECEIVER.get());
        port(l,out,AIR_EXPANDER.get(),SOUTH);var shops=shop(l,out,SOUTH);
        var lgraph=VoxelPlant.refresh(l,supply);var rgraph=VoxelPlant.refresh(l,remote);
        t.assertTrue(lgraph.formed()&&rgraph.formed()&&lgraph!=rgraph,"independent supply and satellite share no manifolds");
        var left=AirWorks.hub(l,lgraph);var right=AirWorks.hub(l,rgraph);
        shaft(l,compressor.west(),Direction.Axis.X);var src=compressor.west(2);put(l,src,HEAD_RUNNER.get());var w=l.getBlockState(src);
        MachinePorts.resolve(l,src,w).with(MachinePorts.Role.PRODUCT,NORTH).with(MachinePorts.Role.POWER_OUT,EAST).write(l,src,w);
        var tank=src.above();put(l,tank,SURGE_TANK.get());for(int i=1;i<=4;i++)put(l,tank.above(i),RISER_GLASS.get());
        var end=src.north(2);put(l,end,ELECTROLYSIS_CELL.get());var cell=l.getBlockState(end);
        MachinePorts.resolve(l,end,cell).with(MachinePorts.Role.MEDIUM,SOUTH).write(l,end,cell);put(l,src.north(),FLUID_PIPE.get());fill(t,tank,DOWN,48000);
        var runner=(HeadRunnerBlock.Spindle)l.getBlockEntity(src);var sourceWater=ProcessBuffer.get(l,tank,false);
        shells.setItem(0,new ItemStack(EMPTY_CANISTER.get()));shells.setChanged();
        t.startSequence().thenWaitUntil(()->t.assertValueEqual(l.getBlockState(bottle).getValue(PneumaticBlock.Dock.CARGO),2,"the paid full bottle is physically held in the clamp"))
          .thenExecute(()->{for(int i=0;i<freight.getContainerSize();i++)freight.setItem(i,new ItemStack(Blocks.COBBLESTONE,64));freight.setChanged();})
          .thenExecuteAfter(24,()->{
              t.assertValueEqual(l.getBlockState(bottle).getValue(PneumaticBlock.Dock.CARGO),2,"blocked dispatch keeps the actual paid bottle on the rack");
              t.assertValueEqual(shells.countItem(EMPTY_CANISTER.get()),0,"no second withdrawal");
              freight.clearContent();freight.setChanged();
          })
          .thenWaitUntil(()->t.assertValueEqual(freight.countItem(COMPRESSED_AIR_FLASK.get()),1,"actual shaft compressed air and filled exactly one bottle"))
          .thenExecute(()->{
            t.assertValueEqual(right.total(l),0,"no entanglement between stations");t.assertValueEqual(shells.countItem(EMPTY_CANISTER.get()),0,"bottle consumed a shell");
            l.setBlockAndUpdate(hopper,Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING,SOUTH));
          }).thenWaitUntil(()->t.assertValueEqual(returns.countItem(EMPTY_CANISTER.get()),1,"vanilla hopper shipped the full canister and remote dock returned its actual shell"))
          .thenExecute(()->{
            t.assertValueEqual(right.total(l),2000,"one canister unloaded once");t.assertValueEqual(freight.countItem(COMPRESSED_AIR_FLASK.get())+receiving.countItem(COMPRESSED_AIR_FLASK.get()),0,"no duplicate full shell");
            t.assertTrue(AirWorks.turn(l,out,SOUTH,3,MechanicalPressBlock.DriveIntent.PREVIEW).running(),"one moderately charged vessel sustains a three-tooth stroke");
            put(l,remote.above(2),AIR_RECEIVER.get());var large=VoxelPlant.refresh(l,remote);
            t.assertTrue(large.formed()&&l.getBlockState(remote.above()).getValue(PneumaticBlock.Receiver.TOP),"another physical vessel joins the vertical shell");
            t.assertValueEqual(right.capacity(),12000,"real empty capacity doubled");t.assertValueEqual(right.total(l),2000,"no power printed by enlarging");
            t.assertTrue(!AirWorks.turn(l,out,SOUTH,3,MechanicalPressBlock.DriveIntent.PREVIEW).running(),"lower pressure cannot turn the same heavy load");
          }).thenWaitUntil(()->{
            t.assertValueEqual(AirWorks.at(l,remote.above()).gas(),1000,"connected vessels equalized without losing pressure stock");
            t.assertValueEqual(AirWorks.at(l,remote.above(2)).gas(),1000,"upper vessel holds its real share, independently");
          }).thenExecute(()->{
            l.removeBlock(remote,false);
            t.assertValueEqual(AirWorks.at(l,remote.above()).gas(),1000,"orphaned bottom vessel retains its paid air");
            t.assertValueEqual(AirWorks.at(l,remote.above(2)).gas(),1000,"orphaned top vessel retains its paid air");
            put(l,remote,AIR_MANIFOLD.get());var again=VoxelPlant.refresh(l,remote);t.assertTrue(again.formed(),"reinstalling the manifold reconnects its tanks");
            shops[0].setItem(0,new ItemStack(COPPER_STRIP.get(),4));shops[0].setChanged();
          }).thenWaitUntil(()->t.assertValueEqual(shops[1].countItem(COPPER_WIRE.get()),6,"actual satellite mill produced six wires without a local generator"))
          .thenExecuteAfter(45,()->{
            var newHub=AirWorks.hub(l,VoxelPlant.read(l,remote));
            t.assertValueEqual(shops[1].countItem(COPPER_WIRE.get()),6,"not enough air to roll a fourth strip");
            t.assertValueEqual(returns.countItem(EMPTY_CANISTER.get()),1,"no new shell after draining");
            int water=48000-sourceWater.stock(l);int sourcePaid=(left.total(l)+2000)*200/150;
            System.out.println("SHIPPED_AIR_PASS sourceWater="+water+"mB sourceResidual="+runner.joules()+"J local="+left.total(l)+"J remote="+newHub.total(l)+"J; real hopper 1 filled canister -> 1 empty, wire mill 6 wires, refill stops.");
            t.assertTrue(water==4000&&sourcePaid+runner.joules()==4000,"finite headwater accounts for all compressed work");
          }).thenSucceed();
    }
    static void reserve(GameTestHelper t){
        var l=t.getLevel();var h=t.absolutePos(new BlockPos(5,4,5)).above(7).east();
        var pins=new java.util.ArrayList<net.minecraft.world.level.ChunkPos>();
        for(int x=(h.getX()-5)>>4;x<=(h.getX()+4)>>4;x++)for(int z=(h.getZ()-4)>>4;z<=(h.getZ()+6)>>4;z++){if(l.setChunkForced(x,z,true))pins.add(new net.minecraft.world.level.ChunkPos(x,z));l.getChunk(x,z);}
        t.startSequence().thenWaitUntil(()->t.assertTrue(MechanicalPressBlock.active(l,h.west(3)),"water circuit active")).thenExecute(()->reserveActive(t,h,pins));
    }
    private static void reserveActive(GameTestHelper t,BlockPos h,java.util.List<net.minecraft.world.level.ChunkPos> pins){
        var l=t.getLevel();var comp=h.west();var shaftOut=h.south();var dock=h.east();
        put(l,h,AIR_MANIFOLD.get());put(l,h.above(),AIR_RECEIVER.get());port(l,comp,PISTON_COMPRESSOR.get(),WEST);port(l,shaftOut,AIR_EXPANDER.get(),SOUTH);
        l.setBlockAndUpdate(dock,AIR_BOTTLE_DOCK.get().defaultBlockState().setValue(PneumaticBlock.Dock.FACING,EAST));
        var bay=barrel(l,dock.east());var empty=barrel(l,dock.above());empty.setItem(0,new ItemStack(EMPTY_CANISTER.get()));
        l.setBlockAndUpdate(dock.north(),AIR_PRIORITY_VALVE.get().defaultBlockState().setValue(AirPriorityValve.FACE,SOUTH).setValue(AirPriorityValve.RESERVE,1));
        var work=shop(l,shaftOut,SOUTH);shaft(l,comp.west(),Direction.Axis.X);var turbine=comp.west(2);put(l,turbine,HEAD_RUNNER.get());var ts=l.getBlockState(turbine);
        MachinePorts.resolve(l,turbine,ts).with(MachinePorts.Role.PRODUCT,NORTH).with(MachinePorts.Role.POWER_OUT,EAST).write(l,turbine,ts);
        var tank=turbine.above();put(l,tank,SURGE_TANK.get());for(int i=1;i<=4;i++)put(l,tank.above(i),RISER_GLASS.get());
        var stop=turbine.north(2);put(l,stop,ELECTROLYSIS_CELL.get());var a=l.getBlockState(stop);MachinePorts.resolve(l,stop,a).with(MachinePorts.Role.MEDIUM,SOUTH).write(l,stop,a);
        put(l,turbine.north(),FLUID_PIPE.get());var rawCap=l.getCapability(net.neoforged.neoforge.capabilities.Capabilities.Fluid.BLOCK,tank,DOWN);
        t.assertTrue(rawCap!=null,"reserve fixture water port at "+tank+" "+l.getBlockState(tank)+" "+l.getBlockEntity(tank));fill(t,tank,DOWN,48000);var g=VoxelPlant.refresh(l,h);var hub=AirWorks.hub(l,g);
        t.assertTrue(hub!=null&&hub.floor(dock)==1500&&hub.floor(shaftOut)==0,"valve governs only the actual adjacent terminal at its nose");
        t.startSequence().thenWaitUntil(()->t.assertValueEqual(hub.total(l),3000,"first four buckets of headwater charge this bank halfway"))
          .thenExecuteAfter(30,()->{
             t.assertTrue(bay.isEmpty()&&empty.countItem(EMPTY_CANISTER.get())==1,"a full shipment would cross the reserve: leave the shell and stored work alone");
             work[0].setItem(0,new ItemStack(COPPER_STRIP.get(),4));work[0].setChanged();
          }).thenWaitUntil(()->t.assertValueEqual(work[1].countItem(COPPER_WIRE.get()),8,"unrestricted critical workshop keeps running below the reserve"))
          .thenExecute(()->{
             t.assertTrue(hub.total(l)==500&&bay.isEmpty(),"local priority outlet spent five hundred joules per strip, at real expansion efficiency");
             var elbow=turbine.north().east();put(l,elbow,FLUID_PIPE.get());var more=elbow.east();put(l,more,ELECTROLYSIS_CELL.get());var s=l.getBlockState(more);
             MachinePorts.resolve(l,more,s).with(MachinePorts.Role.MEDIUM,WEST).write(l,more,s);
          }).thenWaitUntil(()->t.assertValueEqual(bay.countItem(COMPRESSED_AIR_FLASK.get()),1,"actual new inflow permits shipping again; no reset or button press"))
          .thenExecuteAfter(25,()->{
             t.assertValueEqual(hub.total(l),1500,"governed filling leaves exactly one quarter of the real six-kilojoule receiver");
             t.assertValueEqual(ProcessBuffer.get(l,tank,false).stock(l),40000,"two 4B paths, no free compressed work");
             t.assertTrue(empty.isEmpty()&&work[0].isEmpty(),"all four strips and the single empty canister accounted");
             for(var c:pins)l.setChunkForced(c.x(),c.z(),false);
             System.out.println("PNEUMATIC_RESERVE_PASS: 8B physically flowed, 2kJ real shaft work made 8 wire; a 25% branch reserve blocked a 2kJ shipment at 3kJ, released it after replenishment, leaving exactly 1500J. Other motor consumed down to 500J.");
          }).thenSucceed();
    }
}
