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
public final class LongLatheTest{
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","turn_different_shafts_between_real_centers");
    @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,LongLatheTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1500,0,true)));}
    static void run(GameTestHelper h){
        var l=h.getLevel();var p=h.absolutePos(new BlockPos(5,2,4));var c=p.below();var spindle=c.north();var power=c.west(2);
        put(l,c,PRECISION_WORKS.get());put(l,spindle,PROFILE_SPINDLE.get());put(l,c.south(),MACHINING_PORT.get());
        l.setBlockAndUpdate(p,TURNING_HEADSTOCK.get().defaultBlockState().setValue(TurningHeadstock.FACING,EAST));
        for(int i=1;i<=6;i++)put(l,c.east(i),PLANT_FRAME.get());l.setBlockAndUpdate(p.east(2),TURNING_TAILSTOCK.get().defaultBlockState().setValue(LiveCenterBlock.FACING,WEST));
        var stock=barrel(l,c.south().east());var out=barrel(l,spindle.north());
        SpindleTurnoutTest.fill(stock,new ItemStack(SHAFT_ITEM.get(),5),new ItemStack(PRECISION_BEARING.get()),new ItemStack(STEEL_PLATE.get(),2));
        var boiler=STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,EAST);l.setBlockAndUpdate(power,boiler);
        MachinePorts.resolve(l,power,boiler).with(MachinePorts.Role.WATER,WEST).with(MachinePorts.Role.FUEL,SOUTH).with(MachinePorts.Role.POWER_OUT,EAST).write(l,power,boiler);
        var coal=barrel(l,power.south());var water=barrel(l,power.west());SpindleTurnoutTest.fill(coal,new ItemStack(Items.COAL));SpindleTurnoutTest.fill(water,new ItemStack(Items.WATER_BUCKET));TraverseGameTests.wire(l,c.west());
        var snap=VoxelPlant.refresh(l,c);var line=CenterLathe.fit(snap,p);
        h.assertTrue(snap.formed()&&line!=null&&line.fits(CenterLathe.LIGHT)&&!line.fits(CenterLathe.HEAVY),"Short centers do not accept a large waterwheel axle");
        var controller=ProcessBuffer.get(l,c,false);MachiningOrder.mount(controller,new KitDocketItem.Bill(List.of(new KitOrder(FLYWHEEL_AXLE_ITEM.get(),1),new KitOrder(WHEEL_AXLE_ITEM.get(),1))),false);
        h.assertTrue(controller.machiningOrder!=null,"Order mounted");int[] paid={0};
        h.startSequence().thenWaitUntil(()->h.assertTrue(out.countItem(FLYWHEEL_AXLE_ITEM.get())==1,"Short flywheel axle not delivered"))
        .thenExecute(()->{h.assertTrue(stock.countItem(SHAFT_ITEM.get())==3&&stock.countItem(PRECISION_BEARING.get())==0&&out.countItem(WHEEL_AXLE_ITEM.get())==0,"Short batch counted once");
            put(l,p.east(2),Blocks.AIR);l.setBlockAndUpdate(p.east(6),TURNING_TAILSTOCK.get().defaultBlockState().setValue(LiveCenterBlock.FACING,WEST));
            var open=CenterLathe.fit(VoxelPlant.refresh(l,c),p);h.assertTrue(open!=null&&open.unsupported()==6&&!open.fits(CenterLathe.HEAVY),"Long blank requires intermediate support");})
        .thenExecuteAfter(32,()->{h.assertTrue(stock.countItem(SHAFT_ITEM.get())==3&&EnergyBuffer.storedJ(l,power,boiler)==20000,"Unsupported setup charged power");
            l.setBlockAndUpdate(p.east(3),BEAM_STEADY.get().defaultBlockState().setValue(BeamSteadyBlock.FACING,WEST));put(l,p.east(1),Blocks.STONE);
            var fit=CenterLathe.fit(VoxelPlant.refresh(l,c),p);h.assertTrue(fit!=null&&fit.unsupported()==3&&fit.fits(CenterLathe.HEAVY)&&!fit.clear(l),"Correct supports still cannot cut through terrain");})
        .thenExecuteAfter(32,()->{h.assertTrue(stock.countItem(SHAFT_ITEM.get())==3,"Obstruction should not take stock");put(l,p.east(1),Blocks.AIR);})
        .thenWaitUntil(()->h.assertTrue(ProcessBuffer.get(l,p,false).joules()>=4000,"Long shaft not yet cut"))
        .thenExecute(()->{var bed=ProcessBuffer.get(l,p,false);paid[0]=bed.joules();
            h.assertTrue(stock.countItem(SHAFT_ITEM.get())==0&&p.east(6).equals(bed.latheCentre()),"All three rods are physically clamped");
            var restored=(ProcessBuffer)net.minecraft.world.level.block.entity.BlockEntity.loadStatic(p,l.getBlockState(p),bed.saveWithFullMetadata(l.registryAccess()),l.registryAccess());
            h.assertTrue(restored!=null&&restored.joules()==paid[0]&&p.east(6).equals(restored.latheCentre()),"Serialized datum and paid work");
            put(l,p.east(6),Blocks.AIR);l.setBlockAndUpdate(p.east(5),TURNING_TAILSTOCK.get().defaultBlockState().setValue(LiveCenterBlock.FACING,WEST));VoxelPlant.refresh(l,c);})
        .thenExecuteAfter(42,()->{var bed=ProcessBuffer.get(l,p,false);
            h.assertTrue(bed.joules()==paid[0]&&stock.countItem(SHAFT_ITEM.get())==0&&out.countItem(WHEEL_AXLE_ITEM.get())==0,"Changing the end position cannot rescale, finish or duplicate mounted stock");
            put(l,p.east(5),Blocks.AIR);l.setBlockAndUpdate(p.east(6),TURNING_TAILSTOCK.get().defaultBlockState().setValue(LiveCenterBlock.FACING,WEST));VoxelPlant.refresh(l,c);})
        .thenWaitUntil(()->h.assertTrue(out.countItem(WHEEL_AXLE_ITEM.get())==1,"Long supported axle not delivered"))
        .thenExecute(()->{h.assertTrue(out.countItem(FLYWHEEL_AXLE_ITEM.get())==1&&controller.machiningOrder.complete()&&stock.isEmpty()&&coal.isEmpty()&&water.countItem(Items.BUCKET)==1&&EnergyBuffer.storedJ(l,power,boiler)==0&&ProcessBuffer.get(l,p,false).latheCentre()==null,"Conserve five shafts, two steel plates, a bearing, one steam charge, and both outputs");
            System.out.println("LONG_CENTER_LATHE_PASS center_spacing=2,6 center_rest=3 obstructed_cost=0 shifted_datum_pauses=1 real_shafts=5 steel=2 bearing=1 coal=1 water_buckets=1 short_axle=1 long_axle=1 source_J=32000 retained_work="+paid[0]);}).thenSucceed();
    }
}
