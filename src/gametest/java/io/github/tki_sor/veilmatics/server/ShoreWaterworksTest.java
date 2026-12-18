package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.RinseWorksTest.*;
import static net.minecraft.core.Direction.*;

import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class ShoreWaterworksTest {
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","shore_waterworks");
    @SubscribeEvent public static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,ShoreWaterworksTest::run));}
    @SubscribeEvent public static void cases(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
            new TestData<>(e.registerEnvironment(ID),Level.OVERWORLD,Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1000,0,true,Rotation.NONE,false,1,1,true,2)));}
    static void run(GameTestHelper t){
        var l=t.getLevel();
        if(!(l.getChunkSource().getGenerator() instanceof IndustrialGenerator)){
            var a=t.absolutePos(new BlockPos(5,8,5));var yard=build(l,a,false);var grate=a.south().west();
            set(l,grate,SHORE_INTAKE.get().defaultBlockState().setValue(ShoreIntake.FACING,DOWN));
            set(l,grate.below(),Blocks.STONE.defaultBlockState());VoxelPlant.refresh(l,a);
            t.assertTrue(ShoreIntake.surface(l,grate,l.getBlockState(grate))==null,"a screen buried in stone cannot draw");
            t.assertValueEqual(yard.tank(l).volume(),0,"a dry intake cannot seed a tank");
            t.succeed();return;
        }
        var site=InlandLakeTest.locate(l);var p=new BlockPos(site.x(),site.level()+1,site.z());
        var g1=p.south().west();var g2=g1.south();var m1=p.east(2);var m2=m1.south();
        var b1=m1.east(2);var b2=m2.east(2);var forced=new ArrayList<ChunkPos>();
        for(int x=(p.getX()-8)>>4;x<=(p.getX()+8)>>4;x++)for(int z=(p.getZ()-8)>>4;z<=(p.getZ()+8)>>4;z++){
            if(l.setChunkForced(x,z,true))forced.add(new ChunkPos(x,z));l.getChunk(x,z);}
        for(var g:new BlockPos[]{g1,g2})t.assertTrue(l.getBlockState(g.below()).is(Blocks.WATER),"both grates use originally generated lake water");
        var a=build(l,p,false);var grate=SHORE_INTAKE.get().defaultBlockState().setValue(ShoreIntake.FACING,DOWN);
        var bank=POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,WEST);
        set(l,g1,grate);set(l,m1,VESSEL_IMPELLER.get().defaultBlockState());set(l,b1,bank);set(l,m1.east(),POWER_CABLE.get().defaultBlockState());
        VoxelPlant.refresh(l,p);
        int[] start={0},paid={0},retained={0},stopped={0},pair={0};long[] at={0};LakeOutline.Pool[] pool={null};
        t.startSequence().thenWaitUntil(()->{
            t.assertTrue(PowerCableBlock.activePosition(l,b1),"real shore loads");
            var view=InlandLakes.lookup(l,g1.below());t.assertTrue(view.pool()!=null,"original shore is sounded");
            start[0]=RiverReach.available(l,g1.below());pool[0]=view.pool();at[0]=l.getGameTime();
            t.assertValueEqual(a.tank(l).volume(),0,"the water-filled landscape alone cannot turn the intake");
        }).thenExecute(()->{System.out.println("SHORE_STAGE native water="+start[0]+"; empty body="+a.tank(l).volume());charge(l,b1,1000);}).thenWaitUntil(()->{
            t.assertValueEqual(a.tank(l).volume(),250,"one installed motor can draw one real quarter-bucket with 1 kJ");
            t.assertValueEqual(left(l,b1),0,"first motor is out of energy");
        }).thenExecute(()->{
            System.out.println("SHORE_STAGE first=250mB firstPump=1000J");
            set(l,g2,grate);set(l,m2,VESSEL_IMPELLER.get().defaultBlockState());set(l,b2,bank);set(l,m2.east(),POWER_CABLE.get().defaultBlockState());VoxelPlant.refresh(l,p);
            charge(l,b1,16000);charge(l,b2,16000);
        }).thenWaitUntil(()->{
            int f=a.tank(l).shoreFlow(l,g1)+a.tank(l).shoreFlow(l,g2);
            t.assertValueEqual(f,500,"two grates and actual motors on the same lake each delivered one stroke");pair[0]=f;
        }).thenExecute(()->{
            System.out.println("SHORE_STAGE twoIntakes="+pair[0]+"mB/stroke");
            give(l,a.coal(),Items.CHARCOAL,1);give(l,a.drums(),EMPTY_CANISTER.get(),1);charge(l,a.bank(),32000);
        }).thenWaitUntil(()->{
            t.assertValueEqual(count(l,a.drums(),RINSE_CANISTER.get()),1,"one sealed drum made only from already drawn lake water");
            set(l,g1.above(),Blocks.REDSTONE_BLOCK.defaultBlockState());set(l,g2.above(),Blocks.REDSTONE_BLOCK.defaultBlockState());
            retained[0]=a.tank(l).volume();stopped[0]=left(l,b1)+left(l,b2);
        }).thenExecuteAfter(25,()->{
            t.assertValueEqual(a.tank(l).volume(),retained[0],"closed screens stop both physical inflows");
            t.assertValueEqual(left(l,b1)+left(l,b2),stopped[0],"closed screens spend no extra pump energy");paid[0]=33000-stopped[0];
            t.assertValueEqual(left(l,a.bank()),0,"clean drum paid 32 kJ");
            t.assertTrue(a.tank(l).pureWater()==0&&a.tank(l).charcoalLife()==0&&count(l,a.coal(),Items.CHARCOAL)==0,"all carbon used; sealed four-bucket product no longer in processing head");
            int end=RiverReach.available(l,g2.below()),feed=retained[0]+5000,net=start[0]-end;
            int maxSeep=(int)(1+(l.getGameTime()-at[0])/20)*pool[0].seepage();t.assertTrue(net>0&&net<=feed&&feed-net<=maxSeep,"both grates share one native finite lake: raw="+feed+" net="+net+" max spring="+maxSeep);
            System.out.println("SHORE_WATERWORKS_PASS lake="+start[0]+"mB sourceDebitedNet="+net+"mB rawDelivered="+feed+"mB residualRaw="+retained[0]+"mB pairStroke="+pair[0]+"mB liftWork="+paid[0]+"J filterWork=32000J charcoal=1 product=4000mB closedDraw=0");
            for(var c:forced)l.setChunkForced(c.x(),c.z(),false);
        }).thenSucceed();
    }
}
