package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class PavilionParallelTrackTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","one_research_body_two_independent_tracks");
    @SubscribeEvent static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,PavilionParallelTrackTest::work));}
    @SubscribeEvent static void register(RegisterGameTestsEvent e){
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
                new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1700,0,true)));
    }
    private static Container stock(ServerLevel l,BlockPos p){
        l.setBlockAndUpdate(p,Blocks.BARREL.defaultBlockState());return (Container)l.getBlockEntity(p);
    }
    private static BlockPos supply(GameTestHelper t,ServerLevel l,BlockPos consumer,Direction out){
        var cable=consumer.relative(out);var battery=consumer.relative(out,2);
        l.setBlockAndUpdate(cable,POWER_CABLE.get().defaultBlockState());
        l.setBlockAndUpdate(battery,POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,out.getOpposite()));
        t.assertTrue(EnergyBuffer.storeJ(l,battery,l.getBlockState(battery),12000),"a physically placed metered power source");
        return battery;
    }
    private static int used(ServerLevel l,BlockPos p){return 12000-EnergyBuffer.storedJ(l,p,l.getBlockState(p));}
    private static void work(GameTestHelper t){
        var l=t.getLevel();var center=t.absolutePos(new BlockPos(7,6,7));
        var core=new BlockPos((center.getX()>>4)*16+6,center.getY(),(center.getZ()>>4)*16+5);
        for(int x=-2;x<=5;++x)for(int y=0;y<=5;++y)for(int z=-2;z<=6;++z)
            l.setBlockAndUpdate(core.offset(x,y,z),Blocks.AIR.defaultBlockState());
        PavilionLayouts.parallel(true).forEach((p,s)->l.setBlockAndUpdate(core.offset(p),s));
        var annex=core.south(4);
        var first=stock(l,core.west());var second=stock(l,annex.west());
        var firstTray=supply(t,l,core,NORTH);var secondTray=supply(t,l,annex,SOUTH);
        var firstLab=supply(t,l,core.offset(2,1,0),EAST);var secondLab=supply(t,l,core.offset(2,1,4),EAST);
        var joined=VoxelPlant.refresh(l,core);
        t.assertTrue(joined.formed()&&joined.bounds().x()==5&&joined.bounds().y()==5&&joined.bounds().z()==5,
                "same irregular physical research machine has one core and spans five blocks in each direction");
        var routing=PavilionDispatch.active(l,joined);
        t.assertTrue(routing.bays(core).size()==2&&routing.bays(annex).isEmpty()&&routing.sharing().contains(annex),
                "overlapping real rails allow exactly one dispatch source");
        var ledger=ResearchLedger.get(l);
        t.assertTrue(ledger.select(ledger.snapshot(l).revision(),ResearchNetwork.Action.PLAN,"handling"),"study four actual specimens");
        first.setItem(0,new ItemStack(SHAFT.get()));second.setItem(0,new ItemStack(IRON_PLATE.get()));
        var primary=(PavilionSupply)l.getBlockEntity(core);
        var satellite=(PavilionSupply)l.getBlockEntity(annex);
        t.startSequence().thenWaitUntil(()->t.assertValueEqual(ledger.requested(SHAFT.get().asItem()),1,"share group first delivers the real axle"))
            .thenExecute(()->{
                t.assertValueEqual(used(l,secondTray),0,"an extra feed on the same rail does not dispatch or draw power");
                t.assertTrue(satellite.parcel().isEmpty()&&second.countItem(IRON_PLATE.get())==1,"the disabled route did not draw a phantom item");
                l.setBlockAndUpdate(core.offset(1,1,2),PLANT_FRAME.get().defaultBlockState());
                var split=VoxelPlant.refresh(l,core);var routes=PavilionDispatch.active(l,split);
                t.assertTrue(split.formed()&&routes.bays(core).size()==1&&routes.bays(annex).size()==1,
                        "a supporting frame holds the shape but cannot carry a sample; separated rails do form two routes");
                first.setItem(0,new ItemStack(SHAFT.get()));second.setItem(0,new ItemStack(IRON_PLATE.get(),2));
            }).thenWaitUntil(()->t.assertTrue(!primary.parcel().isEmpty()&&!satellite.parcel().isEmpty(),
                    "two simultaneously loaded real carts on separate build-your-own rails"))
            .thenWaitUntil(()->t.assertTrue(ResearchLedger.has(l,"handling"),"four real samples finish the research across two employed bays"))
            .thenExecute(()->{
                t.assertValueEqual(used(l,firstTray),480,"the main intake pays six rail edges for two specimens");
                t.assertValueEqual(used(l,secondTray),480,"the auxiliary intake pays its own six rail edges");
                t.assertValueEqual(used(l,firstLab)+used(l,secondLab),16000,"the actual study is not duplicated or made cheaper");
                t.assertTrue(first.isEmpty()&&second.isEmpty()&&primary.parcel().isEmpty()&&satellite.parcel().isEmpty(),
                        "no phantom sample or extra cart inventory remains");
                // The player moves the receiving side to the upper annex. A body
                // controller is not required to remain exposed as a cargo intake.
                l.setBlockAndUpdate(core.west(),PLANT_FRAME.get().defaultBlockState());
                l.setBlockAndUpdate(core.east(),PLANT_FRAME.get().defaultBlockState());
                var swapped=VoxelPlant.refresh(l,core);
                t.assertTrue(swapped.formed()&&swapped.core().equals(core)
                    &&PavilionDispatch.active(l,swapped).bays(core).isEmpty()
                    &&PavilionDispatch.active(l,swapped).bays(annex).size()==1,
                    "bury the real primary opening and remove its rail; the valid annex now supplies the same controller");
                t.assertTrue(ledger.select(ledger.snapshot(l).revision(),ResearchNetwork.Action.PLAN,"steamworks"),
                    "start the next real research without rebuilding a separate machine");
                // Charge a separately metered buffer for the next research.
                t.assertTrue(EnergyBuffer.storeJ(l,secondLab,l.getBlockState(secondLab),32000),"the new project has an actual battery");
                second.setItem(0,new ItemStack(SHAFT.get(),3));second.setItem(1,new ItemStack(FLUID_PIPE.get(),3));
            }).thenWaitUntil(()->t.assertTrue(ResearchLedger.has(l,"steamworks"),"six more actual samples work only at the relocated intake"))
            .thenExecute(()->{
                t.assertTrue(second.isEmpty()&&satellite.parcel().isEmpty(),
                    "the annex did not duplicate materials or leave another sample in flight");
                t.assertValueEqual(used(l,firstTray),480,"buried controller spent no further transport energy");
                t.assertValueEqual(used(l,secondTray),1920,"the annexe pays 480 J for initial samples and 1,440 J for six later trips");
                t.assertValueEqual(EnergyBuffer.storedJ(l,secondLab,l.getBlockState(secondLab)),8000,"six real samples cost exactly 24 kJ after the move");
                System.out.println("PARALLEL_SPECIMENS_PASS one 5^3 body: shared rails only one feed, separate rails move two actual loads together, then bury the core input; ten real samples complete two studies.");
            }).thenSucceed();
    }
}
