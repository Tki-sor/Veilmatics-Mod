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
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

@EventBusSubscriber(modid="veilmatics")
public final class EtchCircuitAndResonanceTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","an_etched_crystal_reaches_folded_lunar_optics");
    @SubscribeEvent static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,EtchCircuitAndResonanceTest::run));}
    @SubscribeEvent static void tests(RegisterGameTestsEvent e){
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
            new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),2050,0,true)));
    }
    private static void run(GameTestHelper t){
        var l=t.getLevel();var seed=t.absolutePos(new BlockPos(6,5,6));
        var core=new BlockPos((seed.getX()>>4)*16+9,seed.getY(),(seed.getZ()>>4)*16+8);
        for(int x=-8;x<=6;x++)for(int y=0;y<=8;y++)for(int z=-5;z<=5;z++)
            l.setBlockAndUpdate(core.offset(x,y,z),Blocks.AIR.defaultBlockState());
        EtchingLayouts.exportOrPress().forEach((p,s)->l.setBlockAndUpdate(core.offset(p),s));
        var stock=box(l,core.west(2));var crumbs=box(l,core.offset(2,0,1));var boards=box(l,core.offset(2,0,-3));
        var moon=core.offset(-5,2,-1);var turn=Rotation.CLOCKWISE_90;
        LunariumLayouts.foldedEngraving(false).forEach((p,s)->l.setBlockAndUpdate(moon.offset(p.rotate(turn)),s.rotate(turn)));
        var engraver=moon.offset(LunariumLayouts.ENGRAVE_LOWER.rotate(turn));
        t.assertTrue(engraver.equals(core.offset(-6,2,0)),"actual west-facing material bench");
        var chips=box(l,engraver.west());
        for(int x=0;x>=-5;x--){
            var belt=core.offset(x,2,0);
            l.setBlockAndUpdate(belt.below(),SERVICE_DECK.get().defaultBlockState());
            l.setBlockAndUpdate(belt,BELT.get().defaultBlockState().setValue(TransportBlock.FACING,WEST));
        }
        var wet=supply(t,l,core.south(4),NORTH,8000);
        var lower=supply(t,l,core.offset(3,0,-4),SOUTH,4000);
        var pipeAt=core.offset(-2,0,1);
        l.setBlockAndUpdate(pipeAt,FLUID_PIPE.get().defaultBlockState().setValue(FluidPipeBlock.JOINT,FluidPipeBlock.Joint.ALONG_X));
        var body=VoxelPlant.refresh(l,core);var lantern=VoxelPlant.refresh(l,moon);
        t.assertTrue(body.formed()&&EtchTrackPlan.read(body,EtchingGallery.stations(body)).exports().size()==1,
                "real upper route reaches the outside belt");
        t.assertTrue(lantern.formed()&&ResonantEtchBlock.bind(lantern).getFirst().positions().size()==6,
                "actual separate three-fold light path above the carrier");
        var pipe=l.getCapability(Capabilities.Fluid.BLOCK,pipeAt,WEST);
        t.assertTrue(pipe!=null,"ordinary external rinse pipe");
        try(var tx=Transaction.openRoot()){
            t.assertValueEqual(pipe.insert(0,FluidResource.of(Fluids.WATER),500,tx),500,"two real etching doses");
            tx.commit();
        }
        stock.setItem(0,new ItemStack(Items.COPPER_NUGGET,9));stock.setItem(1,new ItemStack(Items.AMETHYST_SHARD));
        stock.setItem(2,new ItemStack(SILICA_PLATE.get()));stock.setItem(3,new ItemStack(COPPER_STRIP.get(),2));
        long prior=l.getOverworldClockTime();t.setTime(15000);
        var battery=(LunariumStore)l.getBlockEntity(moon);
        t.startSequence().thenWaitUntil(()->t.assertTrue(boards.countItem(CONTROL_CIRCUIT.get())==2&&battery.reserve()==8,
                "real dry output and eight separately collected natural night doses"))
          .thenExecute(()->{
              t.setTime(6500);
              t.assertTrue(chips.isEmpty(),"no pre-etched part or final chip supplied");
              l.setBlockAndUpdate(core.offset(EtchingLayouts.FORK).south(),Blocks.REDSTONE_BLOCK.defaultBlockState());
              var ingress=BeltPortTransfer.at(l,core.offset(-4,2,0),EAST,true);
              t.assertTrue(ingress!=null,"normal plain material goes onto a real installed belt");
              try(var tx=Transaction.openRoot()){
                  t.assertValueEqual(ingress.insert(0,ItemResource.of(MOON_STEEL.get()),1,tx),1,"one finite prepared raw moon steel plate");
                  tx.commit();
              }
              stock.setItem(0,new ItemStack(Items.COPPER_NUGGET,9));stock.setItem(1,new ItemStack(Items.AMETHYST_SHARD));
          }).thenWaitUntil(()->t.assertValueEqual(chips.countItem(ARCANE_CHIP.get()),1,"the same wet bath now feeds the separate lunar workbench"))
          .thenExecute(()->{
              var receiver=(ResonantEtchWork)l.getBlockEntity(engraver);
              t.assertTrue(receiver.etchedInTray()==0&&receiver.steelInTray()==0&&battery.reserve()==6
                    &&boards.countItem(CONTROL_CIRCUIT.get())==2&&crumbs.countItem(Items.COPPER_NUGGET)==2
                    &&stock.isEmpty()&&balance(l,wet)==0&&balance(l,lower)==0
                    &&l.getBlockEntity(core) instanceof EtchingGallery shop&&shop.water()==0,
                    "one chip and two boards, 12kJ+500mB, two night doses, no duplicate intermediate or unfinished raw plate");
              t.setTime(prior);
              System.out.println("ETCH_TECH_TO_MAGIC_PASS: one shaped wet hall routes 2 boards or 1 real lunar chip through six belts and three folded prisms, 12kJ/500mB/2 true lunar doses.");
          }).thenSucceed();
    }
}
