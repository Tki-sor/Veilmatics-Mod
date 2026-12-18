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
public final class EtchRinseRecoveryTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","closed_etch_rinse_works");
    @SubscribeEvent static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,EtchRinseRecoveryTest::closed));}
    @SubscribeEvent static void register(RegisterGameTestsEvent e){
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
                new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1500,0,true)));
    }
    private static Container box(ServerLevel l,BlockPos p){
        l.setBlockAndUpdate(p,Blocks.BARREL.defaultBlockState());return (Container)l.getBlockEntity(p);
    }
    private static void power(GameTestHelper t,ServerLevel l,BlockPos cell,Direction face,int j){
        l.setBlockAndUpdate(cell.relative(face),POWER_CABLE.get().defaultBlockState());
        l.setBlockAndUpdate(cell,POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,face));
        t.assertTrue(EnergyBuffer.storeJ(l,cell,l.getBlockState(cell),j),"real finite power");
    }
    private static int stored(ServerLevel l,BlockPos p){return EnergyBuffer.storedJ(l,p,l.getBlockState(p));}
    private static void tube(ServerLevel l,BlockPos p){l.setBlockAndUpdate(p,FLUID_PIPE.get().defaultBlockState());}
    private static void closed(GameTestHelper t){
        var l=t.getLevel();var anchor=t.absolutePos(new BlockPos(8,6,8));
        var core=new BlockPos((anchor.getX()>>4)*16+7,anchor.getY(),(anchor.getZ()>>4)*16+7);
        for(int x=-4;x<=3;++x)for(int y=-2;y<=3;++y)for(int z=-2;z<=5;++z)
            l.setBlockAndUpdate(core.offset(x,y,z),Blocks.AIR.defaultBlockState());
        EtchingLayouts.cells(false).forEach((p,s)->l.setBlockAndUpdate(core.offset(p),s));
        var collect=core.offset(0,-1,1);
        l.setBlockAndUpdate(collect,ETCHING_SETTLER.get().defaultBlockState().setValue(EtchingPart.Port.FACING,SOUTH));
        var raw=box(l,core.west(2));raw.setItem(0,new ItemStack(Items.COPPER_NUGGET,27));
        raw.setItem(1,new ItemStack(Items.AMETHYST_SHARD,3));
        var product=box(l,core.east(2));var tailings=box(l,core.offset(2,0,1));
        var processPower=core.south(4);power(t,l,processPower,NORTH,14000);
        var relay=core.offset(0,-1,3);
        l.setBlockAndUpdate(relay,RELAY_PUMP.get().defaultBlockState().setValue(RelayPumpBlock.FACING,SOUTH));
        var pumpPower=relay.west(2);power(t,l,pumpPower,EAST,4000);
        var pipeStart=collect.south();tube(l,pipeStart);
        var inlet=core.offset(-2,0,1);tube(l,inlet);
        var disconnect=core.offset(-3,-1,1);
        for(var relative:new BlockPos[]{new BlockPos(0,-1,4),new BlockPos(-1,-1,4),
                new BlockPos(-2,-1,4),new BlockPos(-3,-1,4),new BlockPos(-3,-1,3),
                new BlockPos(-3,-1,2),new BlockPos(-3,0,1)})tube(l,core.offset(relative));
        t.assertTrue(VoxelPlant.refresh(l,core).formed(),"compact body plus optional lower trapped rinse is formed");
        var capability=l.getCapability(Capabilities.Fluid.BLOCK,inlet,WEST);
        t.assertTrue(capability!=null,"real water through the actual feed line");
        try(var tx=Transaction.openRoot()){
            t.assertValueEqual(capability.insert(0,FluidResource.of(Fluids.WATER),500,tx),500,"only finite makeup water added");
            tx.commit();
        }
        t.assertTrue(EtchSettlingTank.drain(l,collect,NORTH)==null,"wrong drain facing cannot serve a line");
        var bath=(EtchingGallery)l.getBlockEntity(core);
        var settler=(EtchSettlingTank)l.getBlockEntity(collect);
        t.startSequence().thenWaitUntil(()->t.assertValueEqual(product.countItem(ETCHED_CRYSTAL.get()),2,"two paid wet runs are done before connecting recovery"))
            .thenExecute(()->{
                t.assertValueEqual(stored(l,processPower),6000,"two wet runs have been billed once");
                t.assertValueEqual(stored(l,pumpPower),4000,"broken return cannot spend any power");
                t.assertValueEqual(bath.water(),0,"source exhausted after exactly two real batches");
                t.assertValueEqual(settler.volume(),250,"the installed lower collector really holds the two half rinses");
                t.assertValueEqual(raw.countItem(Items.AMETHYST_SHARD),1,"third batch has not been fabricated on recoverable water");
                tube(l,disconnect);
            })
            .thenWaitUntil(()->t.assertValueEqual(product.countItem(ETCHED_CRYSTAL.get()),3,"the true relay pushes recovered rinse back into the working bath"))
            .thenWaitUntil(()->t.assertValueEqual(bath.water(),125,"the third paid rinse also returns its one half"))
            .thenExecute(()->{
                t.assertValueEqual(settler.volume(),0,"loop emptied only into the real inlet");
                t.assertValueEqual(stored(l,processPower),2000,"three etches used real 12kJ");
                t.assertValueEqual(stored(l,pumpPower),3250,"375 mB were moved by the actual 2J/mB relay");
                t.assertValueEqual(tailings.countItem(Items.COPPER_NUGGET),3,"unchanged separately delivered real copper recovery");
                t.assertTrue(raw.isEmpty(),"all three actual input batches were consumed once");
                System.out.println("ETCH_SETTLING_PASS 500 mB initial -> 3 wet batches of 250 mB; 375 mB reclaimed at 750 J and 125 mB remain.");
            }).thenSucceed();
    }
}
