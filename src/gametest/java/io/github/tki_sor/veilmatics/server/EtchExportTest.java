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
public final class EtchExportTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","etching_route_to_a_real_external_belt");
    @SubscribeEvent static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,EtchExportTest::run));}
    @SubscribeEvent static void tests(RegisterGameTestsEvent e){
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
            new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1450,0,true)));
    }
    private static void run(GameTestHelper t){
        var l=t.getLevel();var seed=t.absolutePos(new BlockPos(6,5,6));
        var core=new BlockPos((seed.getX()>>4)*16+6,seed.getY(),(seed.getZ()>>4)*16+8);
        for(int x=-4;x<=7;x++)for(int y=0;y<=6;y++)for(int z=-6;z<=5;z++)
            l.setBlockAndUpdate(core.offset(x,y,z),Blocks.AIR.defaultBlockState());
        EtchingLayouts.exportOrPress().forEach((p,s)->l.setBlockAndUpdate(core.offset(p),s));
        var stock=box(l,core.west(2));var crumbs=box(l,core.offset(2,0,1));var boards=box(l,core.offset(2,0,-3));
        var exit=core.offset(EtchingLayouts.ROUTED_CRYSTAL_GATE);
        var outside=exit.west();
        l.setBlockAndUpdate(outside.below(),SERVICE_DECK.get().defaultBlockState());
        l.setBlockAndUpdate(outside,BELT.get().defaultBlockState().setValue(TransportBlock.FACING,WEST));
        var crystals=box(l,outside.west());
        var wet=supply(t,l,core.south(4),NORTH,8000);
        var lower=supply(t,l,core.offset(3,0,-4),SOUTH,4000);
        var pipeAt=core.offset(-2,0,1);
        l.setBlockAndUpdate(pipeAt,FLUID_PIPE.get().defaultBlockState().setValue(FluidPipeBlock.JOINT,FluidPipeBlock.Joint.ALONG_X));
        var body=VoxelPlant.refresh(l,core);
        var routes=EtchTrackPlan.read(body,EtchingGallery.stations(body));
        t.assertTrue(body.formed()&&routes.intoPress().size()==1&&routes.exports().containsKey(exit),
                "the actual upper crystal gate and separate lower dry platen both joined the real internal track");
        var pipe=l.getCapability(Capabilities.Fluid.BLOCK,pipeAt,WEST);
        t.assertTrue(pipe!=null,"real external water");
        try(var tx=Transaction.openRoot()){
            t.assertValueEqual(pipe.insert(0,FluidResource.of(Fluids.WATER),500,tx),500,"two original wet charges");
            tx.commit();
        }
        stock.setItem(0,new ItemStack(Items.COPPER_NUGGET,9));stock.setItem(1,new ItemStack(Items.AMETHYST_SHARD));
        stock.setItem(2,new ItemStack(SILICA_PLATE.get()));stock.setItem(3,new ItemStack(COPPER_STRIP.get(),2));
        var original=l.getBlockState(exit);
        var selector=core.offset(EtchingLayouts.FORK).south();
        t.startSequence().thenWaitUntil(()->t.assertValueEqual(boards.countItem(CONTROL_CIRCUIT.get()),2,"first real crystal became two dry boards"))
          .thenExecute(()->{
              t.assertTrue(crystals.isEmpty()&&balance(l,lower)==0&&balance(l,wet)==4000,"no free crystal at the unused outside gate");
              l.setBlockAndUpdate(exit,original.setValue(EtchingPart.Port.FACING,EAST));
              l.setBlockAndUpdate(selector,Blocks.REDSTONE_BLOCK.defaultBlockState());
              VoxelPlant.refresh(l,core);
              stock.setItem(0,new ItemStack(Items.COPPER_NUGGET,9));stock.setItem(1,new ItemStack(Items.AMETHYST_SHARD));
          }).thenExecuteAfter(65,()->{
              t.assertTrue(balance(l,wet)==4000&&crystals.isEmpty()&&stock.countItem(Items.COPPER_NUGGET)==9,
                      "an inward-pointed selected outlet cannot accept or redirect a batch");
              l.setBlockAndUpdate(exit,original);VoxelPlant.refresh(l,core);
          }).thenWaitUntil(()->t.assertValueEqual(crystals.countItem(ETCHED_CRYSTAL.get()),1,"a genuinely etched crystal crossed the outside belt"))
          .thenExecute(()->{
              t.assertTrue(balance(l,wet)==0&&balance(l,lower)==0&&stock.isEmpty()&&crumbs.countItem(Items.COPPER_NUGGET)==2
                      &&boards.countItem(CONTROL_CIRCUIT.get())==2&&l.getBlockEntity(core) instanceof EtchingGallery hall&&hall.water()==0,
                      "12kJ/500mB for two real boards plus one separate etched crystal; none of the same parcel was duplicated");
              System.out.println("ETCH_EXTERNAL_BELT_PASS: switch sends a real crystal onto the outside belt; other batch made two actual boards; 12kJ, 500mB, wrong-way route refused.");
          }).thenSucceed();
    }
}
