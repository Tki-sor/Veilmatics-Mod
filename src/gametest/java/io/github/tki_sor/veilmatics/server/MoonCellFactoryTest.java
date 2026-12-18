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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class MoonCellFactoryTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","carousel_to_lunar_charging_dock");
    @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,MoonCellFactoryTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),800,0,true)));}
    private static void put(ServerLevel l,BlockPos p,Block b){l.setBlockAndUpdate(p,b.defaultBlockState());}
    private static Container bin(ServerLevel l,BlockPos p){put(l,p,Blocks.BARREL);return (Container)l.getBlockEntity(p);}
    static void run(GameTestHelper test){
        var l=test.getLevel();var p=test.absolutePos(new BlockPos(8,3,6));var acc=p.below().east();
        put(l,p,ASSEMBLY_INDEXER.get());for(Direction d:Direction.Plane.HORIZONTAL)put(l,p.relative(d),ASSEMBLY_NEST.get());
        put(l,p.south(2),ASSEMBLY_RAM.get());put(l,p.north(2),STOCK_GRIP.get());put(l,p.east(2),STOCK_GRIP.get());put(l,p.west(2),TRANSFER_TRAY.get());
        var plates=bin(l,p.north(2).below());var chips=bin(l,p.east(2).below());
        var tray=(Container)l.getBlockEntity(p.west(2));var wheel=(IndexCarrier)l.getBlockEntity(p);
        l.setBlockAndUpdate(acc,POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,WEST).setValue(PowerAccumulatorBlock.CHARGE,8));
        put(l,p.below(),POWER_CABLE.get());
        test.assertTrue(wheel.select(l,IndexCarousel.CELLS),"indexer accepts actual cell bill");
        plates.setItem(0,new ItemStack(STEEL_PLATE.get(),2));chips.setItem(0,new ItemStack(ETCHED_CRYSTAL.get()));
        var q=p.west(4);var clamp=q.east();var gate=q.west();var sink=q.west(2);
        put(l,q,LUNARIUM.get());l.setBlockAndUpdate(clamp,LUNAR_FEED.get().defaultBlockState().setValue(LunariumPart.Socket.FACING,EAST));
        l.setBlockAndUpdate(gate,LUNAR_DISCHARGE.get().defaultBlockState().setValue(LunariumPart.Socket.FACING,WEST));
        put(l,q.south(),LUNAR_BANK.get());put(l,q.above(),LUNAR_APERTURE.get());
        for(int y=2;y<12;y++)put(l,q.above(y),Blocks.AIR);put(l,sink,Blocks.AIR);
        var body=(LunariumStore)l.getBlockEntity(q);VoxelPlant.refresh(l,q);test.setTime(15000);
        test.startSequence().thenWaitUntil(()->test.assertValueEqual(body.reserve(),16,"single window accumulates two cell doses"))
            .thenExecute(()->test.setTime(6000))
            .thenWaitUntil(()->test.assertValueEqual(tray.countItem(MOON_CELL.get()),2,"07 really assembled the two empty cells"))
            .thenExecute(()->{test.assertTrue(chips.isEmpty()&&plates.isEmpty()&&body.reserve()==16,"unconnected outlet never took an empty cell");
                bin(l,sink);})
            .thenWaitUntil(()->{var h=ProcessBuffer.get(l,clamp,false);test.assertTrue(h!=null&&h.recipe()==1,"08 took the first cell into its clamp");})
            .thenExecute(()->{test.assertTrue(tray.countItem(MOON_CELL.get())==1&&body.reserve()==8,"first installed shell has exactly eight reserved doses");put(l,sink,Blocks.AIR);})
            .thenExecuteAfter(19,()->{test.assertTrue(tray.countItem(MOON_CELL.get())==1&&body.reserve()==8,"full shell stays on dock with the discharge removed");bin(l,sink);})
            .thenWaitUntil(()->{var out=(Container)l.getBlockEntity(sink);test.assertValueEqual(out.countItem(CHARGED_MOON_CELL.get()),2,"both real 07 cells emerge at 08 after reconnection");})
            .thenExecute(()->{test.assertTrue(tray.isEmpty()&&body.reserve()==0&&EnergyBuffer.storedJ(l,acc,l.getBlockState(acc))==28000,"no duplicate product, energy debit or light");
                System.out.println("CAROUSEL_LUNAR_DOCK_PASS: 2 steel + etched crystal + 4 kJ -> 2 shells -> daylight 16 stored doses -> 2 charged cells; jam held one real cell");})
            .thenSucceed();
    }
}
