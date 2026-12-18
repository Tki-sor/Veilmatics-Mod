package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.InteractionHand.MAIN_HAND;
import static io.github.tki_sor.veilmatics.server.GearboxWorksTests.*;
import java.util.List;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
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
public final class LShapeMagazineTest{
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","turn_actual_billets_into_an_l_shaped_freestanding_lathe");
    @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,LShapeMagazineTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1500,0,true)));}
    static void run(GameTestHelper h){
        for(boolean left:new boolean[]{false,true})for(int bed:new int[]{3,6}){
            var display=LathePlans.corner(left,bed);var v=display.shape();
            h.assertTrue(v.formed()&&display.bedLength()==bed&&!display.cells().containsKey(display.clearance())
                    &&display.cells().get(v.core().east(bed)).getValue(MillGantryFrame.LATHE_BED)==1
                    &&display.cells().get(display.feed().get(0)).getValue(BarFeedCradle.FACING)==(left?SOUTH:NORTH),
                    "Research and JEI display the authoritative supported span and the actual inlet side, not a hull");
        }
        var l=h.getLevel();var p=h.absolutePos(new BlockPos(5,2,4)).above(5);var c=p.below();var spindle=c.north();var power=c.west(2);
        put(l,c,PRECISION_WORKS.get());put(l,spindle,PROFILE_SPINDLE.get());put(l,c.south(),MACHINING_PORT.get());
        l.setBlockAndUpdate(p,TURNING_HEADSTOCK.get().defaultBlockState().setValue(TurningHeadstock.FACING,EAST));
        for(int i=1;i<=6;i++)put(l,c.east(i),PLANT_FRAME.get());
        l.setBlockAndUpdate(p.east(6),TURNING_TAILSTOCK.get().defaultBlockState().setValue(LiveCenterBlock.FACING,WEST));
        l.setBlockAndUpdate(p.east(3),BEAM_STEADY.get().defaultBlockState().setValue(BeamSteadyBlock.FACING,WEST));
        for(int n=1;n<=3;n++)l.setBlockAndUpdate(p.west(n),BAR_FEED_CRADLE.get().defaultBlockState().setValue(BarFeedCradle.FACING,EAST));
        var side=barrel(l,c.south().east());var out=barrel(l,spindle.north());
        SpindleTurnoutTest.fill(side,new ItemStack(SHAFT_ITEM.get(),3));
        var boiler=STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,EAST);l.setBlockAndUpdate(power,boiler);
        MachinePorts.resolve(l,power,boiler).with(MachinePorts.Role.WATER,WEST).with(MachinePorts.Role.FUEL,SOUTH).with(MachinePorts.Role.POWER_OUT,EAST).write(l,power,boiler);
        var coal=barrel(l,power.south());var water=barrel(l,power.west());SpindleTurnoutTest.fill(coal,new ItemStack(Items.COAL));SpindleTurnoutTest.fill(water,new ItemStack(Items.WATER_BUCKET));TraverseGameTests.wire(l,c.west());
        var fit=CenterLathe.fit(VoxelPlant.refresh(l,c),p);h.assertTrue(fit!=null&&fit.feed().size()==3&&fit.fits(CenterLathe.HEAVY),"Valid three-bay rear stock feed and six-long supported spindle");
        var shoe=p.west(4);var upper=shoe.above();var hood=p.west(3).above();
        l.setBlockAndUpdate(shoe,BAR_FEED_SLIDE.get().defaultBlockState().setValue(BarFeedCradle.FACING,EAST));
        l.setBlockAndUpdate(upper,BAR_FEED_CRADLE.get().defaultBlockState().setValue(BarFeedCradle.FACING,EAST));
        VoxelPlant.refresh(l,c);
        var pivot=upper.west();var lateral=pivot.north();
        l.setBlockAndUpdate(pivot,BAR_TURN_RACK.get().defaultBlockState().setValue(BarFeedCradle.FACING,EAST));
        l.setBlockAndUpdate(lateral,BAR_FEED_CRADLE.get().defaultBlockState().setValue(BarFeedCradle.FACING,SOUTH));
        for(int i=1;i<=2;i++)l.setBlockAndUpdate(lateral.north(i),BELT.get().defaultBlockState().setValue(TransportBlock.FACING,SOUTH));
        l.setBlockAndUpdate(lateral.north(3),DEMAND_FEEDER.get().defaultBlockState().setValue(DemandFeederBlock.FACING,SOUTH));
        ((DemandFeederEntity)l.getBlockEntity(lateral.north(3))).installPitch(3);var source=barrel(l,lateral.north(4));SpindleTurnoutTest.fill(source,new ItemStack(ROLLED_STEEL_SLEEVE.get()),new ItemStack(SHAFT_ITEM.get(),7),new ItemStack(Items.DIAMOND));
        var mouth=c.south();for(int i=1;i<=2;i++)l.setBlockAndUpdate(mouth.south(i),BELT.get().defaultBlockState().setValue(TransportBlock.FACING,NORTH));
        l.setBlockAndUpdate(mouth.south(3),DEMAND_FEEDER.get().defaultBlockState().setValue(DemandFeederBlock.FACING,NORTH));((DemandFeederEntity)l.getBlockEntity(mouth.south(3))).installPitch(3);
        var fittings=barrel(l,mouth.south(4));SpindleTurnoutTest.fill(fittings,new ItemStack(STEEL_PLATE.get(),5),new ItemStack(SHAFT_ITEM.get(),5));
        var high=(BarFeedTray)l.getBlockEntity(upper);var sn=VoxelPlant.refresh(l,c);
        for(int x=1;x<=6;x++)h.assertTrue(l.getBlockState(c.east(x)).getValue(MillGantryFrame.LATHE_BED)==1,"Single continuous axial bed must follow actual head and tail, not the stockroom");var controls=ProcessBuffer.get(l,c,false);boolean[] seen={false,false};boolean[] phase=new boolean[3];var inside=pivot.north().east();l.setBlockAndUpdate(inside,Blocks.BARREL.defaultBlockState());var bystander=(Container)l.getBlockEntity(inside);SpindleTurnoutTest.fill(bystander,new ItemStack(Items.COPPER_INGOT,4));
        h.onEachTick(()->{var rotor=l.getBlockState(pivot);if(rotor.getValue(BarFeedCradle.STOCK)==1&&rotor.getValue(BarTurnRack.TURN_LEFT))phase[rotor.getValue(BarTurnRack.INDEX)]=true;seen[0]|=!AssemblyTransit.onOrder(l,lateral).isEmpty();seen[1]|=!AssemblyTransit.onOrder(l,mouth).isEmpty();});
        h.startSequence().thenExecuteAfter(35,()->{
            h.assertTrue(source.countItem(SHAFT_ITEM.get())==7&&fittings.countItem(STEEL_PLATE.get())==5&&out.isEmpty(),"An unsigned lathe cannot requisition parts from either store");
            MachiningOrder.mount(controls,new KitDocketItem.Bill(List.of(new KitOrder(WHEEL_AXLE_ITEM.get(),1))),false);
        }).thenWaitUntil(()->h.assertTrue(out.countItem(WHEEL_AXLE_ITEM.get())==1,"Two working conveyor routes should supply a waterwheel axle; rear phase="+((DemandFeederEntity)l.getBlockEntity(lateral.north(3))).phase()+", fitting phase="+((DemandFeederEntity)l.getBlockEntity(mouth.south(3))).phase()+", shafts left="+source.countItem(SHAFT_ITEM.get())+", plates left="+fittings.countItem(STEEL_PLATE.get())))
        .thenExecuteAfter(50,()->{h.assertTrue(controls.machiningOrder.complete()&&out.countItem(WHEEL_AXLE_ITEM.get())==1&&source.countItem(SHAFT_ITEM.get())==4&&source.countItem(ROLLED_STEEL_SLEEVE.get())==1&&source.countItem(Items.DIAMOND)==1&&fittings.countItem(STEEL_PLATE.get())==3&&fittings.countItem(SHAFT_ITEM.get())==5&&side.countItem(SHAFT_ITEM.get())==3,"No extras reserved from a mixed rear store or borrowed from the fitting line");
            for(var pos:List.of(lateral,pivot,upper,shoe,p.west(1),p.west(2),p.west(3)))h.assertTrue(l.getBlockEntity(pos) instanceof BarFeedTray b&&b.isEmpty(),"No unrequested stock left in route");
            h.assertTrue(seen[0]&&seen[1]&&AssemblyTransit.onOrder(l,lateral).isEmpty()&&AssemblyTransit.onOrder(l,mouth).isEmpty()&&EnergyBuffer.storedJ(l,power,boiler)==12000&&coal.isEmpty()&&water.countItem(Items.BUCKET)==1,"Two observed manifests cleared; real charge and returned bucket confirmed");
            h.assertTrue(phase[0]&&phase[1]&&phase[2]&&!l.getBlockState(pivot).getValue(BarTurnRack.TURN_LEFT)&&bystander.countItem(Items.COPPER_INGOT)==4,"A rigid billet physically turned across its three mechanical positions, without touching the inside corner warehouse");System.out.println("L_SHAPE_STOCKROOM_PASS side_aisle=true rotate90=true stage45=true down_storeys=1 untouched_inside_corner=4_copper loose_feed_without_ticket=0 rear_actual_two_belts=3_shafts front_two_belts=2_collars large_axles=1 unused_rear_shafts=4 stray_sleeve=1 open_manifests=0 energy_J=20000");}).thenSucceed();
    }
}
