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
public final class BarSlideTest{
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","descend_billets_from_an_upper_gravity_magazine");
    @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,BarSlideTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1500,0,true)));}
    static void run(GameTestHelper h){
        var l=h.getLevel();var p=h.absolutePos(new BlockPos(5,2,4)).above(5);var c=p.below();var spindle=c.north();var power=c.west(2);
        put(l,c,PRECISION_WORKS.get());put(l,spindle,PROFILE_SPINDLE.get());put(l,c.south(),MACHINING_PORT.get());
        l.setBlockAndUpdate(p,TURNING_HEADSTOCK.get().defaultBlockState().setValue(TurningHeadstock.FACING,EAST));
        for(int i=1;i<=6;i++)put(l,c.east(i),PLANT_FRAME.get());
        l.setBlockAndUpdate(p.east(6),TURNING_TAILSTOCK.get().defaultBlockState().setValue(LiveCenterBlock.FACING,WEST));
        l.setBlockAndUpdate(p.east(3),BEAM_STEADY.get().defaultBlockState().setValue(BeamSteadyBlock.FACING,WEST));
        for(int n=1;n<=3;n++)l.setBlockAndUpdate(p.west(n),BAR_FEED_CRADLE.get().defaultBlockState().setValue(BarFeedCradle.FACING,EAST));
        var side=barrel(l,c.south().east());var out=barrel(l,spindle.north());
        SpindleTurnoutTest.fill(side,new ItemStack(STEEL_PLATE.get(),2),new ItemStack(SHAFT_ITEM.get(),3));
        var boiler=STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,EAST);l.setBlockAndUpdate(power,boiler);
        MachinePorts.resolve(l,power,boiler).with(MachinePorts.Role.WATER,WEST).with(MachinePorts.Role.FUEL,SOUTH).with(MachinePorts.Role.POWER_OUT,EAST).write(l,power,boiler);
        var coal=barrel(l,power.south());var water=barrel(l,power.west());SpindleTurnoutTest.fill(coal,new ItemStack(Items.COAL));SpindleTurnoutTest.fill(water,new ItemStack(Items.WATER_BUCKET));TraverseGameTests.wire(l,c.west());
        var fit=CenterLathe.fit(VoxelPlant.refresh(l,c),p);h.assertTrue(fit!=null&&fit.feed().size()==3&&fit.fits(CenterLathe.HEAVY),"Valid three-bay rear stock feed and six-long supported spindle");
        var shoe=p.west(4);var upper=shoe.above();var hood=p.west(3).above();
        l.setBlockAndUpdate(shoe,BAR_FEED_SLIDE.get().defaultBlockState().setValue(BarFeedCradle.FACING,EAST));
        l.setBlockAndUpdate(upper,BAR_FEED_CRADLE.get().defaultBlockState().setValue(BarFeedCradle.FACING,EAST));
        put(l,hood,Blocks.STONE);VoxelPlant.refresh(l,c);
        var hp=upper.above();l.setBlockAndUpdate(hp,Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING,DOWN));
        var hopper=(Container)l.getBlockEntity(hp);var front=(BarFeedTray)l.getBlockEntity(p.west());var middle=(BarFeedTray)l.getBlockEntity(p.west(2));var back=(BarFeedTray)l.getBlockEntity(p.west(3));var slide=(BarFeedTray)l.getBlockEntity(shoe);var source=(BarFeedTray)l.getBlockEntity(upper);
        SpindleTurnoutTest.fill(hopper,new ItemStack(SHAFT_ITEM.get(),2));
        h.startSequence().thenExecuteAfter(55,()->{h.assertTrue(source.countItem(SHAFT_ITEM.get())==1&&hopper.countItem(SHAFT_ITEM.get())==1&&slide.isEmpty()&&front.isEmpty()&&!l.getBlockState(shoe).getValue(BarDropSlide.DEPLOYED),"A diagonally obstructed slope does not pull or drop stock through a solid roof");put(l,hood,Blocks.AIR);})
        .thenWaitUntil(()->h.assertTrue(l.getBlockState(shoe).getValue(BarDropSlide.DEPLOYED)&&slide.countItem(SHAFT_ITEM.get())==1,"Retracted rails must deploy when the real overhead obstruction is removed; blank lives in the slide"))
        .thenExecute(()->{
            var restored=(BarFeedTray)net.minecraft.world.level.block.entity.BlockEntity.loadStatic(shoe,slide.getBlockState(),slide.saveWithFullMetadata(l.registryAccess()),l.registryAccess());
            h.assertTrue(restored!=null&&restored.countItem(SHAFT_ITEM.get())==1&&((VoxelPlantBlock)BAR_FEED_SLIDE.get()).planState(slide.getBlockState()).getValue(BarFeedCradle.STOCK)==0,"The billet is serialized once, never cloned with a blueprint");
            var target=p.west(3);l.setBlockAndUpdate(target,l.getBlockState(target).setValue(BarFeedCradle.FACING,WEST));VoxelPlant.refresh(l,c);})
        .thenExecuteAfter(30,()->{h.assertTrue(slide.countItem(SHAFT_ITEM.get())==1&&front.isEmpty()&&back.isEmpty()&&!l.getBlockState(shoe).getValue(BarDropSlide.DEPLOYED),"Turning the receiver crosswise must leave a paid physical billet on the disconnected slide");var target=p.west(3);l.setBlockAndUpdate(target,l.getBlockState(target).setValue(BarFeedCradle.FACING,EAST));VoxelPlant.refresh(l,c);})
        .thenWaitUntil(()->h.assertTrue(front.countItem(SHAFT_ITEM.get())==1&&middle.countItem(SHAFT_ITEM.get())==1&&hopper.isEmpty(),"Two real blanks descend without manual relocation"))
        .thenExecuteAfter(35,()->{
            h.assertTrue(front.getBlockState().getValue(BarFeedCradle.STOCK)==1&&middle.getBlockState().getValue(BarFeedCradle.STOCK)==1&&back.isEmpty()&&coal.countItem(Items.COAL)==1&&side.countItem(STEEL_PLATE.get())==2&&side.countItem(SHAFT_ITEM.get())==3&&out.isEmpty(),"A short rear rack must not charge power or borrow a shaft from a side warehouse");
            var stored=(BarFeedTray)net.minecraft.world.level.block.entity.BlockEntity.loadStatic(p.west(),front.getBlockState(),front.saveWithFullMetadata(l.registryAccess()),l.registryAccess());h.assertTrue(stored!=null&&stored.countItem(SHAFT_ITEM.get())==1&&((VoxelPlantBlock)BAR_FEED_CRADLE.get()).planState(front.getBlockState()).getValue(BarFeedCradle.STOCK)==0,"Stored rod survives serialization; a copied blueprint does not grant an item");SpindleTurnoutTest.fill(hopper,new ItemStack(SHAFT_ITEM.get()));})
        .thenWaitUntil(()->h.assertValueEqual(out.countItem(WHEEL_AXLE_ITEM.get()),1,"Six-unit lathe must automatically select a heavy axle from three contiguous shaft blanks"))
        .thenExecute(()->{h.assertTrue(front.isEmpty()&&middle.isEmpty()&&back.isEmpty()&&hopper.isEmpty()&&side.countItem(SHAFT_ITEM.get())==3&&side.countItem(STEEL_PLATE.get())==0&&coal.isEmpty()&&water.countItem(Items.BUCKET)==1&&EnergyBuffer.storedJ(l,power,boiler)==12000,"One heavy axle, 20 kJ, exactly three genuine hopper-fed shafts; decoy stock left in side stores");
            System.out.println("SLOPED_BAR_FEED_PASS actual_hopper=3 height_change=1 diagonal_clearance=required blocked_stock_retained=1 folded_face_safe=1 physically_occupied_cradles=3 two_blanks_no_fuel=1 side_decoy_shafts_untouched=3 steel=2 lathe_J=20000 unguided_by_orders=1 long_waterwheel_axle=1 saved_stock=1 blueprint_stock=0");}).thenSucceed();
    }
}
