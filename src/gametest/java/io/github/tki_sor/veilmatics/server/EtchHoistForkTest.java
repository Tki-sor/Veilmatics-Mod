package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

@EventBusSubscriber(modid="veilmatics")
public final class EtchHoistForkTest{
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","hoist_to_press_or_external_circuit");
    @SubscribeEvent static void fn(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,EtchHoistForkTest::run));}
    @SubscribeEvent static void test(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(
        ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),2500,0,true)));}
    static void run(GameTestHelper h){
        var l=h.getLevel();var p=h.absolutePos(new BlockPos(9,5,8));
        for(int x=-6;x<=5;x++)for(int y=-2;y<=4;y++)for(int z=-2;z<=6;z++)l.setBlockAndUpdate(p.offset(x,y,z),Blocks.AIR.defaultBlockState());
        var mode=EtchSideCell.Stage.SIDE_PRESS;var wet=p.offset(EtchSideCell.second(mode));var bed=p.offset(EtchSideCell.platen(mode));
        var selector=p.offset(EtchSideCell.CIRCUIT_SELECTOR);var outside=p.offset(EtchSideCell.CIRCUIT_RECEIVER);
        var stock=EtchSideCellTest.barrel(l,p.west(2));var grain=EtchSideCellTest.barrel(l,p.below(2));var boards=EtchSideCellTest.barrel(l,bed.west(2));
        var external=EtchSideCellTest.barrel(l,outside);var unused=EtchSideCellTest.barrel(l,p.east(2));
        EtchSideCell.circuitLine().forEach((at,s)->l.setBlockAndUpdate(p.offset(at),s));
        l.setBlockAndUpdate(p.offset(EtchSideCell.FIRST).east().below(),Blocks.REDSTONE_BLOCK.defaultBlockState());
        EtchSideCellTest.power(l,wet.east(),EAST);EtchSideCellTest.power(l,bed.south(),SOUTH);
        var shape=VoxelPlant.refresh(l,p);var hall=(EtchingGallery)l.getBlockEntity(p);
        var route=EtchGantryClearance.routes(shape).routes().get(wet);var chutes=EtchTrackPlan.read(shape,EtchingGallery.stations(shape));
        h.assertTrue(route!=null&&route.output().equals(selector)&&chutes.exports().containsKey(p.offset(EtchSideCell.CIRCUIT_GATE))&&chutes.intoPress().containsKey(bed),"one physical clamp seats at the selector over the two real process destinations");
        var rinse=l.getCapability(Capabilities.Fluid.BLOCK,p.north(),NORTH);
        try(var tx=Transaction.openRoot()){h.assertTrue(rinse!=null&&rinse.insert(0,FluidResource.of(Fluids.WATER),500,tx)==500,"two real paid rinses");tx.commit();}
        stock.setItem(0,new ItemStack(Items.COPPER_INGOT));stock.setItem(1,new ItemStack(Items.AMETHYST_SHARD));
        stock.setItem(2,new ItemStack(SILICA_PLATE.get()));stock.setItem(3,new ItemStack(COPPER_STRIP.get(),2));
        h.startSequence().thenWaitUntil(()->h.assertValueEqual(boards.countItem(CONTROL_CIRCUIT.get()),2,"first batch crossed west under the hoist into the dry platen"))
        .thenExecute(()->{
            h.assertTrue(external.isEmpty()&&unused.isEmpty()&&grain.countItem(Items.COPPER_NUGGET)==1&&hall.water()==250,"first charge has only one destination");
            l.setBlockAndUpdate(selector.below(),Blocks.REDSTONE_BLOCK.defaultBlockState());
            stock.setItem(0,new ItemStack(Items.COPPER_NUGGET,9));stock.setItem(1,new ItemStack(Items.AMETHYST_SHARD));
        }).thenWaitUntil(()->h.assertValueEqual(external.countItem(ETCHED_CRYSTAL.get()),1,"the same wet clamp hands a second crystal to the outward branch"))
        .thenIdle(60).thenExecute(()->{
            h.assertTrue(boards.countItem(CONTROL_CIRCUIT.get())==2&&grain.countItem(Items.COPPER_NUGGET)==2&&external.countItem(ETCHED_CRYSTAL.get())==1&&
                stock.isEmpty()&&unused.isEmpty()&&hall.water()==0,"every piece and every rinse separately accounted for, unpowered bath never delivered");
            System.out.println("WET_HOIST_FORK_LIVE sameWetBay=true fittedClamps=true firstDryBoards=2 secondExternalWafer=1 grains=2 waterPaid=500mB oldGate=0");h.succeed();
        });
    }
}
