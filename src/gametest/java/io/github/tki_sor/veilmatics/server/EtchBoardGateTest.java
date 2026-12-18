package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.EtchDiverterTest.*;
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
import net.minecraft.world.level.block.entity.BlockEntity;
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
public final class EtchBoardGateTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","etching_local_board_outputs");
    @SubscribeEvent static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,EtchBoardGateTest::run));}
    @SubscribeEvent static void tests(RegisterGameTestsEvent e){
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
            new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1800,0,true)));
    }
    private static void belt(ServerLevel l,BlockPos p,Direction out){
        l.setBlockAndUpdate(p.below(),SERVICE_DECK.get().defaultBlockState());
        l.setBlockAndUpdate(p,BELT.get().defaultBlockState().setValue(TransportBlock.FACING,out));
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
        EtchingLayouts.isolatedBoardGates().forEach((p,s)->l.setBlockAndUpdate(core.offset(p),s));
        var stock=box(l,core.west(2));var crumbs=box(l,core.offset(2,0,1));
        var lowerGate=core.offset(EtchingLayouts.LOWER_BOARD_GATE);var upperGate=core.offset(EtchingLayouts.UPPER_BOARD_GATE);
        belt(l,lowerGate.east(),EAST);belt(l,upperGate.west(),WEST);
        var lowerBin=box(l,lowerGate.east(2));var upperBin=box(l,upperGate.west(2));
        for(int i=0;i<upperBin.getContainerSize();i++)upperBin.setItem(i,new ItemStack(Items.COBBLESTONE,64));
        var placeholder=BeltPortTransfer.at(l,upperGate.west(),EAST,true);
        t.assertTrue(placeholder!=null,"real upper conveyor points away from its dedicated mouth");
        try(var tx=Transaction.openRoot()){
            t.assertValueEqual(placeholder.insert(0,ItemResource.of(Items.COBBLESTONE),1,tx),1,"real obstructing cargo");
            tx.commit();
        }
        var wet=supply(t,l,core.south(4),NORTH,8000);
        var lower=supply(t,l,core.offset(3,0,-4),SOUTH,4000);
        var upper=supply(t,l,core.offset(2,4,0),WEST,4000);
        var pipeAt=core.offset(-2,0,1);
        l.setBlockAndUpdate(pipeAt,FLUID_PIPE.get().defaultBlockState().setValue(FluidPipeBlock.JOINT,FluidPipeBlock.Joint.ALONG_X));
        var body=VoxelPlant.refresh(l,core);
        t.assertTrue(body.formed()&&EtchingGallery.ownsBoardGate(body,lowerGate)&&EtchingGallery.ownsBoardGate(body,upperGate),"two exclusive actual machine mouths");
        var pipe=l.getCapability(Capabilities.Fluid.BLOCK,pipeAt,WEST);
        t.assertTrue(pipe!=null,"real rinsing supply");
        try(var tx=Transaction.openRoot()){
            t.assertValueEqual(pipe.insert(0,FluidResource.of(Fluids.WATER),500,tx),500,"two real rinses");
            tx.commit();
        }
        var upperSpool=(EtchBoardSpool)l.getBlockEntity(upperGate);
        t.assertTrue(upperSpool!=null,"the placed dedicated outlet has real saved stock");
        feed(stock);
        t.startSequence().thenWaitUntil(()->t.assertValueEqual(lowerBin.countItem(CONTROL_CIRCUIT.get()),2,"only the lower belt delivered the first two boards"))
          .thenExecute(()->{
              l.setBlockAndUpdate(core.offset(EtchingLayouts.FORK).south(),Blocks.REDSTONE_BLOCK.defaultBlockState());
              feed(stock);
          }).thenExecuteAfter(125,()->{
              t.assertTrue(balance(l,upper)==4000&&lowerBin.countItem(CONTROL_CIRCUIT.get())==2
                      &&upperSpool.getAmountAsLong(0)==0&&balance(l,wet)==0,
                      "upper full conveyor cannot draw the dry payment or send paid raw material to the lower gate");
              upperBin.clearContent();
          }).thenWaitUntil(()->t.assertValueEqual(upperSpool.getAmountAsLong(0),2L,"upper tray keeps both paid boards while the belt is one-wide"))
          .thenExecute(()->{
              var saved=upperSpool.saveWithFullMetadata(l.registryAccess());
              var reloaded=(EtchBoardSpool)BlockEntity.loadStatic(upperGate,l.getBlockState(upperGate),saved,l.registryAccess());
              t.assertTrue(reloaded!=null&&reloaded.getAmountAsLong(0)==2,"the actual two-board custody survives a serialization boundary");
          }).thenWaitUntil(()->t.assertValueEqual(upperBin.countItem(CONTROL_CIRCUIT.get()),2,"the exact saved upper gate's two boards actually reached its own bin"))
          .thenExecute(()->{
              t.assertTrue(lowerBin.countItem(CONTROL_CIRCUIT.get())==2&&upperBin.countItem(Items.COBBLESTONE)==1
                      &&upperSpool.getAmountAsLong(0)==0&&stock.isEmpty()&&crumbs.countItem(Items.COPPER_NUGGET)==2
                      &&balance(l,lower)==0&&balance(l,upper)==0,"no rerouting, duplicated charge or phantom delivery");
              System.out.println("ETCH_OWNED_BOARD_GATES_PASS: two separate actual belts and physical trays, 4 real boards, 16kJ/500mB; clogged upper lane doesn't pay or reuse the lower outlet.");
          }).thenSucceed();
    }
}
