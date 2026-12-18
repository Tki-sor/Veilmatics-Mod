package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;

import io.github.tki_sor.veilmatics.simulation.Electrical;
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

@EventBusSubscriber(modid="veilmatics")
public final class CircuitLaminationTest {
    private static final Identifier TEST=Identifier.fromNamespaceAndPath("veilmatics","wet_hall_with_dry_lamination");
    @SubscribeEvent public static void registry(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(TEST,CircuitLaminationTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){
        e.registerTest(TEST,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,TEST),
                new TestData<>(e.registerEnvironment(TEST),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1300,0,true)));
    }
    private static void belt(ServerLevel l,BlockPos p,Direction d){
        l.setBlockAndUpdate(p.below(),Blocks.STONE.defaultBlockState());
        l.setBlockAndUpdate(p,BELT.get().defaultBlockState().setValue(TransportBlock.FACING,d));
    }
    private static Container barrel(ServerLevel l,BlockPos p){
        l.setBlockAndUpdate(p,Blocks.BARREL.defaultBlockState());return (Container)l.getBlockEntity(p);
    }
    private static int energy(ServerLevel l,BlockPos p){return EnergyBuffer.storedJ(l,p,l.getBlockState(p));}
    private static void power(GameTestHelper h,ServerLevel l,BlockPos p,Direction face){
        l.setBlockAndUpdate(p.relative(face),POWER_CABLE.get().defaultBlockState());
        l.setBlockAndUpdate(p,POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,face));
        h.assertTrue(EnergyBuffer.storeJ(l,p,l.getBlockState(p),7000),"finite individual power");
    }
    private static void run(GameTestHelper h){
        var l=h.getLevel();var anchor=h.absolutePos(new BlockPos(8,3,8));
        // Keep the assembled body in one already usable chunk. This yard
        // need not wait for a remote guess about the neighboring ticket.
        var p=new BlockPos((anchor.getX()>>4)*16+7,anchor.getY(),(anchor.getZ()>>4)*16+7);
        // Clear this walkway in the construction yard before forming the body.
        l.setBlockAndUpdate(p.offset(2,2,0),Blocks.AIR.defaultBlockState());
        EtchingLayouts.lamination().forEach((off,s)->l.setBlockAndUpdate(p.offset(off),s));
        var first=p.south(4);var press=p.offset(3,0,-4);
        power(h,l,first,NORTH);power(h,l,press,SOUTH);
        var raw=barrel(l,p.west(2));
        raw.setItem(0,new ItemStack(Items.COPPER_NUGGET,9));
        raw.setItem(1,new ItemStack(Items.AMETHYST_SHARD));
        raw.setItem(2,new ItemStack(SILICA_PLATE.get()));
        raw.setItem(3,new ItemStack(COPPER_STRIP.get(),2));
        var copper=barrel(l,p.offset(2,0,1));
        var output=barrel(l,p.offset(2,0,-4));
        var machine=(EtchingGallery)l.getBlockEntity(p);
        var boardBelt=p.offset(2,0,-3);l.setBlockAndUpdate(boardBelt,Blocks.STONE.defaultBlockState());
        belt(l,p.east(2),EAST); // actual finished wet crystal loops into the second input hatch
        VoxelPlant.refresh(l,p);
        var body=VoxelPlant.read(l,p);
        h.assertTrue(body.formed(),"mixed machine is "+body.phase()+": "+body.parts().size()+" physical cells");
        h.assertValueEqual(EtchingGallery.stations(body).size(),2,"wet and dry stations reach distinct real neighbors");
        h.assertTrue(l.getBlockState(p.offset(2,2,0)).isAir(),"player-defined central aisle remains empty");
        var inlet=p.offset(-2,0,1);
        l.setBlockAndUpdate(inlet,FLUID_PIPE.get().defaultBlockState().setValue(FluidPipeBlock.JOINT,FluidPipeBlock.Joint.ALONG_X));
        var cap=l.getCapability(Capabilities.Fluid.BLOCK,inlet,WEST);
        h.assertTrue(cap!=null,"real glass feed pipe");
        try(var tx=Transaction.openRoot()){
            h.assertValueEqual(cap.insert(0,FluidResource.of(Fluids.WATER),250,tx),250,"exact water for one wet heat");tx.commit();
        }
        h.startSequence().thenWaitUntil(()->h.assertValueEqual(machine.stagedCrystals(),1,"real wet stage etches and sends its crystal to the actual second input via belt"))
          .thenExecute(()->{
            h.assertValueEqual(energy(l,first),7000-Electrical.ELECTROLYSIS_J,"wet side paid exactly once");
            h.assertValueEqual(energy(l,press),7000,"obstructed board mouth does not bill the laminator");
            h.assertValueEqual(raw.countItem(COPPER_STRIP.get()),2,"lamination copper is still unspent");
            h.assertValueEqual(machine.water(),0,"only the wet side took its measured 250 mB");
            h.assertValueEqual(copper.countItem(Items.COPPER_NUGGET),1,"recovered copper is not misrouted into the other stage");
            belt(l,boardBelt,NORTH);
          }).thenWaitUntil(()->h.assertValueEqual(output.countItem(CONTROL_CIRCUIT.get()),2,"one narrow belt receives both separately metered boards"))
          .thenExecute(()->{
            h.assertValueEqual(energy(l,press),7000-Electrical.ASSEMBLY_J,"real dry fixture pays the exact lamination energy");
            h.assertValueEqual(machine.stagedCrystals(),0,"the one real chip is now part of the two boards");
            h.assertValueEqual(raw.countItem(SILICA_PLATE.get())+raw.countItem(COPPER_STRIP.get()),0,"all physical board ingredients used exactly once");
            // The same shelf, press and outlet can remain a separate dry line.
            l.setBlockAndUpdate(p.south(),Blocks.AIR.defaultBlockState());
            var dry=VoxelPlant.refresh(l,p);
            h.assertTrue(dry.formed()&&EtchingGallery.stations(dry).size()==1&&EtchingGallery.stations(dry).getFirst().press(),
                    "removing the pooling stage does not obsolete a legally formed dry line");
            System.out.println("ETCHE_AND_LAMINATE_PASS wet (4kJ,250mB) -> real crystal belt -> dry "+Electrical.ASSEMBLY_J+"J + 1 silica + 2 copper strips -> 2 controls.");
          }).thenSucceed();
    }
}
