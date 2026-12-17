package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

@EventBusSubscriber(modid="veilmatics")
public final class GearboxWorksTests {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","segmented_gear_train");
    @SubscribeEvent static void fn(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,GearboxWorksTests::factory));}
    @SubscribeEvent static void test(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
            new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","press_test"),680,0,true)));}
    static void put(ServerLevel l,BlockPos p,Block b){l.setBlockAndUpdate(p,b.defaultBlockState());}
    static void port(ServerLevel l,BlockPos p,Block b,Direction outward){
        l.setBlockAndUpdate(p,b.defaultBlockState().setValue(GearCaseBlock.Port.FACING,outward));
    }
    static void shaft(ServerLevel l,BlockPos p,Direction.Axis axis){
        l.setBlockAndUpdate(p,SHAFT.get().defaultBlockState().setValue(BlockStateProperties.AXIS,axis));
    }
    static void fill(GameTestHelper t,BlockPos p,Direction face,int mb){
        var port=t.getLevel().getCapability(Capabilities.Fluid.BLOCK,p,face);t.assertTrue(port!=null,"water path");
        try(var tx=Transaction.openRoot()){t.assertValueEqual(port.insert(0,FluidResource.of(Fluids.WATER),mb,tx),mb,"real finite water");tx.commit();}
    }
    static Container barrel(ServerLevel l,BlockPos p){put(l,p,Blocks.BARREL);return (Container)l.getBlockEntity(p);}
    static void feed(Container box){box.setItem(0,new ItemStack(COPPER_STRIP.get()));box.setChanged();}
    static Container[] shop(ServerLevel l,BlockPos from,Direction face){
        shaft(l,from.relative(face),face.getAxis());var at=from.relative(face,2);var state=WIRE_MILL.get().defaultBlockState();
        l.setBlockAndUpdate(at,state);MachinePorts.resolve(l,at,state).with(MachinePorts.Role.SHAFT,face.getOpposite())
          .with(MachinePorts.Role.POWER,face.getOpposite()).with(MachinePorts.Role.FEED,WEST).with(MachinePorts.Role.PRODUCT,EAST).write(l,at,state);
        return new Container[]{barrel(l,at.west()),barrel(l,at.east())};
    }
    static void factory(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(5,2,5)).above(9);
        var source=p.west(2);var turbine=HEAD_RUNNER.get();var water=turbine.defaultBlockState();
        l.setBlockAndUpdate(source,water);
        MachinePorts.resolve(l,source,water).with(MachinePorts.Role.PRODUCT,NORTH).with(MachinePorts.Role.POWER_OUT,EAST).write(l,source,water);
        var tank=source.above();put(l,tank,SURGE_TANK.get());for(int i=1;i<=4;i++)put(l,tank.above(i),RISER_GLASS.get());
        var end=source.north(2);put(l,end,ELECTROLYSIS_CELL.get());var cell=l.getBlockState(end);
        MachinePorts.resolve(l,end,cell).with(MachinePorts.Role.MEDIUM,SOUTH).write(l,end,cell);
        put(l,source.north(),FLUID_PIPE.get());fill(t,tank,DOWN,48000);fill(t,end,SOUTH,2500);
        shaft(l,p.west(),Direction.Axis.X);port(l,p,GEARBOX_INLET.get(),WEST);
        var low=p.east(2);var high=low.above(2).south(2);
        put(l,p.above(),PINION_WHEEL.get());put(l,p.east(),PLANT_FRAME.get());
        port(l,low,GEARBOX_TAKEOFF.get(),NORTH);put(l,low.above(),BULL_WHEEL.get());
        var first=VoxelPlant.refresh(l,p);t.assertTrue(first.formed(),"a bridge under the gears, not a prescribed solid box");
        var head=(GearHead)l.getBlockEntity(p);t.assertValueEqual(head.layout.driven().get(low),new GearTrain.Rotation(-1,true),"8 to 24 teeth reduces speed and reverses direction");
        var work=shop(l,low,NORTH);final Container[][] last={null};var spindle=(HeadRunnerBlock.Spindle)l.getBlockEntity(source);
        t.startSequence().thenWaitUntil(()->t.assertValueEqual(spindle.joules(),1500,"head only from 1500 mB actually delivered"))
        .thenExecute(()->{feed(work[0]);})
        .thenWaitUntil(()->t.assertValueEqual(work[1].countItem(COPPER_WIRE.get()),2,"the reduction drives a real mill"))
        .thenExecute(()->{
            t.assertValueEqual(spindle.joules(),900,"3 teeth paid for the first batch");
            put(l,low.above(2),LINE_SHAFT_POST.get());put(l,low.above(3),BULL_WHEEL.get());
            put(l,low.above(2).south(),PLANT_FRAME.get());port(l,high,GEARBOX_TAKEOFF.get(),SOUTH);put(l,high.above(),PINION_WHEEL.get());
            var two=VoxelPlant.refresh(l,p);t.assertTrue(two.formed(),"a second deck turns the corner without a second prime mover");
            t.assertValueEqual(head.layout.driven().get(high),new GearTrain.Rotation(0,false),"compound 8:24, 24:8 returns to input speed and direction");
            t.assertValueEqual(head.scene().length,20,"the four gears placed are the four gears rendered");
            last[0]=shop(l,high,SOUTH);put(l,low.above().south(),Blocks.STONE);
        }).thenExecuteAfter(8,()->{feed(last[0][0]);})
        .thenExecuteAfter(41,()->{
            t.assertValueEqual(last[0][1].countItem(COPPER_WIRE.get()),0,"a stone within a real large gear arrests both decks");
            t.assertValueEqual(spindle.joules(),900,"no work is bought at stall");l.removeBlock(low.above().south(),false);
        }).thenWaitUntil(()->t.assertValueEqual(last[0][1].countItem(COPPER_WIRE.get()),2,"the second, elevated and perpendicular gear mesh produces two wires"))
        .thenExecute(()->{
            t.assertValueEqual(spindle.joules(),300,"two paid batches, 300 J stays at the original turbine");
            t.assertValueEqual(head.work(),6L,"six real input strokes across both output shafts");
            put(l,low.above(3),PINION_WHEEL.get());put(l,p.above(2),LINE_SHAFT_POST.get());put(l,p.above(3),BULL_WHEEL.get());
            var loop=VoxelPlant.refresh(l,p);t.assertTrue(!loop.formed(),"opposed ratios on one pair of arbors cannot form a working gearbox");
            t.assertValueEqual(GearTrain.inspect(loop).fault(),GearTrain.LOCKED,"contradictory ratio, not free rotation");
            t.assertValueEqual(spindle.joules(),300,"rebuilding the train never charges it");
            System.out.println("GEAR_FACTORY_PASS native; lower 8:24 (−1:3) produced two wires, upper 24:8 (net +1:1) two wires; irregular cross-level branch; 1500mB admitted; 1200J shaft, 300J retained; stone jam/contradictory loop bought no work.");
        }).thenSucceed();
    }
}
