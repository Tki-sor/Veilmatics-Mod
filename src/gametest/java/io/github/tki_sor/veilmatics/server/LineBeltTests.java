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
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class LineBeltTests {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","line_belt_workshop");
    @SubscribeEvent static void fn(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,LineBeltTests::works));}
    @SubscribeEvent static void test(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
        new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","press_test"),650,0,true)));}
    static void works(GameTestHelper t){
        var l=t.getLevel();var a=t.absolutePos(new BlockPos(5,3,5)).above(7);var b=a.east(4);var c=a.east(2).south(3);
        for(var e:GearWorkshopLayout.belt().cells().entrySet())l.setBlockAndUpdate(a.offset(e.getKey()),e.getValue());
        var inner=a.east(2).south();put(l,inner.above(),LINE_PULLEY.get());
        var east=shop(l,b,NORTH);var south=shop(l,c,SOUTH);var head=(GearHead)l.getBlockEntity(a);
        shaft(l,a.west(),Direction.Axis.X);var source=a.west(2);put(l,source,HEAD_RUNNER.get());var wa=l.getBlockState(source);
        MachinePorts.resolve(l,source,wa).with(MachinePorts.Role.PRODUCT,NORTH).with(MachinePorts.Role.POWER_OUT,EAST).write(l,source,wa);
        var tank=source.above();put(l,tank,SURGE_TANK.get());for(int i=1;i<=4;i++)put(l,tank.above(i),RISER_GLASS.get());
        var end=source.north(2);put(l,end,ELECTROLYSIS_CELL.get());var se=l.getBlockState(end);
        MachinePorts.resolve(l,end,se).with(MachinePorts.Role.MEDIUM,SOUTH).write(l,end,se);
        put(l,source.north(),FLUID_PIPE.get());fill(t,tank,DOWN,48000);fill(t,end,SOUTH,2500);
        var spindle=(HeadRunnerBlock.Spindle)l.getBlockEntity(source);var outer=a.east(7);
        var shape=VoxelPlant.refresh(l,a);t.assertTrue(shape.formed(),"one tensioner wraps 13.57 blocks around a genuine non-right-angle triangular deck");
        t.assertTrue(head.layout.driven().containsKey(c)&&!head.layout.driven().containsKey(inner.above()),"the outer shafts share work, an interior idle pulley does not");
        t.startSequence().thenWaitUntil(()->t.assertValueEqual(spindle.joules(),1500,"finite water admitted"))
        .thenExecute(()->feed(east[0]))
        .thenWaitUntil(()->t.assertValueEqual(east[1].countItem(COPPER_WIRE.get()),2,"belt drives the first remote shop across a four-block bay"))
        .thenExecute(()->{
            t.assertValueEqual(spindle.joules(),900,"only three source teeth spent");
            put(l,a.east(2).above(),Blocks.STONE);feed(south[0]);
        }).thenExecuteAfter(45,()->{
            t.assertValueEqual(south[1].countItem(COPPER_WIRE.get()),0,"a block in the moving belt stops delivery");
            t.assertValueEqual(spindle.joules(),900,"no charge while jammed");l.removeBlock(a.east(2).above(),false);
            for(int x=5;x<8;x++)put(l,a.east(x),PLANT_FRAME.get());
            put(l,outer.above(),LINE_PULLEY.get());var slack=VoxelPlant.refresh(l,a);
            t.assertTrue(!slack.formed(),"one sixteen-block spool cannot cover the enlarged outline");
            t.assertValueEqual(GearTrain.inspect(slack).fault(),GearTrain.BELT_SHORT,"configuration explains the short drive belt");
            put(l,outer.above(),BELT_TAKE_UP.get());var extended=VoxelPlant.refresh(l,a);
            t.assertTrue(extended.formed(),"a second perimeter take-up supplies the larger footprint without altering its center");
            t.assertTrue(head.layout.driven().containsKey(b.above()),"the original sheave on the straight tangent stays engaged");
        }).thenWaitUntil(()->t.assertValueEqual(south[1].countItem(COPPER_WIRE.get()),2,"enlarged triangle pays for a second actual factory"))
        .thenExecute(()->{
            t.assertValueEqual(spindle.joules(),300,"two actual shops, one original 1500J water store");
            System.out.println("BELT_ROOM_PASS native; real open 5x4 triangular drive enlarged to 8x4, one then two take-ups. Interior pulley idle, tangent pulley runs, obstructed/slack belt buys nothing. Remote shops produced 2+2 wires for 1200J; 300J retained.");
        }).thenSucceed();
    }
}
