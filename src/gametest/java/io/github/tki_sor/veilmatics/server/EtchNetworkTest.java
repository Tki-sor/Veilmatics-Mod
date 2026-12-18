package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.EtchDiverterTest.*;
import static net.minecraft.core.Direction.*;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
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
public final class EtchNetworkTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","etching_three_dry_levels");
    @SubscribeEvent static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,EtchNetworkTest::run));}
    @SubscribeEvent static void tests(RegisterGameTestsEvent e){
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
            new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1800,0,true)));
    }
    private static void feed(Container stock){
        stock.setItem(0,new ItemStack(Items.COPPER_NUGGET,9));stock.setItem(1,new ItemStack(Items.AMETHYST_SHARD));
        stock.setItem(2,new ItemStack(SILICA_PLATE.get()));stock.setItem(3,new ItemStack(COPPER_STRIP.get(),2));
    }
    private static void run(GameTestHelper t){
        var l=t.getLevel();var seed=t.absolutePos(new BlockPos(6,5,6));
        var core=new BlockPos((seed.getX()>>4)*16+6,seed.getY(),(seed.getZ()>>4)*16+8);
        for(int x=-4;x<=7;x++)for(int y=0;y<=6;y++)for(int z=-6;z<=5;z++)
            l.setBlockAndUpdate(core.offset(x,y,z),Blocks.AIR.defaultBlockState());
        EtchingLayouts.network().forEach((p,s)->l.setBlockAndUpdate(core.offset(p),s));
        var stock=box(l,core.west(2));var crumbs=box(l,core.offset(2,0,1));var finished=box(l,core.offset(2,0,-3));
        var wet=supply(t,l,core.south(4),NORTH,12000);
        var lower=supply(t,l,core.offset(3,0,-4),SOUTH,4000);
        var middle=supply(t,l,core.offset(2,4,0),WEST,4000);
        var top=supply(t,l,core.offset(3,3,4),NORTH,4000);
        var pipeAt=core.offset(-2,0,1);
        l.setBlockAndUpdate(pipeAt,FLUID_PIPE.get().defaultBlockState().setValue(FluidPipeBlock.JOINT,FluidPipeBlock.Joint.ALONG_X));
        var body=VoxelPlant.refresh(l,core);
        var plan=EtchTrackPlan.read(body,EtchingGallery.stations(body));
        t.assertTrue(body.formed()&&body.bounds().x()==5&&body.bounds().y()==5&&body.bounds().z()==5
                &&plan.intoPress().size()==3&&plan.switches().size()==2&&l.isEmptyBlock(core.offset(1,0,0)),
                "three genuinely located outlets, with two recursively attached actual forks in one open body");
        var pipe=l.getCapability(Capabilities.Fluid.BLOCK,pipeAt,WEST);
        t.assertTrue(pipe!=null,"ordinary separate rinse inlet");
        try(var tx=Transaction.openRoot()){
            t.assertValueEqual(pipe.insert(0,FluidResource.of(Fluids.WATER),750,tx),750,"three actual wet strokes");
            tx.commit();
        }
        feed(stock);
        var first=core.offset(EtchingLayouts.FORK).south();
        var second=core.offset(EtchingLayouts.UPPER_WAY.getFirst()).south();
        t.startSequence().thenWaitUntil(()->t.assertValueEqual(finished.countItem(CONTROL_CIRCUIT.get()),2,"the straight exit independently produced"))
          .thenExecute(()->{
              t.assertTrue(balance(l,lower)==0&&balance(l,middle)==4000&&balance(l,top)==4000,"only the first dry head was paid");
              l.setBlockAndUpdate(first,Blocks.REDSTONE_BLOCK.defaultBlockState());
              l.setBlockAndUpdate(second,Blocks.REDSTONE_BLOCK.defaultBlockState());feed(stock);
          }).thenWaitUntil(()->t.assertValueEqual(finished.countItem(CONTROL_CIRCUIT.get()),4,"the middle dry press was reached through two real forks"))
          .thenExecute(()->{
              t.assertTrue(balance(l,middle)==0&&balance(l,top)==4000&&balance(l,wet)==4000,"no extra draw on the third press");
              l.setBlockAndUpdate(second,Blocks.AIR.defaultBlockState());feed(stock);
          }).thenWaitUntil(()->t.assertValueEqual(finished.countItem(CONTROL_CIRCUIT.get()),6,"the uppermost dry press was reached"))
          .thenExecute(()->{
              t.assertTrue(stock.isEmpty()&&crumbs.countItem(Items.COPPER_NUGGET)==3&&balance(l,wet)==0&&balance(l,top)==0
                      &&l.getBlockEntity(core) instanceof EtchingGallery shop&&shop.water()==0,
                      "same materials, 24kJ and 750mB pay for the three actual delivered batches");
              System.out.println("ETCH_THREE_LEVELS_PASS: 2 real forks route 3 separate dry machines, 6 actual boards, 24kJ/750mB, no externally supplied etched crystals.");
          }).thenSucceed();
    }
}
