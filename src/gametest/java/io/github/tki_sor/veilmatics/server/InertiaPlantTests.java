package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class InertiaPlantTests {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","industrial_flywheel");
    private static final Identifier WATER=Identifier.fromNamespaceAndPath("veilmatics","water_wound_flywheel");
    private static final Identifier HEAD=Identifier.fromNamespaceAndPath("veilmatics","penstock_direct_drive");
    @SubscribeEvent static void fn(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->{r.register(ID,InertiaPlantTests::cycle);r.register(WATER,InertiaPlantTests::water);r.register(HEAD,InertiaPlantTests::penstock);});}
    @SubscribeEvent static void cases(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
            new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","press_test"),680,0,true)));
        e.registerTest(HEAD,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,HEAD),
            new TestData<>(e.registerEnvironment(HEAD),Identifier.fromNamespaceAndPath("veilmatics","press_test"),360,0,true)));
        e.registerTest(WATER,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,WATER),
            new TestData<>(e.registerEnvironment(WATER),Identifier.fromNamespaceAndPath("veilmatics","press_test"),690,0,true)));}
    private static Container barrel(ServerLevel l,BlockPos p,ItemStack stack){
        l.setBlockAndUpdate(p,Blocks.BARREL.defaultBlockState());var b=(Container)l.getBlockEntity(p);b.setItem(0,stack);return b;
    }
    private static void fill(GameTestHelper t,BlockPos at,net.minecraft.core.Direction face,int mb){
        var cap=t.getLevel().getCapability(net.neoforged.neoforge.capabilities.Capabilities.Fluid.BLOCK,at,face);
        t.assertTrue(cap!=null,"real water transfer port");
        try(var tx=net.neoforged.neoforge.transfer.transaction.Transaction.openRoot()){
            t.assertValueEqual(cap.insert(0,net.neoforged.neoforge.transfer.fluid.FluidResource.of(net.minecraft.world.level.material.Fluids.WATER),mb,tx),mb,"seed only the water tanks");
            tx.commit();
        }
    }

    private static void penstock(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(5,2,5)).above(10);
        var head=HEAD_RUNNER.get();var hs=head.defaultBlockState();l.setBlockAndUpdate(p,hs);
        var tank=p.above();var cell=p.east(2);
        l.setBlockAndUpdate(tank,SURGE_TANK.get().defaultBlockState());
        for(int i=1;i<=4;i++)l.setBlockAndUpdate(tank.above(i),RISER_GLASS.get().defaultBlockState());
        l.setBlockAndUpdate(cell,ELECTROLYSIS_CELL.get().defaultBlockState());
        var cs=l.getBlockState(cell);MachinePorts.resolve(l,cell,cs).with(MachinePorts.Role.MEDIUM,WEST).write(l,cell,cs);
        l.setBlockAndUpdate(p.east(),FLUID_PIPE.get().defaultBlockState());fill(t,tank,DOWN,48000);fill(t,cell,WEST,3000);
        var open=SHAFT.get().defaultBlockState();var axis=net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS;
        l.setBlockAndUpdate(p.north(),open.setValue(axis,net.minecraft.core.Direction.Axis.Z));
        var mill=p.north(2);var ms=WIRE_MILL.get().defaultBlockState();
        l.setBlockAndUpdate(mill,ms);MachinePorts.resolve(l,mill,ms).with(MachinePorts.Role.SHAFT,SOUTH)
                .with(MachinePorts.Role.POWER,SOUTH).with(MachinePorts.Role.FEED,WEST).with(MachinePorts.Role.PRODUCT,EAST).write(l,mill,ms);
        var feed=barrel(l,mill.west(),ItemStack.EMPTY);var product=barrel(l,mill.east(),ItemStack.EMPTY);
        var b=(HeadRunnerBlock.Spindle)l.getBlockEntity(p);
        t.startSequence().thenWaitUntil(()->t.assertValueEqual(b.joules(),1000,"actual downstream admits exactly one elevated water bucket"))
            .thenExecute(()->{
                t.assertValueEqual(ProcessBuffer.water(l,cell),4000,"water reached the process tank");
                t.assertValueEqual(head.installedW(l,p,hs),0,"the pickup is disconnected");
                t.assertValueEqual(head.generate(l,p,hs,NORTH,200,true,true),0,"cannot also withdraw on the electrical side");
                t.assertTrue(HeadRunnerBlock.turn(l,p,NORTH,2,MechanicalPressBlock.DriveIntent.PREVIEW)==MechanicalPressBlock.Drive.CRANK_READY,"sample real shaft load");
                t.assertValueEqual(b.joules(),1000,"inspecting the shaft never debits water work");
                feed.setItem(0,new ItemStack(COPPER_STRIP.get()));feed.setChanged();
            }).thenWaitUntil(()->t.assertValueEqual(product.countItem(COPPER_WIRE.get()),2,"hydraulic shaft draws the actual copper strip"))
            .thenExecuteAfter(21,()->{
                t.assertValueEqual(b.joules(),400,"one copper strip drew only three 200 J teeth");
                t.assertValueEqual(EnergyBuffer.storedJ(l,mill,ms),100,"work left in the actual mill");
                l.setBlockAndUpdate(p.north(),open.setValue(axis,net.minecraft.core.Direction.Axis.X));
                t.assertTrue(HeadRunnerBlock.turn(l,p,NORTH,1,MechanicalPressBlock.DriveIntent.RUN)!=MechanicalPressBlock.Drive.CRANK_READY,"a transverse shaft cannot take torque");
                l.setBlockAndUpdate(p.north(),POWER_CABLE.get().defaultBlockState());
                t.assertValueEqual(head.serve(l,p,hs,NORTH,400,true,true),400,"reseating cable draws the shared remaining 400 J");
                t.assertValueEqual(b.joules(),0,"no duplicated work when switching drives");
                System.out.println("HEAD_COUPLING_PASS water=1000mB, work=1000J, shaft=600J, wire=2, millCarry=100J, returnedElectrical=400J, residual=0J");
            }).thenSucceed();
    }

    private static void cycle(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(5,2,5)).above(12);
        var tap=p.east();var press=p.east(2);var source=p.west(4);var cable=p.west();var left=p.above().west();var right=p.above().east();
        l.setBlockAndUpdate(p,INERTIA_SPINDLE.get().defaultBlockState());
        l.setBlockAndUpdate(p.above(),FLYWHEEL_AXLE.get().defaultBlockState());
        l.setBlockAndUpdate(left,FLYWHEEL_RIM.get().defaultBlockState());l.setBlockAndUpdate(right,FLYWHEEL_RIM.get().defaultBlockState());
        l.setBlockAndUpdate(tap,FLYWHEEL_CLUTCH.get().defaultBlockState().setValue(InertiaBlock.Clutch.FACING,EAST));
        var initial=VoxelPlant.refresh(l,p);
        t.assertTrue(initial.formed(),"two opposing cast weights actually form a usable rotor");
        var b=(KineticStore)l.getBlockEntity(p);t.assertValueEqual(b.rotor().capacity(),2400,"two adjacent weights hold 2.4 kJ");
        var south=p.above(4).south(2);
        for(int i=2;i<=4;i++)l.setBlockAndUpdate(p.above(i),FLYWHEEL_AXLE.get().defaultBlockState());
        for(var side:new net.minecraft.core.Direction[]{WEST,EAST}){
            l.setBlockAndUpdate(p.above().relative(side),FLYWHEEL_SPOKE.get().defaultBlockState());l.setBlockAndUpdate(p.above().relative(side,2),FLYWHEEL_RIM.get().defaultBlockState());
        }
        for(var side:new net.minecraft.core.Direction[]{NORTH,SOUTH}){
            l.setBlockAndUpdate(p.above(4).relative(side),FLYWHEEL_SPOKE.get().defaultBlockState());l.setBlockAndUpdate(p.above(4).relative(side,2),FLYWHEEL_RIM.get().defaultBlockState());
        }
        var large=VoxelPlant.refresh(l,p);t.assertTrue(large.formed(),"the staggered decks form");
        t.assertValueEqual(large.bounds().x()*large.bounds().y()*large.bounds().z(),125,"rotors occupy an open 5 × 5 × 5 envelope");
        t.assertValueEqual(large.parts().size(),14,"only fourteen player-fitted parts in the 125-cell envelope");
        t.assertValueEqual(b.rotor().capacity(),20800,"moving real weight outward and adding an upper deck increases capacity");
        var st=l.getBlockState(p);MachinePorts.resolve(l,p,st).with(MachinePorts.Role.POWER,WEST).write(l,p,st);
        barrel(l,source.west(),new ItemStack(Items.WATER_BUCKET));barrel(l,source.above(),new ItemStack(Items.COAL));
        l.setBlockAndUpdate(source,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,EAST));
        for(int x=1;x<=3;x++)l.setBlockAndUpdate(p.west(x),POWER_CABLE.get().defaultBlockState());
        l.setBlockAndUpdate(press,MECHANICAL_PRESS.get().defaultBlockState().setValue(MechanicalPressBlock.FACING,NORTH));
        var input=barrel(l,press.south(),ItemStack.EMPTY);var out=barrel(l,press.north(),ItemStack.EMPTY);
        final int[] start={0};
        t.startSequence().thenWaitUntil(()->t.assertTrue(b.reserve()==20800,"only one finite coal/water boiler spins the full bank"))
            .thenExecute(()->{
                l.removeBlock(cable,false);l.removeBlock(south,false);
                t.assertTrue(!VoxelPlant.refresh(l,p).formed(),"one missing upper weight unbalances this wheel");
                int afterRemove=b.reserve();t.assertValueEqual(afterRemove,16000,"the removed weight takes out its share");
                l.setBlockAndUpdate(south,FLYWHEEL_RIM.get().defaultBlockState());VoxelPlant.refresh(l,p);
                t.assertValueEqual(b.reserve(),afterRemove,"adding mass back is not a free recharge");
                l.setBlockAndUpdate(p.above().north(),Blocks.STONE.defaultBlockState());
            }).thenExecuteAfter(12,()->{
                t.assertTrue(!b.clear(l),"a solid block in a previously empty sweep stops the wheel");
                l.removeBlock(p.above().north(),false);
            }).thenExecuteAfter(12,()->{
                t.assertTrue(b.clear(l),"the same saved energy can turn again when the obstruction is cleared");
                start[0]=b.reserve();input.setItem(0,new ItemStack(Items.IRON_INGOT,2));input.setChanged();
            }).thenWaitUntil(()->t.assertValueEqual(out.countItem(IRON_PLATE.get()),2,"two native iron plates after the only power lead was physically removed"))
            .thenExecute(()->{
                t.assertTrue(b.delivered()>0&&b.reserve()+b.delivered()<=start[0],"actual work plus passive drag is paid from the wheel");
                System.out.println("INERTIA_PIT_PASS shape=5x5x5 actualParts=14 decks=2; fitted weights 2400J -> 20800J; detached weight conserved remaining 16000J; coal and water powered input then unplugged; real iron plates=2 mechanicalJ="+b.delivered()+" remainingJ="+b.reserve());
            }).thenSucceed();
    }
    private static void water(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(5,2,5)).above(12);
        var channel=p.west(3);var tap=p.east();var shaft=p.west(2);var press=p.east(2);
        l.setBlockAndUpdate(p,INERTIA_SPINDLE.get().defaultBlockState());
        l.setBlockAndUpdate(p.above(),FLYWHEEL_AXLE.get().defaultBlockState());
        for(var side:new net.minecraft.core.Direction[]{NORTH,SOUTH}){
            l.setBlockAndUpdate(p.above().relative(side),FLYWHEEL_SPOKE.get().defaultBlockState());
            l.setBlockAndUpdate(p.above().relative(side,2),FLYWHEEL_RIM.get().defaultBlockState());
        }
        l.setBlockAndUpdate(p.west(),FLYWHEEL_CLUTCH.get().defaultBlockState().setValue(InertiaBlock.Clutch.FACING,WEST).setValue(InertiaBlock.Clutch.WINDING,true));
        l.setBlockAndUpdate(tap,FLYWHEEL_CLUTCH.get().defaultBlockState().setValue(InertiaBlock.Clutch.FACING,EAST));
        var axis=net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS;
        l.setBlockAndUpdate(shaft,SHAFT.get().defaultBlockState().setValue(axis,net.minecraft.core.Direction.Axis.X));
        l.setBlockAndUpdate(channel,WATER_WHEEL.get().defaultBlockState().setValue(axis,net.minecraft.core.Direction.Axis.X));
        for(int i=1;i<=2;i++){var q=channel.south(i);l.setBlockAndUpdate(q.below(),Blocks.STONE.defaultBlockState());
            l.setBlockAndUpdate(q.east(),Blocks.STONE.defaultBlockState());l.setBlockAndUpdate(q.west(),Blocks.STONE.defaultBlockState());}
        l.setBlockAndUpdate(channel.south(3),Blocks.STONE.defaultBlockState());
        l.setBlockAndUpdate(press,MECHANICAL_PRESS.get().defaultBlockState().setValue(MechanicalPressBlock.FACING,NORTH));
        var input=barrel(l,press.south(),ItemStack.EMPTY);var output=barrel(l,press.north(),ItemStack.EMPTY);
        var b=(KineticStore)l.getBlockEntity(p);t.assertTrue(VoxelPlant.refresh(l,p).formed(),"radial mass is actually fitted");
        t.assertValueEqual(b.rotor().capacity(),10400,"two cast rims at R2, not the under-sized compact wheel");
        final int[] cut={0};
        t.startSequence().thenExecuteAfter(22,()->{
            t.assertValueEqual(b.reserve(),0,"the dry wheel supplies zero");
            l.setBlockAndUpdate(channel.south(2),Blocks.WATER.defaultBlockState());
        }).thenWaitUntil(()->t.assertTrue(b.reserve()>=5600,"the real non-source water in the channel winds 5.6 kJ"))
        .thenExecute(()->{t.assertTrue(!l.getFluidState(channel.south()).isEmpty()&&!l.getFluidState(channel.south()).isSource(),"water actually flowed onto the wheel");
            cut[0]=b.reserve();l.removeBlock(shaft,false);input.setItem(0,new ItemStack(Items.IRON_INGOT));input.setChanged();})
        .thenWaitUntil(()->t.assertValueEqual(output.countItem(IRON_PLATE.get()),1,"the uncoupled flywheel supplies a real press"))
        .thenExecute(()->{t.assertTrue(b.delivered()==3600&&b.reserve()+3600<=cut[0],"nine paid strokes with no replacement winding");
            System.out.println("WATER_WOUND_PASS paidInBeforeCut="+cut[0]+"J pressPaid="+b.delivered()+"J plates=1 reserve="+b.reserve()+"J; zero before water, no electric connection");})
        .thenExecute(()->{
            var head=p.east(3);var mill=p.east(5);
            l.setBlockAndUpdate(press,ROTOR_BED.get().defaultBlockState().setValue(RotorBedBlock.FACING,EAST));
            l.setBlockAndUpdate(press.north(),FIELD_COIL.get().defaultBlockState().setValue(FieldCoilBlock.FACING,SOUTH));
            l.setBlockAndUpdate(press.south(),FIELD_COIL.get().defaultBlockState().setValue(FieldCoilBlock.FACING,NORTH));
            l.setBlockAndUpdate(head,SHAFT_ALTERNATOR.get().defaultBlockState().setValue(AlternatorBlock.FACING,EAST));
            l.setBlockAndUpdate(p.east(4),POWER_CABLE.get().defaultBlockState());
            var storage=POWER_ACCUMULATOR.get().defaultBlockState();l.setBlockAndUpdate(mill,storage);
            MachinePorts.resolve(l,mill,storage).with(MachinePorts.Role.POWER,WEST).write(l,mill,storage);
            t.assertValueEqual(PowerCableBlock.transfer(l,mill,WEST,500,500,false),0,"secondary generation cannot masquerade as primary steam");
            t.assertTrue(b.delivered()==3600,"an inlet preview must not discharge the spindle");
            var draw=WIRE_MILL.get().defaultBlockState().setValue(WireMillBlock.FACING,NORTH);l.setBlockAndUpdate(mill,draw);
            MachinePorts.resolve(l,mill,draw).with(MachinePorts.Role.POWER,WEST).with(MachinePorts.Role.SHAFT,WEST).with(MachinePorts.Role.FEED,SOUTH).with(MachinePorts.Role.PRODUCT,NORTH).write(l,mill,draw);
            barrel(l,mill.north(),ItemStack.EMPTY);barrel(l,mill.south(),new ItemStack(COPPER_STRIP.get()));
        }).thenWaitUntil(()->t.assertValueEqual(((Container)l.getBlockEntity(p.east(5).north())).countItem(COPPER_WIRE.get()),2,"two drawn wires from rotor-generated electricity"))
        .thenExecute(()->{
            var head=p.east(3);var mill=p.east(5);
            t.assertTrue(b.delivered()==4400,"4 shaft teeth supplied 800 J, not fictitious electrical credit");
            t.assertValueEqual(EnergyBuffer.storedJ(l,head,l.getBlockState(head)),100,"600 J generated, 500 spent, 100 retained");
            System.out.println("FLYWHEEL_GENERATION_PASS shaft=800J generatorCredit=100J paidElectricity=500J wire=2");
            l.removeBlock(press.north(),false);l.removeBlock(press.south(),false);
            for(int x=2;x<=4;x++)l.setBlockAndUpdate(p.east(x),SHAFT.get().defaultBlockState().setValue(axis,net.minecraft.core.Direction.Axis.X));
            var inlet=(Container)l.getBlockEntity(mill.south());inlet.setItem(0,new ItemStack(COPPER_STRIP.get()));inlet.setChanged();
        }).thenWaitUntil(()->t.assertValueEqual(((Container)l.getBlockEntity(p.east(5).north())).countItem(COPPER_WIRE.get()),4,"two more wires only through a physical shaft"))
        .thenExecuteAfter(85,()->{
            var mill=p.east(5);t.assertTrue(b.delivered()==5000,"last 600 J came through the shaft and stopped with the finished item");
            t.assertValueEqual(EnergyBuffer.storedJ(l,mill,l.getBlockState(mill)),100,"500 J paid, 100 J kept for the next actual item");
            System.out.println("FLYWHEEL_DIRECT_PASS shaft=600J, retainedWork=100J, two added wires; no current drawn after input emptied");
        }).thenSucceed();
    }
}
