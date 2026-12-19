package io.github.tki_sor.veilmatics.server;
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
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static net.minecraft.core.Direction.*;

@EventBusSubscriber(modid="veilmatics")
public final class GearHobGameTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","four_hob_stations_hold_three_pairs");
    @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,GearHobGameTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),800,0,true)));}
    private static void head(ServerLevel l,BlockPos p,Direction parent){l.setBlockAndUpdate(p,INDEXING_HEAD.get().defaultBlockState().setValue(ToolRackBlock.FACING,parent));}
    static void run(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(4,3,4));var src=p.south();var out=p.north();var g=p.west(2);
        var s=GEAR_LATHE.get().defaultBlockState();l.setBlockAndUpdate(p,s);
        t.assertTrue(MachinePorts.resolve(l,p,s).with(FEED,SOUTH).with(PRODUCT,NORTH).with(POWER,WEST).write(l,p,s),"Ports");
        var supply=POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,EAST).setValue(PowerAccumulatorBlock.CHARGE,8);
        l.setBlockAndUpdate(g,supply);l.setBlockAndUpdate(p.west(),POWER_CABLE.get().defaultBlockState());EnergyBuffer.storeJ(l,g,supply,32000);
        for(var end:java.util.List.of(src,out))l.setBlockAndUpdate(end,Blocks.BARREL.defaultBlockState());
        var feed=(Container)l.getBlockEntity(src);var box=(Container)l.getBlockEntity(out);
        head(l,p.east(),WEST);head(l,p.east(2),WEST);head(l,p.east(3),WEST);
        t.assertValueEqual(IndexingHeadBlock.size(IndexingHeadBlock.rack(l,p)),4,"Four spindles on the straight bed");
        l.removeBlock(p.east(3),false);head(l,p.east(2).south(),NORTH);
        t.assertValueEqual(IndexingHeadBlock.size(IndexingHeadBlock.rack(l,p)),4,"The same outer head fitted on the return");
        for(int i=0;i<box.getContainerSize();i++)box.setItem(i,new ItemStack(Items.COBBLESTONE,64));
        // The hub's rear slide is blocked by the lower face, but the other
        // three seats share a real drive. Assign blanks to seats 1,2,3.
        l.setBlockAndUpdate(p.above(),Blocks.STONE.defaultBlockState());
        l.setBlockAndUpdate(p.east().above(),Blocks.STONE_SLAB.defaultBlockState().setValue(
                net.minecraft.world.level.block.SlabBlock.TYPE,net.minecraft.world.level.block.state.properties.SlabType.TOP));
        feed.setItem(0,new ItemStack(STEEL_PLATE.get(),3));
        t.startSequence().thenWaitUntil(()->{
            var d=ProcessBuffer.get(l,p,false);t.assertTrue(d!=null&&d.hobCut,"Three plates actually finish cutting");
        }).thenExecute(()->{
            var d=ProcessBuffer.get(l,p,false);
            t.assertValueEqual(d.hobSlots,14,"Three independently legal chucks; no phantom at the obstructed hub");
            t.assertTrue(feed.isEmpty()&&d.latheWidth==3&&box.countItem(STEEL_GEAR.get())==0,"Six finished gears kept in the three arbors");
            t.assertValueEqual(EnergyBuffer.storedJ(l,g,l.getBlockState(g)),8000,"No energy billed for the empty head");
            var tag=d.saveWithoutMetadata(l.registryAccess());
            d.latheWidth=0;d.hobCut=false;
            d.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING,l.registryAccess(),tag));
            t.assertTrue(d.hobCut&&d.latheWidth==3,"The paid pairs restore without a new invoice");
            l.removeBlock(p.east(2).south(),false);
            for(int i=0;i<box.getContainerSize();i++)box.setItem(i,ItemStack.EMPTY);
        }).thenWaitUntil(()->t.assertTrue(box.countItem(STEEL_GEAR.get())==6,"Unblocked chute dispatches all three pairs once"))
          .thenExecuteAfter(30,()->{
              t.assertTrue(box.countItem(STEEL_GEAR.get())==6 && EnergyBuffer.storedJ(l,g,l.getBlockState(g))==8000,"Saved paid gears do not bill or repeat");
              l.removeBlock(p.above(),false);
              feed.setItem(0,new ItemStack(STEEL_PLATE.get(),1));
          }).thenWaitUntil(()->t.assertTrue(box.countItem(STEEL_GEAR.get())==8,"Removing the end head leaves three working chucks"))
            .thenExecute(()->t.assertValueEqual(EnergyBuffer.storedJ(l,g,l.getBlockState(g)),0,"Only the fourth, real plate was billed"))
            .thenSucceed();
    }
}
