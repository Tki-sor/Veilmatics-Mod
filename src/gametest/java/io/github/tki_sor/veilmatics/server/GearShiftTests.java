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
public final class GearShiftTests {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","live_shift_fork");
    private static final Identifier CAM=Identifier.fromNamespaceAndPath("veilmatics","shaft_clocked_workshop");
    @SubscribeEvent static void fn(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->{r.register(ID,GearShiftTests::works);r.register(CAM,GearShiftTests::clocked);});}
    @SubscribeEvent static void test(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
        new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","press_test"),540,0,true)));
        e.registerTest(CAM,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,CAM),
            new TestData<>(e.registerEnvironment(CAM),Identifier.fromNamespaceAndPath("veilmatics","press_test"),540,0,true)));}
    static void works(GameTestHelper t){
        var l=t.getLevel();var a=t.absolutePos(new BlockPos(5,3,5)).above(8);var b=a.east(2);var collar=b.above(2);var probe=collar.east(2);
        for(var e:GearWorkshopLayout.selector(false).cells().entrySet())l.setBlockAndUpdate(a.offset(e.getKey()),e.getValue());
        shaft(l,collar.east(),Direction.Axis.X);shaft(l,a.west(),Direction.Axis.X);
        var source=a.west(2);put(l,source,HEAD_RUNNER.get());var wa=l.getBlockState(source);
        MachinePorts.resolve(l,source,wa).with(MachinePorts.Role.PRODUCT,NORTH).with(MachinePorts.Role.POWER_OUT,EAST).write(l,source,wa);
        var tank=source.above();put(l,tank,SURGE_TANK.get());for(int i=1;i<=4;i++)put(l,tank.above(i),RISER_GLASS.get());
        var end=source.north(2);put(l,end,ELECTROLYSIS_CELL.get());var se=l.getBlockState(end);
        MachinePorts.resolve(l,end,se).with(MachinePorts.Role.MEDIUM,SOUTH).write(l,end,se);put(l,source.north(),FLUID_PIPE.get());fill(t,tank,DOWN,48000);fill(t,end,SOUTH,2500);
        var head=(GearHead)l.getBlockEntity(a);var spindle=(HeadRunnerBlock.Spindle)l.getBlockEntity(source);var sw=collar.south();
        var shape=VoxelPlant.refresh(l,a);t.assertTrue(shape.formed(),"two unequal paths can run when separated by the dog");
        t.assertValueEqual(head.layout.driven().get(collar),new GearTrain.Rotation(-1,true),"the lower 8:24 pair is engaged");
        var preview=MechanicalPressBlock.DriveIntent.PREVIEW;var run=MechanicalPressBlock.DriveIntent.RUN;
        t.startSequence().thenWaitUntil(()->t.assertValueEqual(spindle.joules(),1500,"true water admitted"))
        .thenExecute(()->{
            t.assertTrue(MechanicalPressBlock.gearFeed(l,probe,WEST,5,preview).running(),"the real shaft carries the 1000 J test stroke when low");
            put(l,sw,Blocks.REDSTONE_BLOCK);
        }).thenWaitUntil(()->{
            t.assertTrue(l.getBlockState(collar).getValue(GearShiftBlock.UPPER),"control shifts the fork");
            t.assertTrue(GearCaseBlock.find(l,collar)!=null,"intact after the shift");
            t.assertValueEqual(head.layout.driven().get(collar),new GearTrain.Rotation(1,true),"the upper 24:8 pair is engaged");
        }).thenExecute(()->{
            t.assertTrue(!MechanicalPressBlock.gearFeed(l,probe,WEST,5,run).running(),"fast gearing cannot pull a five-tooth load");
            t.assertValueEqual(spindle.joules(),1500,"switching and a stalled overload spend nothing");
            t.assertTrue(MechanicalPressBlock.gearFeed(l,probe,WEST,1,run).running(),"a short real stroke still works with the control wire high");
            t.assertValueEqual(spindle.joules(),1300,"one paid light stroke");
            var fork=l.getBlockState(collar);var blueprint=((GearShiftBlock)fork.getBlock()).planState(fork);
            t.assertTrue(!blueprint.getValue(GearShiftBlock.UPPER)&&!blueprint.getValue(GearShiftBlock.REST_UPPER),"the drawing remembers its unpowered mechanical detent, not the signal");
            l.removeBlock(sw,false);
        }).thenWaitUntil(()->{
            t.assertTrue(!l.getBlockState(collar).getValue(GearShiftBlock.UPPER),"physical fork drops back when the signal clears");
            t.assertTrue(MechanicalPressBlock.gearFeed(l,probe,WEST,5,preview).running(),"separate input stroke budget has recovered");
        }).thenExecute(()->{
            t.assertTrue(MechanicalPressBlock.gearFeed(l,probe,WEST,5,run).running(),"heavy shaft stroke now engages");
            t.assertValueEqual(spindle.joules(),300,"1000 J low + 200 J high + 300 J left = 1500 J admitted");
            t.assertValueEqual(head.work(),6L,"gear teeth paid at the source once");
            System.out.println("SHIFT_FORK_PASS native; same driven coupler: lower -1/3 turns carries 1000 J, upper -3x rejects 1000 J but pays 200 J; signal and reset do not rebuild or refund; true 1500 J water work -> 1200 J load, 300 J retained.");
        }).thenSucceed();
    }

    static void clocked(GameTestHelper t){
        var l=t.getLevel();var a=t.absolutePos(new BlockPos(5,3,5)).above(9);var fork=a.east(2).above(2);var clock=fork.east();
        for(var e:GearWorkshopLayout.selector(false).cells().entrySet())l.setBlockAndUpdate(a.offset(e.getKey()),e.getValue());
        port(l,a.below(),GEARBOX_TAKEOFF.get(),NORTH);var mill=shop(l,a.below(),NORTH);
        var cam=CAM_DRUM.get().defaultBlockState().setValue(CamDrumBlock.FACING,WEST);
        l.setBlockAndUpdate(clock,cam);
        var bin=clock.south();l.setBlockAndUpdate(bin,Blocks.DROPPER.defaultBlockState().setValue(net.minecraft.world.level.block.DispenserBlock.FACING,EAST));
        var shipment=barrel(l,bin.east());
        ((net.minecraft.world.Container)l.getBlockEntity(bin)).setItem(0,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_NUGGET,2));
        var drum=(CamDrumEntity)l.getBlockEntity(clock);
        shaft(l,a.west(),Direction.Axis.X);var source=a.west(2);put(l,source,HEAD_RUNNER.get());var wa=l.getBlockState(source);
        MachinePorts.resolve(l,source,wa).with(MachinePorts.Role.PRODUCT,NORTH).with(MachinePorts.Role.POWER_OUT,EAST).write(l,source,wa);
        var tank=source.above();put(l,tank,SURGE_TANK.get());for(int i=1;i<=4;i++)put(l,tank.above(i),RISER_GLASS.get());
        var end=source.north(2);put(l,end,ELECTROLYSIS_CELL.get());var se=l.getBlockState(end);
        MachinePorts.resolve(l,end,se).with(MachinePorts.Role.MEDIUM,SOUTH).write(l,end,se);
        put(l,source.north(),FLUID_PIPE.get());fill(t,tank,DOWN,48000);fill(t,end,SOUTH,2500);
        var head=(GearHead)l.getBlockEntity(a);var spindle=(HeadRunnerBlock.Spindle)l.getBlockEntity(source);
        t.assertTrue(VoxelPlant.refresh(l,a).formed(),"buildable 1:1 mill drive beside a two-speed cam takeoff");
        t.startSequence().thenWaitUntil(()->t.assertValueEqual(spindle.joules(),1500,"finite water at the source"))
        .thenExecute(()->feed(mill[0]))
        .thenWaitUntil(()->t.assertValueEqual(mill[1].countItem(COPPER_WIRE.get()),2,"first actual production batch"))
        .thenExecuteAfter(6,()->{
            t.assertValueEqual(drum.step(),-1,"a quarter of a cam pitch at low gear is not a whole step");
            t.assertValueEqual(shipment.countItem(net.minecraft.world.item.Items.IRON_NUGGET),0,"stock waits for a real shaft signal");
            put(l,fork.north(),Blocks.REDSTONE_BLOCK);
        }).thenWaitUntil(()->t.assertTrue(l.getBlockState(fork).getValue(GearShiftBlock.UPPER),"same two shafts have shifted"))
        .thenExecuteAfter(15,()->{
            t.assertValueEqual(drum.step(),-1,"shifting a motionless gear makes no false pulse");
            feed(mill[0]);
        }).thenWaitUntil(()->t.assertValueEqual(mill[1].countItem(COPPER_WIRE.get()),4,"second actual batch"))
        .thenWaitUntil(()->t.assertValueEqual(shipment.countItem(net.minecraft.world.item.Items.IRON_NUGGET),1,"programmed output actually dispatched one item"))
        .thenExecuteAfter(20,()->{
            t.assertTrue(drum.step()>=0,"paid shaft rotation clocked the real cam, not game time");
            t.assertValueEqual(spindle.joules(),1500-(int)head.work()*200,"shaft pickup cannot double-charge or become a power source");
            t.assertValueEqual(shipment.countItem(net.minecraft.world.item.Items.IRON_NUGGET),1,"idle system does not clock itself");
            System.out.println("GEAR_CAM_PASS native; two strips -> four wires. Same 1:1 production shaft, 1:3 cam gave no pulse, real 3:1 shift drove drum to index "+drum.step()+" and its side dispatched one iron nugget; source retained "+spindle.joules()+"J.");
        }).thenSucceed();
    }
}
