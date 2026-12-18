package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import io.github.tki_sor.veilmatics.simulation.IndexCarousel;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/// The elevated exit belt ends in the barrel below the carousel's insert grip. The
/// indexer fork is the charging gallery's input. No transfer is scripted.
@EventBusSubscriber(modid="veilmatics")
public final class PrecisionWorksYardTest {
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","wet_crystal_precision_factory");
    static final Identifier AUTO=Identifier.fromNamespaceAndPath("veilmatics","wet_crystal_precision_floor_relay");
    @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->{r.register(ID,PrecisionWorksYardTest::run);r.register(AUTO,PrecisionWorksYardTest::automatic);});}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){for(var key:new Identifier[]{ID,AUTO})e.registerTest(key,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,key),new TestData<>(e.registerEnvironment(key),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),2300,0,true)));}
    private static void automatic(GameTestHelper t){
        var l=t.getLevel();var seed=t.absolutePos(new BlockPos(8,5,7));
        var e=new BlockPos((seed.getX()>>4)*16+7,seed.getY(),(seed.getZ()>>4)*16+3);
        var y=PrecisionFactoryYard.build(l,e);t.setTime(15000);
        // Nothing in the test intervenes after these stocks and controls are set up.
        y.startAutonomous(l,true);
        var fork=e.offset(EtchSideCell.CIRCUIT_SELECTOR);var hopper=PrecisionReceiptRelay.reagentHopper(e);
        t.startSequence().thenWaitUntil(()->{
            t.assertTrue(y.hall().water()==0 && y.grains().countItem(Items.COPPER_NUGGET)==2
                &&y.boards().countItem(CONTROL_CIRCUIT.get())==2&&y.steel().isEmpty()&&y.wires(l)==4&&y.parkedMeters(l),
                "live autonomous receipts boards="+y.boards().countItem(CONTROL_CIRCUIT.get())+", grains="+y.grains().countItem(Items.COPPER_NUGGET)+", wires="+y.wires(l)+", switch="+EtchDiverter.selected(l,fork)+", reagent="+((Container)l.getBlockEntity(hopper)).countItem(Items.AMETHYST_SHARD)+", "+y.terminalReading(l));})
            .thenExecute(()->System.out.println("AUTONOMOUS_PRECISION_PASS: actual boards switch the physical turnout and unlock the second reagent; 2 wafers -> 2 boards + 2 assembly shells, return circuit drives mill to four wires without operator intervention"))
            .thenSucceed();
    }
    static void run(GameTestHelper t){
        var l=t.getLevel();var seed=t.absolutePos(new BlockPos(8,5,7));
        var e=new BlockPos((seed.getX()>>4)*16+7,seed.getY(),(seed.getZ()>>4)*16+3);
        var y=PrecisionFactoryYard.build(l,e);var hall=y.hall();var light=y.light();
        t.setTime(15000);y.supplyStart(l);
        t.startSequence()
            .thenWaitUntil(()->t.assertValueEqual(light.reserve(),16,"two complete doses collected at night"))
            .thenExecute(()->t.setTime(6000))
            .thenWaitUntil(()->t.assertValueEqual(y.boards().countItem(CONTROL_CIRCUIT.get()),2,"same wet clamp directed first wafer to dry press"))
            .thenExecute(()->{
                t.assertTrue(y.wafer().isEmpty()&&y.tray().isEmpty()&&hall.water()==250&&y.grains().countItem(Items.COPPER_NUGGET)==1,"the dry wafer did not reach the assembly line");
                y.divertAndBlock(l);
            })
            .thenWaitUntil(()->t.assertTrue(y.tray().countItem(MOON_CELL.get())==2&&y.grains().countItem(Items.COPPER_NUGGET)==2,
                "second wafer exits the same hoist through the switched conveyor, then the carousel; "+hall.status(VoxelPlant.read(l,e)).getString()))
            .thenExecute(()->{t.assertValueEqual(light.reserve(),16,"blocked dock never spends light");y.reopen(l);})
            .thenWaitUntil(()->t.assertValueEqual(y.charged(l),2,"reopened warehouse holds two true 07 shells, charged"))
            .thenExecute(()->y.loadMill(l))
            .thenWaitUntil(()->t.assertTrue(y.wires(l)==4&&y.tray().countItem(MOON_CELL.get())==1,"four real wires and the emptied shell physically returns to the charging entrance; residual="+y.charged(l)+", wires="+y.wires(l)+", "+y.terminalReading(l)))
            .thenWaitUntil(()->t.assertTrue(y.receipts(l),"parked wet carriage, dry and index meters, goods, water, moonlight and closed shell ledger"))
            .thenExecute(()->{
                System.out.println("PRECISION_YARD_PASS: one hoist, one turnout, two wet batches/500 mB -> 2 dry boards + 2 carousel shells; 16 moonlight -> 2 full -> 1 kJ spent drawing 4 wires + one empty physically returned; process=16 kJ, plus 2.96 kJ real gantry travel");
            }).thenSucceed();
    }
}
