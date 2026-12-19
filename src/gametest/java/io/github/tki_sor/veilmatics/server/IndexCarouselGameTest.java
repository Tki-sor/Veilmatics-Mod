package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.simulation.IndexCarousel.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class IndexCarouselGameTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","index_carousel_pays_each_nest");
    @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,IndexCarouselGameTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),900,0,true)));}
    private static void put(ServerLevel l,BlockPos p,Block b){l.setBlockAndUpdate(p,b.defaultBlockState());}
    private static Container bin(ServerLevel l,BlockPos p){put(l,p,Blocks.BARREL);return (Container)l.getBlockEntity(p);}
    static void run(GameTestHelper test){
        var l=test.getLevel();var p=test.absolutePos(new BlockPos(5,3,5));var acc=p.below().east();
        put(l,p,ASSEMBLY_INDEXER.get());
        for(Direction d:Direction.Plane.HORIZONTAL)put(l,p.relative(d),ASSEMBLY_NEST.get());
        put(l,p.south(2),ASSEMBLY_RAM.get());put(l,p.north(2),STOCK_GRIP.get());put(l,p.east(2),STOCK_GRIP.get());put(l,p.west(2),TRANSFER_TRAY.get());
        var plates=bin(l,p.north(2).below());var chips=bin(l,p.east(2).below());
        var output=(Container)l.getBlockEntity(p.west(2));var machine=(IndexCarrier)l.getBlockEntity(p);
        l.setBlockAndUpdate(acc,POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,Direction.WEST).setValue(PowerAccumulatorBlock.CHARGE,8));put(l,p.below(),POWER_CABLE.get());
        EnergyBuffer.storeJ(l,acc,l.getBlockState(acc),32000);
        // A slim vertical pipe through each outside corner misses both the
        // bearing ring and the loaded pallet; even a slab above the deck clears.
        for(Direction dir:Direction.Plane.HORIZONTAL){
            var tip=p.relative(dir).relative(dir.getClockWise());
            put(l,tip,FLUID_PIPE.get());put(l,tip.above(),FLUID_PIPE.get());put(l,tip.below(),FLUID_PIPE.get());
        }
        test.assertTrue(IndexFrame.inspect(l,p).ok(),"The four outer corner pipes do not lock the swept square");
        test.assertTrue(machine.select(l,CELLS),"Player sample sets cell recipe");
        plates.setItem(0,new ItemStack(STEEL_PLATE.get(),8));
        float[] held=new float[1];
        int[] pallets=new int[4];
        test.startSequence().thenWaitUntil(()->{
            float pose=machine.turnPose(l.getGameTime(),1);
            test.assertTrue(machine.turning()&&pose%1==.5f,"Real index reaches its mechanical midpoint");
        }).thenExecute(()->{
            var corner=p.north().east();put(l,corner,Blocks.STONE);
            var blocked=IndexFrame.inspect(l,p);
            test.assertTrue("sweep".equals(blocked.fault()) && corner.equals(blocked.issueAt()),"Exact physically intercepted cell during quarter turn");
            held[0]=machine.turnPose(l.getGameTime()+1,0);
            for(int i=0;i<4;i++)pallets[i]=machine.nest(i);
        }).thenExecuteAfter(12,()->{
            test.assertTrue(machine.turning()&&machine.turnPose(l.getGameTime(),1)==held[0],"An intrusive solid holds the actual halfway angle");
            for(int i=0;i<4;i++)test.assertTrue(machine.nest(i)==pallets[i],"Same workpieces stay on the same pallets during the stop");
            test.assertTrue(machine.formed(),"A blocked moving machine must keep its formed appearance");
            put(l,p.north().east(),FLUID_PIPE.get());
        }).thenExecuteAfter(95,()->{
            test.assertTrue(plates.countItem(STEEL_PLATE.get())==4 && output.isEmpty(),"Starving insert arm keeps two loaded pallets: "+machine.describe().getString());
            test.assertTrue(!machine.select(l,CABLE),"Cannot change a loaded recipe");
            chips.setItem(0,new ItemStack(ETCHED_CRYSTAL.get(),4));
            for(int i=0;i<output.getContainerSize();i++)output.setItem(i,new ItemStack(Items.COBBLESTONE,64));
        }).thenExecuteAfter(155,()->{
            test.assertTrue(machine.describe().equals(net.minecraft.network.chat.Component.translatable("status.veilmatics.assembly_indexer.full")),"Blocked fork: "+machine.describe().getString());
            // Unload and reconstruct through the vanilla save codec without touching live stock.
            var tag=machine.saveWithoutMetadata(l.registryAccess());l.removeBlockEntity(p);
            var next=new IndexCarrier(p,l.getBlockState(p));next.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING,l.registryAccess(),tag));l.setBlockEntity(next);
            for(int i=0;i<output.getContainerSize();i++)output.setItem(i,ItemStack.EMPTY);
        }).thenExecuteAfter(145,()->{
            test.assertTrue(output.countItem(MOON_CELL.get())==8&&chips.isEmpty()&&plates.isEmpty(),"Exactly eight cells after real blocked reload");
            test.assertTrue(EnergyBuffer.storedJ(l,acc,l.getBlockState(acc))==16000,"Four and only four real energy bills");
            put(l,p.west(2),STOCK_GRIP.get());put(l,p.east(2),TRANSFER_TRAY.get());
            var aux=bin(l,p.west(2).below());var m=(IndexCarrier)l.getBlockEntity(p);
            test.assertTrue(IndexFrame.inspect(l,p).reverse()&&m.select(l,CABLE),"Clear and mirror");
            plates.setItem(0,new ItemStack(Items.COPPER_INGOT,2));aux.setItem(0,new ItemStack(IRON_PLATE.get()));
        }).thenExecuteAfter(100,()->{
            var tray=(Container)l.getBlockEntity(p.east(2));
            test.assertTrue(tray.countItem(POWER_CABLE_ITEM.get())==8,"Opposite outlet actually receives eight cables");
            test.assertTrue(EnergyBuffer.storedJ(l,acc,l.getBlockState(acc))==12000,"Mirrored cable uses another 4 kJ");
        }).thenSucceed();
    }
}
