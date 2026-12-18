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
public final class EtchingInterstageTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","etched_crystal_steps_to_its_press");
    @SubscribeEvent static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,EtchingInterstageTest::run));}
    @SubscribeEvent static void tests(RegisterGameTestsEvent e){e.registerTest(ID,
        new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
            new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),900,0,true)));}
    private static Container box(ServerLevel l,BlockPos p){
        l.setBlockAndUpdate(p,Blocks.BARREL.defaultBlockState());return (Container)l.getBlockEntity(p);
    }
    private static BlockPos power(GameTestHelper t,ServerLevel l,BlockPos p,Direction d){
        l.setBlockAndUpdate(p.relative(d),POWER_CABLE.get().defaultBlockState());
        l.setBlockAndUpdate(p,POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,d));
        t.assertTrue(EnergyBuffer.storeJ(l,p,l.getBlockState(p),8000),"a real power budget at each paid stage");
        return p;
    }
    private static int balance(ServerLevel l,BlockPos p){return EnergyBuffer.storedJ(l,p,l.getBlockState(p));}
    private static void run(GameTestHelper t){
        var l=t.getLevel();var seed=t.absolutePos(new BlockPos(6,5,6));
        var root=new BlockPos((seed.getX()>>4)*16+6,seed.getY(),(seed.getZ()>>4)*16+8);
        for(int x=-4;x<=7;x++)for(int y=0;y<=6;y++)for(int z=-6;z<=5;z++)
            l.setBlockAndUpdate(root.offset(x,y,z),Blocks.AIR.defaultBlockState());
        EtchingLayouts.interstage().forEach((p,s)->l.setBlockAndUpdate(root.offset(p),s));
        var input=box(l,root.west(2));var tail=box(l,root.offset(2,0,1));var finished=box(l,root.offset(2,0,-3));
        var left=power(t,l,root.south(4),NORTH);var right=power(t,l,root.offset(3,0,-4),SOUTH);
        var inlet=root.offset(-2,0,1);
        l.setBlockAndUpdate(inlet,FLUID_PIPE.get().defaultBlockState().setValue(FluidPipeBlock.JOINT,FluidPipeBlock.Joint.ALONG_X));
        var shape=VoxelPlant.refresh(l,root);
        var track=EtchTrackPlan.read(shape,EtchingGallery.stations(shape));
        t.assertTrue(shape.formed()&&shape.bounds().y()==5&&track.fromBath().size()==1&&
                track.fromBath().values().iterator().next().size()==6&&l.isEmptyBlock(root.offset(1,0,0)),
                "the actual shape has an upstairs turning transfer from the open wet vat to the dry table with no crystal output gate");
        var pipe=l.getCapability(Capabilities.Fluid.BLOCK,inlet,WEST);
        t.assertTrue(pipe!=null,"normal exposed fluid port");
        try(var tx=Transaction.openRoot()){
            t.assertValueEqual(pipe.insert(0,FluidResource.of(Fluids.WATER),250,tx),250,"exact wet volume");tx.commit();
        }
        input.setItem(0,new ItemStack(Items.COPPER_NUGGET,9));input.setItem(1,new ItemStack(Items.AMETHYST_SHARD));
        input.setItem(2,new ItemStack(SILICA_PLATE.get()));input.setItem(3,new ItemStack(COPPER_STRIP.get(),2));
        var up=root.offset(EtchingLayouts.INTERNAL_WAY.getFirst());
        var bend=root.offset(EtchingLayouts.INTERNAL_WAY.get(2));
        t.startSequence().thenWaitUntil(()->t.assertTrue(l.getBlockState(up).getValue(EtchLinkBlock.LOADED)
                  &&finished.isEmpty()&&balance(l,right)==8000,
                  "a paid wet crystal really occupies only the first transfer opening; dry press has not been paid"))
            .thenExecute(()->{
                var s=l.getBlockState(bend);
                l.setBlockAndUpdate(bend,s.setValue(EtchLinkBlock.INPUT,UP));VoxelPlant.refresh(l,root);
            }).thenExecuteAfter(45,()->{
                t.assertTrue(l.getBlockState(up).getValue(EtchLinkBlock.LOADED)&&finished.isEmpty()
                       &&balance(l,left)==4000&&balance(l,right)==8000,
                       "turning the third actual chute the wrong way retains the first piece and buys no dry stroke");
                var s=l.getBlockState(bend);
                l.setBlockAndUpdate(bend,s.setValue(EtchLinkBlock.INPUT,WEST));VoxelPlant.refresh(l,root);
            }).thenWaitUntil(()->t.assertTrue(l.getBlockState(bend).getValue(EtchLinkBlock.LOADED)&&finished.isEmpty(),
                     "the workpiece visibly occupies the real middle cell before the press can consume it"))
            .thenWaitUntil(()->t.assertValueEqual(finished.countItem(CONTROL_CIRCUIT.get()),2,"actual two boards at the real output"))
            .thenExecute(()->{
                for(var p:EtchingLayouts.INTERNAL_WAY)t.assertTrue(!l.getBlockState(root.offset(p)).getValue(EtchLinkBlock.LOADED),
                        "every separate chute is physically empty afterward");
                t.assertTrue(input.isEmpty()&&tail.countItem(Items.COPPER_NUGGET)==1
                        &&((EtchingGallery)l.getBlockEntity(root)).water()==0&&balance(l,right)==4000&&balance(l,left)==4000,
                        "same original wet and dry bills, no raw leftovers or hidden duplicate");
                System.out.println("ETCH_INTERSTAGE_PASS six physical chutes rise, bend and descend in one irregular hall; 8kJ and 250mB -> two actual boards; a wrong chute stopped dry processing without losing the accepted crystal.");
            }).thenSucceed();
    }
}
