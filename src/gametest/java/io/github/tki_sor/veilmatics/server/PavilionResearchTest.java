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
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class PavilionResearchTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","freeform_pavilion_paid_specimens");
    @SubscribeEvent static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,PavilionResearchTest::study));}
    @SubscribeEvent static void register(RegisterGameTestsEvent e){
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
                new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1800,0,true)));
    }
    private static BlockPos power(GameTestHelper t,ServerLevel l,BlockPos load,Direction outward){
        var wire=load.relative(outward);var cell=load.relative(outward,2);
        l.setBlockAndUpdate(wire,POWER_CABLE.get().defaultBlockState());
        l.setBlockAndUpdate(cell,POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,outward.getOpposite()));
        t.assertTrue(EnergyBuffer.storeJ(l,cell,l.getBlockState(cell),12000),"real bounded electrical supply");
        return cell;
    }
    private static int drawn(ServerLevel l,BlockPos cell){return 12000-EnergyBuffer.storedJ(l,cell,l.getBlockState(cell));}
    private static void study(GameTestHelper t){
        var l=t.getLevel();var hint=t.absolutePos(new BlockPos(8,7,8));
        var core=new BlockPos((hint.getX()>>4)*16+6,hint.getY(),(hint.getZ()>>4)*16+6);
        for(int x=-2;x<=6;++x)for(int y=0;y<=5;++y)for(int z=-3;z<=5;++z)
            l.setBlockAndUpdate(core.offset(x,y,z),Blocks.AIR.defaultBlockState());
        PavilionLayouts.cells(false).forEach((p,s)->l.setBlockAndUpdate(core.offset(p),s));
        var low=core.offset(2,1,0);var high=core.offset(4,3,3);var breakAt=core.offset(1,3,2);
        var stockPos=core.west();l.setBlockAndUpdate(stockPos,Blocks.BARREL.defaultBlockState());
        var stock=(Container)l.getBlockEntity(stockPos);
        var rails=power(t,l,core,NORTH);var lower=power(t,l,low,EAST);
        VoxelPlant.refresh(l,core);
        var layer=VoxelPlant.read(l,core);
        t.assertTrue(layer.formed()&&layer.bounds().x()==3&&layer.bounds().y()==3&&layer.bounds().z()==3,
                "seven occupied cells form a working open 3 by 3 by 3 hall; "+layer.phase()+" "+layer.bounds());
        var ledger=ResearchLedger.get(l);
        t.assertTrue(ledger.select(ledger.snapshot(l).revision(),ResearchNetwork.Action.PLAN,"handling"),
                "work on the ordinary early project using the ordinary shared research ledger");
        stock.setItem(0,new ItemStack(IRON_PLATE.get()));
        var bus=(PavilionSupply)l.getBlockEntity(core);
        int[] railBefore={-1};
        var pause=low.relative(SOUTH);
        t.startSequence()
            .thenWaitUntil(()->t.assertValueEqual(ledger.requested(IRON_PLATE.get()),1,"first paid plate reached the actual lower bay"))
            .thenExecute(()->{
                t.assertValueEqual(drawn(l,rails),240,"three physical edges cost 240 J");
                t.assertValueEqual(drawn(l,lower),4000,"one bench processes one actual plate for normal price");
                t.assertTrue(stock.getItem(0).isEmpty(),"first specimen really left stock");
                PavilionLayouts.cells(true).forEach((p,s)->{if(!l.getBlockState(core.offset(p)).is(s.getBlock()))l.setBlockAndUpdate(core.offset(p),s);});
                l.setBlockAndUpdate(pause,Blocks.REDSTONE_BLOCK.defaultBlockState());
                VoxelPlant.refresh(l,core);
                var expanded=VoxelPlant.read(l,core);
                t.assertTrue(expanded.formed()&&expanded.bounds().x()==5&&expanded.bounds().y()==5&&expanded.bounds().z()==5
                        &&l.getBlockState(core.offset(3,2,2)).isAir(),"expansion uses an actual 5 cube envelope with a central open walkway");
                t.assertValueEqual(bus.bays(expanded).size(),2,"the top bench must connect through the actual vertical sample rail");
                power(t,l,high,EAST);
                stock.setItem(0,new ItemStack(IRON_PLATE.get()));
            })
            .thenWaitUntil(()->t.assertTrue(!bus.parcel().isEmpty()&&bus.nextPosition()!=null,"observe real cargo before interrupting route"))
            .thenExecute(()->{
                l.setBlockAndUpdate(breakAt,PLANT_FRAME.get().defaultBlockState());
                railBefore[0]=drawn(l,rails);
            })
            .thenExecuteAfter(45,()->{
                t.assertValueEqual(drawn(l,rails),railBefore[0],"no extra transport bill for the disconnected line");
                t.assertTrue(stock.getItem(0).isEmpty()&&bus.parcel().is(IRON_PLATE.get()),"one specimen still aboard, not duplicated into stock");
                t.assertValueEqual(ledger.requested(IRON_PLATE.get()),1,"no sample was credited through the missing rail");
                l.setBlockAndUpdate(breakAt,ANALYSIS_BUS.get().defaultBlockState());VoxelPlant.refresh(l,core);
            })
            .thenWaitUntil(()->t.assertValueEqual(ledger.requested(IRON_PLATE.get()),0,"restored upper route really completes the second plate"))
            .thenExecute(()->{
                t.assertValueEqual(drawn(l,rails),1040,"one 3-edge and one 10-edge ride without paying for the held interval");
                t.assertValueEqual(drawn(l,high.east(2)),4000,"upper analyst bought its own 4kJ");
                l.setBlockAndUpdate(pause,Blocks.AIR.defaultBlockState());
                stock.setItem(0,new ItemStack(SHAFT.get(),2));
            })
            .thenWaitUntil(()->t.assertTrue(ResearchLedger.has(l,"handling"),"two further real specimens unlock the selected science"))
            .thenExecute(()->{
                t.assertValueEqual(drawn(l,rails),2080,"both extra actual trips pay the appropriate rail distances");
                t.assertValueEqual(drawn(l,lower),8000,"two real samples analyzed by the lower bench");
                t.assertValueEqual(drawn(l,high.east(2)),8000,"two real samples analyzed by the upper bench");
                t.assertTrue(bus.parcel().isEmpty()&&stock.getItem(0).isEmpty(),"no unspent specimen or ghost cart");
                System.out.println("PAVILION_STUDY_PASS 3^3 to open 5^3; two isolated supply spurs, 4 real samples, 16kJ analysis and 2080J physical travel.");
            }).thenSucceed();
    }
}
