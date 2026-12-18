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
public final class EtchDiverterTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","switch_a_real_etched_crystal");
    @SubscribeEvent static void functions(RegisterEvent e){
        e.register(Registries.TEST_FUNCTION,r->r.register(ID,EtchDiverterTest::run));
    }
    @SubscribeEvent static void tests(RegisterGameTestsEvent e){
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
                new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1380,0,true)));
    }
    static Container box(ServerLevel l,BlockPos p){
        l.setBlockAndUpdate(p,Blocks.BARREL.defaultBlockState());return (Container)l.getBlockEntity(p);
    }
    static BlockPos supply(GameTestHelper t,ServerLevel l,BlockPos p,Direction d,int joules){
        l.setBlockAndUpdate(p.relative(d),POWER_CABLE.get().defaultBlockState());
        l.setBlockAndUpdate(p,POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,d));
        t.assertTrue(EnergyBuffer.storeJ(l,p,l.getBlockState(p),joules),"finite power budget at "+p);
        return p;
    }
    static int balance(ServerLevel l,BlockPos p){return EnergyBuffer.storedJ(l,p,l.getBlockState(p));}
    private static boolean loaded(ServerLevel l,BlockPos p){
        var s=l.getBlockState(p);
        return s.hasProperty(EtchLinkBlock.LOADED)&&s.getValue(EtchLinkBlock.LOADED);
    }
    private static void run(GameTestHelper t){
        var l=t.getLevel();var seed=t.absolutePos(new BlockPos(6,5,6));
        var core=new BlockPos((seed.getX()>>4)*16+6,seed.getY(),(seed.getZ()>>4)*16+8);
        for(int x=-4;x<=7;x++)for(int y=0;y<=6;y++)for(int z=-6;z<=5;z++)
            l.setBlockAndUpdate(core.offset(x,y,z),Blocks.AIR.defaultBlockState());
        EtchingLayouts.forked().forEach((p,s)->l.setBlockAndUpdate(core.offset(p),s));
        var stock=box(l,core.west(2));var crumbs=box(l,core.offset(2,0,1));var finished=box(l,core.offset(2,0,-3));
        var wet=supply(t,l,core.south(4),NORTH,8000);
        var lower=supply(t,l,core.offset(3,0,-4),SOUTH,4000);
        var upper=supply(t,l,core.offset(2,4,0),WEST,4000);
        var pipeAt=core.offset(-2,0,1);
        l.setBlockAndUpdate(pipeAt,FLUID_PIPE.get().defaultBlockState().setValue(FluidPipeBlock.JOINT,FluidPipeBlock.Joint.ALONG_X));
        var body=VoxelPlant.refresh(l,core);
        var tracks=EtchTrackPlan.read(body,EtchingGallery.stations(body));
        t.assertTrue(body.formed()&&body.bounds().x()==5&&body.bounds().y()==5
                &&tracks.intoPress().size()==2&&tracks.switches().size()==1&&l.isEmptyBlock(core.offset(1,0,0)),
                "one open 5-block-high body, one actual fork and two individually powered levels");
        var pipe=l.getCapability(Capabilities.Fluid.BLOCK,pipeAt,WEST);
        t.assertTrue(pipe!=null,"the real external rinse inlet exists");
        try(var tx=Transaction.openRoot()){
            t.assertValueEqual(pipe.insert(0,FluidResource.of(Fluids.WATER),500,tx),500,"two real wet strokes");
            tx.commit();
        }
        stock.setItem(0,new ItemStack(Items.COPPER_NUGGET,18));stock.setItem(1,new ItemStack(Items.AMETHYST_SHARD,2));
        stock.setItem(2,new ItemStack(SILICA_PLATE.get(),2));stock.setItem(3,new ItemStack(COPPER_STRIP.get(),4));
        var fork=core.offset(EtchingLayouts.FORK);var selector=fork.south();
        var upperEntry=core.offset(EtchingLayouts.UPPER_WAY.getFirst());
        var upperBend=core.offset(EtchingLayouts.UPPER_WAY.getLast());
        var straight=core.offset(EtchingLayouts.INTERNAL_WAY.get(3));
        var originalBend=l.getBlockState(upperBend);
        l.setBlockAndUpdate(upperBend,originalBend.setValue(EtchLinkBlock.INPUT,EAST));
        l.setBlockAndUpdate(selector,Blocks.REDSTONE_BLOCK.defaultBlockState());
        VoxelPlant.refresh(l,core);
        var wetShop=(EtchingGallery)l.getBlockEntity(core);
        t.startSequence().thenExecuteAfter(55,()->{
            t.assertTrue(balance(l,wet)==8000&&balance(l,lower)==4000&&balance(l,upper)==4000&&wetShop.water()==500,
                    "a broken selected branch cannot silently produce along its intact straight exit");
            t.assertTrue(l.getBlockState(fork).getValue(EtchDiverter.DIVERTED),"the real trace sees the live signal");
            l.setBlockAndUpdate(selector,Blocks.AIR.defaultBlockState());
            l.setBlockAndUpdate(upperBend,originalBend);VoxelPlant.refresh(l,core);
        }).thenWaitUntil(()->t.assertTrue(loaded(l,straight)&&!loaded(l,upperEntry)&&finished.isEmpty(),
                    "first actually paid crystal goes into the straight physical trail"))
          .thenExecute(()->l.setBlockAndUpdate(selector,Blocks.REDSTONE_BLOCK.defaultBlockState()))
          .thenWaitUntil(()->t.assertTrue(loaded(l,upperEntry)&&l.getBlockState(fork).getValue(EtchDiverter.DIVERTED),
                    "the next real crystal uses the now selected raised trail"))
          .thenWaitUntil(()->t.assertValueEqual(finished.countItem(CONTROL_CIRCUIT.get()),4,"two paid dry batches actually delivered"))
          .thenExecute(()->{
              t.assertTrue(stock.isEmpty()&&crumbs.countItem(Items.COPPER_NUGGET)==2&&wetShop.water()==0
                    &&balance(l,wet)==0&&balance(l,upper)==0&&balance(l,lower)==0,
                    "8kJ wet plus independently 4kJ for each dry platen and exactly 500 mB; old branch still finished after switch");
              for(var p:EtchingLayouts.INTERNAL_WAY)t.assertFalse(loaded(l,core.offset(p)),"nothing duplicated in the straight route");
              for(var p:EtchingLayouts.UPPER_WAY)t.assertFalse(loaded(l,core.offset(p)),"nothing duplicated in the upper route");
              System.out.println("ETCH_DIVERTER_PASS: one real straight trail + one raised trail; 4 boards, 16kJ, 500mB; invalid selected path refused, already accepted parcel still delivered.");
          }).thenSucceed();
    }
}
