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
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/// Two independently shaped machines exchange four real newly laminated
/// circuit boards through a short belt, not through spawned lab inventory.
@EventBusSubscriber(modid="veilmatics")
public final class EtchingScienceCompound {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","factory_boards_reach_actual_research");
    @SubscribeEvent static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,EtchingScienceCompound::flow));}
    @SubscribeEvent static void register(RegisterGameTestsEvent e){
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
                new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),2600,0,true)));
    }
    private static Container barrel(ServerLevel l,BlockPos p){
        l.setBlockAndUpdate(p,Blocks.BARREL.defaultBlockState());
        return (Container)l.getBlockEntity(p);
    }
    private static void belt(ServerLevel l,BlockPos p,Direction forward){
        l.setBlockAndUpdate(p.below(),Blocks.STONE.defaultBlockState());
        l.setBlockAndUpdate(p,BELT.get().defaultBlockState().setValue(TransportBlock.FACING,forward));
    }
    private static BlockPos battery(GameTestHelper t,ServerLevel l,BlockPos pos,Direction face,int amount){
        l.setBlockAndUpdate(pos.relative(face),POWER_CABLE.get().defaultBlockState());
        l.setBlockAndUpdate(pos,POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,face));
        t.assertTrue(EnergyBuffer.storeJ(l,pos,l.getBlockState(pos),amount),"finite explicitly supplied test power at "+pos+" ("+amount+" J)");
        return pos;
    }
    private static int balance(ServerLevel l,BlockPos b){return EnergyBuffer.storedJ(l,b,l.getBlockState(b));}
    private static BlockPos terminal(BlockPos core,BlockPos relative){return core.offset(relative.rotate(Rotation.COUNTERCLOCKWISE_90));}
    private static void flow(GameTestHelper t){
        var l=t.getLevel();var hint=t.absolutePos(new BlockPos(8,6,8));
        var etch=new BlockPos((hint.getX()>>4)*16+6,hint.getY(),(hint.getZ()>>4)*16+10);
        for(int x=-3;x<=8;++x)for(int y=0;y<=5;++y)for(int z=-9;z<=5;++z)
            l.setBlockAndUpdate(etch.offset(x,y,z),Blocks.AIR.defaultBlockState());
        EtchingLayouts.lamination().forEach((p,s)->l.setBlockAndUpdate(etch.offset(p),s));
        var lab=etch.offset(2,0,-5);
        PavilionLayouts.cells(true).forEach((p,s)->l.setBlockAndUpdate(terminal(lab,p),s.rotate(Rotation.COUNTERCLOCKWISE_90)));
        var lower=terminal(lab,new BlockPos(2,1,0));var upper=terminal(lab,new BlockPos(4,3,3));
        var etchSupply=battery(t,l,etch.south(4),NORTH,12000);
        var pressSupply=battery(t,l,etch.offset(3,0,-4),SOUTH,12000);
        var railSupply=battery(t,l,lab.west(2),EAST,16000);
        var lowerSupply=battery(t,l,lower.east(2),WEST,32000);
        var upperSupply=battery(t,l,upper.east(2),WEST,32000);
        var metal=barrel(l,etch.offset(2,0,1));
        var goods=barrel(l,etch.west(2));
        goods.setItem(0,new ItemStack(Items.COPPER_NUGGET,18));
        goods.setItem(1,new ItemStack(Items.AMETHYST_SHARD,2));
        goods.setItem(2,new ItemStack(SILICA_PLATE.get(),2));
        goods.setItem(3,new ItemStack(COPPER_STRIP.get(),4));
        belt(l,etch.east(2),EAST);
        belt(l,etch.offset(2,0,-3),NORTH);
        var last=etch.offset(2,0,-4);
        belt(l,last,EAST);
        t.assertTrue(VoxelPlant.refresh(l,etch).formed()&&VoxelPlant.refresh(l,lab).formed(),"both independent loose-shape machines are formed");
        var intake=etch.offset(-2,0,1);
        l.setBlockAndUpdate(intake,FLUID_PIPE.get().defaultBlockState().setValue(FluidPipeBlock.JOINT,FluidPipeBlock.Joint.ALONG_X));
        var pipe=l.getCapability(Capabilities.Fluid.BLOCK,intake,WEST);
        t.assertTrue(pipe!=null,"water enters through the real external line");
        try(var tx=Transaction.openRoot()){
            t.assertValueEqual(pipe.insert(0,FluidResource.of(Fluids.WATER),500,tx),500,"finite cold stock for both actual wet batches");
            tx.commit();
        }
        var ledger=ResearchLedger.get(l);
        t.assertTrue(ledger.select(ledger.snapshot(l).revision(),ResearchNetwork.Action.PLAN,"sample_routing"),"valid game research chain");
        int prior=0;while(!ledger.tech().id().equals("sample_routing")&&prior++<1600){
            var prerequisite=ledger.request();
            t.assertTrue(prerequisite!=null&&ledger.complete(l,prerequisite),"restore a previously researched prerequisite for the fixture");
        }
        t.assertTrue(ledger.tech().id().equals("sample_routing"),"only the targeted breakthrough is unsettled");
        var first=(AnalyzerEntity)l.getBlockEntity(lower);var second=(AnalyzerEntity)l.getBlockEntity(upper);
        // Real non-electronic specimens are on both desks before the line
        // starts. No control circuit exists until the etching line produces it.
        for(int i=0;i<4;++i){
            t.assertTrue(first.receive(l,new ItemStack(IRON_PLATE.get()),true),"actual rolled plate in the lower tray");
            t.assertTrue(second.receive(l,new ItemStack(IRON_PLATE.get()),true),"actual rolled plate in the upper tray");
        }
        for(int i=0;i<2;++i){
            t.assertTrue(first.receive(l,new ItemStack(POWER_CABLE_ITEM.get()),true),"actual standard cable in the lower tray");
            t.assertTrue(second.receive(l,new ItemStack(POWER_CABLE_ITEM.get()),true),"actual standard cable in the upper tray");
        }
        var machine=(EtchingGallery)l.getBlockEntity(etch);
        var trolley=(PavilionSupply)l.getBlockEntity(lab);
        t.assertValueEqual(ledger.requested(CONTROL_CIRCUIT.get()),4,"four electronic proofs initially absent");
        t.startSequence().thenWaitUntil(()->t.assertTrue(l.getBlockEntity(last) instanceof TransportBlockEntity b&&!b.cargo().isEmpty(),
                        "a real newly sealed board waits on the deliberately misaligned last belt"))
            .thenExecute(()->{
                t.assertValueEqual(balance(l,railSupply),16000,"misaligned cargo cannot enter the lab or cost a transport stroke");
                t.assertValueEqual(ledger.requested(CONTROL_CIRCUIT.get()),4,"no board credit crosses the misaligned belt");
                var s=l.getBlockState(last);
                l.setBlockAndUpdate(last,s.setValue(TransportBlock.FACING,NORTH));
            })
            .thenWaitUntil(()->t.assertTrue(ResearchLedger.has(l,"sample_routing"),"four actual boards and twelve other actual specimens finish the project"))
            .thenExecute(()->{
                t.assertValueEqual(balance(l,etchSupply),4000,"two wet heats paid 8kJ");
                t.assertValueEqual(balance(l,pressSupply),4000,"two actual dry heats paid 8kJ");
                t.assertValueEqual(machine.water(),0,"exact two wet charges, no free water");
                t.assertValueEqual(metal.countItem(Items.COPPER_NUGGET),2,"separate real coproduct receipt");
                t.assertTrue(goods.isEmpty()&&trolley.parcel().isEmpty(),"no duplicated supply or board in transit");
                t.assertValueEqual(balance(l,lowerSupply)+balance(l,upperSupply),0,"real research paid 64kJ between both bays");
                t.assertValueEqual(balance(l,railSupply),16000-2080,"two three-edge and two ten-edge carries paid individually");
                System.out.println("FACTORY_RESEARCH_PASS two wet batches 8kJ/500mB, two dry batches 8kJ, four control boards through actual belts and upper/lower physical lab spurs; 64kJ research + 2080J real cargo.");
            }).thenSucceed();
    }
}
