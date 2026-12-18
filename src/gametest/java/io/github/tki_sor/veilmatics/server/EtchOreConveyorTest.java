package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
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

/// Unprocessed crushed ore crosses both real machines without spawning or
/// feeding any intermediate copper. Each actual one-item belt is still free
/// to retain its parcel while the next factory is backed up.
@EventBusSubscriber(modid="veilmatics")
public final class EtchOreConveyorTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","ore_screen_feeds_etching_belts");
    @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,EtchOreConveyorTest::run));}
    @SubscribeEvent public static void test(RegisterGameTestsEvent e){
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
                new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1400,0,true)));
    }
    private static Container barrel(ServerLevel l,BlockPos p){
        l.setBlockAndUpdate(p,Blocks.BARREL.defaultBlockState());return (Container)l.getBlockEntity(p);
    }
    private static void belt(ServerLevel l,BlockPos p,Direction d){
        l.setBlockAndUpdate(p.below(),Blocks.STONE.defaultBlockState());
        l.setBlockAndUpdate(p,BELT.get().defaultBlockState().setValue(TransportBlock.FACING,d));
    }
    private static void run(GameTestHelper h){
        var l=h.getLevel();var o=h.absolutePos(new BlockPos(9,3,7));
        EtchingLayouts.cells(false).forEach((p,s)->l.setBlockAndUpdate(o.offset(p),s));
        var coop=o.offset(0,0,-1);
        l.setBlockAndUpdate(coop,ETCHING_STOCK.get().defaultBlockState().setValue(EtchingPart.Port.FACING,NORTH));
        var gem=barrel(l,coop.north());gem.setItem(0,new ItemStack(Items.AMETHYST_SHARD));
        var screen=o.west(5);var wash=screen.south();var charge=o.south(4);
        l.setBlockAndUpdate(wash,WASH_HEADWORKS.get().defaultBlockState());
        l.setBlockAndUpdate(screen,GRAVITY_SCREEN.get().defaultBlockState().setValue(GravityWash.Deck.FACING,EAST));
        var raw=barrel(l,screen.west());raw.setItem(0,new ItemStack(CRUSHED_COPPER.get()));
        for(int x=2;x<=4;x++)belt(l,o.west(x),EAST);
        belt(l,screen.below(),NORTH);
        var iron=barrel(l,screen.below().north());
        var chips=barrel(l,o.east(3));var grains=barrel(l,o.offset(3,0,1));
        belt(l,o.offset(2,0,1),EAST);
        l.setBlockAndUpdate(o.east(2),Blocks.STONE.defaultBlockState());
        l.setBlockAndUpdate(o.south(3),POWER_CABLE.get().defaultBlockState());
        l.setBlockAndUpdate(charge,POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,NORTH));
        h.assertTrue(EnergyBuffer.storeJ(l,charge,l.getBlockState(charge),5000),"a finite independent capacitor powers the etching work");
        VoxelPlant.refresh(l,o);VoxelPlant.refresh(l,wash);
        var wet=ProcessBuffer.get(l,wash,true);wet.store(2000);
        var gallery=(EtchingGallery)l.getBlockEntity(o);
        var pipe=o.offset(-2,0,1);
        l.setBlockAndUpdate(pipe,FLUID_PIPE.get().defaultBlockState().setValue(FluidPipeBlock.JOINT,FluidPipeBlock.Joint.ALONG_X));
        var source=l.getCapability(Capabilities.Fluid.BLOCK,pipe,WEST);
        h.assertTrue(source!=null&&VoxelPlant.read(l,o).formed()&&VoxelPlant.read(l,wash).formed(),"both physical production lines and real water connections formed");
        var water=FluidResource.of(Fluids.WATER);
        try(var tx=Transaction.openRoot()){
            h.assertValueEqual(wet.handler(null,false).insert(0,water,250,tx),250,"finite mineral rinse");
            h.assertValueEqual(source.insert(0,water,250,tx),250,"finite etching water through glass pipe");
            tx.commit();
        }
        h.startSequence().thenWaitUntil(()->{
            h.assertValueEqual(gallery.stagedCopper(),11,"11 copper nuggets arrive from one actual mineral wash");
            h.assertValueEqual(iron.countItem(Items.IRON_NUGGET),3,"the iron crop arrives on its own real lower belt");
        }).thenExecute(()->{
            h.assertValueEqual(gallery.water(),250,"occluded output belt leaves all water");
            h.assertValueEqual(gem.countItem(Items.AMETHYST_SHARD),1,"occluded output belt leaves the untouched crystal");
            h.assertValueEqual(EnergyBuffer.storedJ(l,charge,l.getBlockState(charge)),5000,"no electrical bill despite delivered stock");
            belt(l,o.east(2),EAST);
        }).thenWaitUntil(()->{
            h.assertValueEqual(chips.countItem(ETCHED_CRYSTAL.get()),1,"one etched crystal reaches its belt destination");
            h.assertValueEqual(grains.countItem(Items.COPPER_NUGGET),1,"one recovery nugget reaches its separate belt destination");
        }).thenExecute(()->{
            h.assertValueEqual(EnergyBuffer.storedJ(l,charge,l.getBlockState(charge)),1000,"4 kJ actually left the etching grid");
            h.assertValueEqual(wet.joules(),0,"2 kJ actual mineral washing finished");
            h.assertValueEqual(wet.waterMb()+gallery.water(),0,"two genuine 250 mB doses consumed");
            h.assertValueEqual(gallery.stagedCopper(),2,"there are two real unused copper grains, not a hidden manufactured batch");
            h.assertValueEqual(raw.countItem(CRUSHED_COPPER.get()),0,"one true crushed copper was consumed");
            System.out.println("ORE_TO_ETCH_PASS 1 crushed copper + 1 shard, 500mB/6000J -> 1 etched chip via its actual belt, 1 recovered nugget + 2 staged + 3 real iron nuggets.");
        }).thenSucceed();
    }
}
