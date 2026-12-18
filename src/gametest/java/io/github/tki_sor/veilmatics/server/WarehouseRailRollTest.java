package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.InteractionHand.MAIN_HAND;
import static io.github.tki_sor.veilmatics.server.GearboxWorksTests.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
@EventBusSubscriber(modid="veilmatics")
public final class WarehouseRailRollTest{
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","roll_dual_tracks_and_open_two_real_aisles");
    @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,WarehouseRailRollTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1500,0,true)));}
    static void roll(net.minecraft.server.level.ServerLevel l,BlockPos p,boolean upper){l.setBlockAndUpdate(p,(upper?BEADED_FORM_ROLL.get():GROOVED_FORM_ROLL.get()).defaultBlockState().setValue(PlateRollBlock.Roll.AXIS,Direction.Axis.X));}
    static void run(GameTestHelper h){
        var l=h.getLevel();var p=h.absolutePos(new BlockPos(4,3,2)).above(8);var base=p.south(10);var core=base.east(2);var yield=PlateFormingTests.install(l,p,3,2);
        for(int i=0;i<3;i++)roll(l,p.east(i).above().south(2),true);
        for(int i:new int[]{0,2})for(int z:new int[]{0,4})roll(l,p.east(i).south(z),false);
        for(var end:new BlockPos[]{yield.end(),p.west().south(2).above()})l.setBlockAndUpdate(end,l.getBlockState(end).setValue(PlateRollBlock.Screw.BITE,2));
        var d=PlateRollGeometry.read(VoxelPlant.refresh(l,yield.c())).die();
        h.assertTrue(d!=null&&d.plain()==0&&d.channels()==0&&d.trackPairs()==0,"Two separated matching dies do not hold both sides of a single full-width tie");
        for(int x=0;x<5;x++)for(int z=0;z<5;z++)put(l,base.offset(x,0,z),PLANT_FRAME.get());put(l,core,WAREHOUSE_CONTROLLER.get());var cable=core.north();TraverseGameTests.wire(l,cable);var boiler=cable.north();
        var b=STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,SOUTH);l.setBlockAndUpdate(boiler,b);MachinePorts.resolve(l,boiler,b).with(MachinePorts.Role.WATER,WEST).with(MachinePorts.Role.FUEL,EAST).with(MachinePorts.Role.POWER_OUT,SOUTH).write(l,boiler,b);
        var fu=barrel(l,boiler.east());var wa=barrel(l,boiler.west());SpindleTurnoutTest.fill(fu,new ItemStack(Items.COAL));SpindleTurnoutTest.fill(wa,new ItemStack(Items.WATER_BUCKET));
        var ia=base.offset(1,1,0);var ib=base.offset(3,1,0);var gate=WAREHOUSE_PORT.get().defaultBlockState();
        for(var term:new BlockPos[]{ia,ib}){l.setBlockAndUpdate(term,gate.setValue(WarehouseBlock.Port.FACING,NORTH));put(l,term.south(2),WAREHOUSE_SHUTTLE.get());l.setBlockAndUpdate(term.south(4),gate.setValue(WarehouseBlock.Port.FACING,SOUTH).setValue(WarehouseBlock.Port.OUTLET,true));barrel(l,term.north());barrel(l,term.south(5));}
        put(l,ia.west().south(2),WAREHOUSE_BAY.get());put(l,ib.east().south(2),WAREHOUSE_BAY.get());
        for(var q:new BlockPos[]{base.offset(0,1,4),base.offset(2,1,4),base.offset(0,2,4),base.offset(0,3,4)})put(l,q,PLANT_FRAME.get());
        var intakeA=MechanicalPressBlock.inventory(l,ia.north());var intakeB=MechanicalPressBlock.inventory(l,ib.north());var binA=MechanicalPressBlock.inventory(l,ia.south(5));var binB=MechanicalPressBlock.inventory(l,ib.south(5));
        VoxelPlant.refresh(l,core);
        SpindleTurnoutTest.fill(yield.in(),new ItemStack(STEEL_PLATE.get(),4),new ItemStack(IRON_PLATE.get(),2),new ItemStack(SHAFT_ITEM.get()));
        var operator=new net.neoforged.neoforge.common.util.FakePlayer(l,new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(),"rollwright"));
        operator.setShiftKeyDown(true);
        java.util.function.BiConsumer<BlockPos,Double> shoulder=(at,dx)->{
            operator.setPos(Vec3.atCenterOf(at).add(0,1,2));l.getBlockState(at).useWithoutItem(l,operator,new BlockHitResult(Vec3.atCenterOf(at).add(dx,.45,0),UP,at,false));};
        h.startSequence().thenExecuteAfter(55,()->{
            h.assertTrue(yield.in().countItem(STEEL_PLATE.get())==4&&yield.mill(l).work()==0&&binA.isEmpty()&&binB.isEmpty(),"No output or power used without a neighboring gauge pair and no material has been offered to the uncommissioned warehouse");
            for(int z:new int[]{0,4}){l.setBlockAndUpdate(p.east(2).south(z),BENDING_ROLL.get().defaultBlockState().setValue(PlateRollBlock.Roll.AXIS,Direction.Axis.X));roll(l,p.east().south(z),false);}
            h.assertValueEqual(PlateRollGeometry.read(VoxelPlant.refresh(l,yield.c())).die().trackPairs(),1,"Moving the same two lower rolls sideways makes exactly one working paired gauge");
            // The collar is moved by a normal player's hit on a real end of the axle.
            shoulder.accept(p,.41);h.assertTrue(l.getBlockState(p).getValue(PlateRollBlock.Collar.REGISTER)==2&&PlateRollGeometry.read(VoxelPlant.refresh(l,yield.c())).die().trackPairs()==0,"Displaced entry groove cannot roll matched rails");
            shoulder.accept(p.south(4),.41);shoulder.accept(p.above().south(2),.41);
            h.assertTrue(PlateRollGeometry.read(VoxelPlant.refresh(l,yield.c())).die().trackPairs()==0,"One internally aligned lane at a different gauge cannot take a two-lane assembly");
        }).thenExecuteAfter(30,()->{
            h.assertTrue(yield.mill(l).work()==0&&yield.in().countItem(STEEL_PLATE.get())==4,"Mismatched collars cannot debit any sheet or energy");
            for(var at:new BlockPos[]{p.east(),p.east().south(4),p.east().above().south(2)})shoulder.accept(at,.41);
            var st=l.getBlockState(p.east());h.assertTrue(st.rotate(Rotation.CLOCKWISE_180).getValue(PlateRollBlock.Collar.REGISTER)==0&&st.mirror(Mirror.FRONT_BACK).getValue(PlateRollBlock.Collar.REGISTER)==0,"Blueprint rotation and mirror retain the offset along its actual working axis");
            h.assertValueEqual(PlateRollGeometry.read(VoxelPlant.refresh(l,yield.c())).die().trackPairs(),1,"Both matched paths now share the same positive axial shift");
        }).thenWaitUntil(()->h.assertValueEqual(yield.out().countItem(WAREHOUSE_TRACK_ITEM.get()),4,"Four finite preformed track sections must be in the mill's real output crate"))
        .thenExecute(()->{
            h.assertTrue(yield.mill(l).work()==4800&&yield.in().isEmpty(),"Four steel plates, two iron plates, one shaft and 4800 J actually used");
            var user=h.makeMockPlayer(GameType.SURVIVAL);
            for(var gatePos:new BlockPos[]{ia,ib})for(int i:new int[]{1,3}){
                var at=gatePos.south(i);ItemStack stack=ItemStack.EMPTY;for(int j=0;j<yield.out().getContainerSize();j++)if(yield.out().getItem(j).is(WAREHOUSE_TRACK_ITEM.get())){stack=yield.out().removeItem(j,1);break;}
                user.setItemInHand(MAIN_HAND,stack);var hit=new BlockHitResult(Vec3.atCenterOf(at.north()).add(0,0,.5),SOUTH,at.north(),false);
                h.assertTrue(!stack.isEmpty()&&((BlockItem)stack.getItem()).place(new BlockPlaceContext(user,MAIN_HAND,stack,hit)).consumesAction()&&stack.isEmpty()&&l.getBlockState(at).getValue(WarehouseBlock.Track.AXIS)==Direction.Axis.Z,"Paid for and correctly oriented one real stock rail at "+at);
            }VoxelPlant.refresh(l,core);SpindleTurnoutTest.fill(intakeA,new ItemStack(Items.COPPER_INGOT));SpindleTurnoutTest.fill(intakeB,new ItemStack(IRON_PLATE.get()));})
        .thenWaitUntil(()->{h.assertValueEqual(binA.countItem(Items.COPPER_INGOT),1,"First physical new aisle delivered copper");h.assertValueEqual(binB.countItem(IRON_PLATE.get()),1,"Second physical new aisle delivered iron");})
        .thenExecute(()->{h.assertTrue(intakeA.isEmpty()&&intakeB.isEmpty()&&yield.out().isEmpty()&&fu.isEmpty()&&wa.countItem(Items.BUCKET)==1,"Two paid warehouse moves, no duplicate crates or rails");
            System.out.println("REGISTERED_GAUGE_PASS rotated180=preserved mirrored=preserved two_off_register=zero_debit all_six_shifted=working nonadjacent=0 aligned_lanes=2 steel=4 iron_plate=2 shaft=1 mill_J=4800 real_rails=4 installed=4 working_aisles=2 delivered_copper=1 delivered_plate=1");}).thenSucceed();
    }
}
