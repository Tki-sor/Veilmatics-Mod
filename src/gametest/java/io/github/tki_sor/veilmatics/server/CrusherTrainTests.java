package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static net.minecraft.core.Direction.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class CrusherTrainTests {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","branched_crusher_line");
    @SubscribeEvent static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,CrusherTrainTests::run));}
    @SubscribeEvent static void cases(RegisterGameTestsEvent e){
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
                new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","press_test"),500,0,true)));
    }
    private static Container box(ServerLevel l,BlockPos p){return (Container)l.getBlockEntity(p);}
    private static void barrel(ServerLevel l,BlockPos p){l.setBlockAndUpdate(p,Blocks.BARREL.defaultBlockState());}
    private static void put(ServerLevel l,BlockPos p,Item item,int count){var b=box(l,p);b.setItem(0,new ItemStack(item,count));b.setChanged();}
    private static void roll(ServerLevel l,BlockPos p,Direction face){l.setBlockAndUpdate(p,CRUSHER_ROLL.get().defaultBlockState().setValue(CrusherRollBlock.FACING,face));}
    private static void fit(ServerLevel l,BlockPos p,Direction product,Direction residue,boolean head){
        var s=l.getBlockState(p);var ports=MachinePorts.resolve(l,p,s).with(FEED,UP).with(PRODUCT,product).with(BYPRODUCT,residue);
        if(head)ports=ports.with(POWER,WEST);
        if(!ports.holds(l,p,s)&&!ports.write(l,p,s))throw new IllegalStateException("crusher hatch layout");
    }
    private static void run(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(3,1,3));var a=p.east();var b=a.south();
        l.setBlockAndUpdate(p,ORE_CRUSHER.get().defaultBlockState());
        l.setBlockAndUpdate(p.west(),STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,EAST).setValue(SteamGeneratorBlock.CHARGE,7));
        roll(l,a,WEST);roll(l,b,NORTH);
        fit(l,p,NORTH,SOUTH,true);fit(l,a,NORTH,EAST,false);fit(l,b,EAST,SOUTH,false);
        for(var pos:new BlockPos[]{p.above(),p.north(),p.south(),a.above(),a.north(),a.east(),b.above(),b.east(),b.south()})barrel(l,pos);
        put(l,p.above(),Items.GRAVEL,1);put(l,a.above(),Items.RAW_COPPER,1);put(l,b.above(),Items.RAW_IRON,1);
        var train=CrusherRollBlock.TRAIN.read(l,b);
        t.assertTrue(train.active()&&p.equals(train.owner())&&train.parts().size()==2,"two real roll stands around an elbow");
        int[] credit={0};int initial=EnergyBuffer.storedJ(l,p.west(),l.getBlockState(p.west()));
        t.startSequence().thenWaitUntil(()->t.assertTrue(box(l,a.north()).countItem(CRUSHED_COPPER.get())==1 &&
                box(l,b.east()).countItem(CRUSHED_IRON.get())==1 && box(l,p.north()).countItem(Items.SAND)==1,"three feeds on the same drive"))
            .thenExecute(()->{t.assertValueEqual(box(l,a.east()).countItem(Items.SAND)+box(l,b.south()).countItem(Items.SAND),2,"each real ore has its own tailings");
             t.assertValueEqual(initial-EnergyBuffer.storedJ(l,p.west(),l.getBlockState(p.west())),6000,"2 kJ for each station");
             var headMeter=PowerCircuit.instrument(l,p,l.getBlockState(p));var rollMeter=PowerCircuit.instrument(l,a,l.getBlockState(a));
             t.assertTrue(headMeter.paid()==6000 && headMeter.demand()==6000 && rollMeter.paid()==2000,"head shows all 6 kW, a local roller shows only its 2 kW");
             System.out.println("CRUSHER_METER head="+headMeter+" single="+rollMeter);put(l,b.above(),Items.RAW_IRON,1);})
            .thenWaitUntil(()->{var tank=ProcessBuffer.get(l,b,false);credit[0]=tank.joules();t.assertTrue(credit[0]>0&&credit[0]<2000,"partially paid downstream roll");})
            .thenExecute(()->l.removeBlock(a,false))
            .thenExecuteAfter(40,()->{var tank=ProcessBuffer.get(l,b,false);
             t.assertTrue(!l.getBlockState(p).getValue(OreCrusherBlock.TRAINED) && !l.getBlockState(b).getValue(OreCrusherBlock.TRAINED),"remove physical roll to unform head and orphan");
             t.assertValueEqual(tank.joules(),credit[0],"unpowered shaft keeps its paid work");t.assertTrue(!l.getBlockState(b).getValue(CrusherRollBlock.ACTIVE),"disconnected rollers stop");
             t.assertValueEqual(box(l,b.above()).countItem(Items.RAW_IRON),1,"unpaid ore stays in feed");roll(l,a,WEST);})
            .thenWaitUntil(()->t.assertTrue(box(l,b.east()).countItem(CRUSHED_IRON.get())==2,"reconnecting the elbow resumes without duplicate material"))
            .thenExecute(()->{t.assertValueEqual(initial-EnergyBuffer.storedJ(l,p.west(),l.getBlockState(p.west())),8000,"no charge for the downtime");
             t.assertTrue(l.getBlockState(p).getValue(OreCrusherBlock.TRAINED) && l.getBlockState(b).getValue(OreCrusherBlock.TRAINED),"working L-shaped line uses formed crusher models");
             fit(l,b,EAST,WEST,false);
             l.setBlockAndUpdate(b.west(),BELT.get().defaultBlockState().setValue(TransportBlock.FACING,SOUTH));
             barrel(l,b.west().south());put(l,b.above(),Items.RAW_IRON,1);
             t.assertValueEqual(CrusherRollBlock.TRAIN.read(l,p).parts().size(),2,"adding a fines conveyor is not another roll");})
            .thenWaitUntil(()->t.assertTrue(box(l,b.west().south()).countItem(Items.SAND)==1 && box(l,b.east()).countItem(CRUSHED_IRON.get())==3,"sand re-routed through the west belt and iron through the east hatch"))
            .thenExecute(()->{t.assertValueEqual(box(l,b.south()).countItem(Items.SAND),2,"the old outlet receives nothing after switching");
             l.setBlockAndUpdate(b.west(),Blocks.BARREL.defaultBlockState());var jam=box(l,b.west());
             for(int j=0;j<jam.getContainerSize();j++)jam.setItem(j,new ItemStack(Items.DIRT,64));jam.setChanged();
             put(l,b.above(),Items.COBBLESTONE,1);})
            .thenWaitUntil(()->t.assertTrue(box(l,b.east()).countItem(Items.GRAVEL)==1,"stone does not require a tailings outlet"))
            .thenExecute(()->{t.assertValueEqual(initial-EnergyBuffer.storedJ(l,p.west(),l.getBlockState(p.west())),12000,"six genuine batches charge exactly 12 kJ");
             put(l,b.above(),Items.RAW_COPPER,1);})
            .thenExecuteAfter(30,()->{t.assertValueEqual(box(l,b.above()).countItem(Items.RAW_COPPER),1,"full sand outlet leaves the next copper ore in its feed");
             t.assertValueEqual(box(l,b.east()).countItem(CRUSHED_COPPER.get()),0,"blocked copper creates no dust");
             t.assertValueEqual(initial-EnergyBuffer.storedJ(l,p.west(),l.getBlockState(p.west())),12000,"a blocked new batch draws no power");
             var outlet=box(l,b.west());outlet.setItem(0,ItemStack.EMPTY);outlet.setChanged();})
            .thenWaitUntil(()->t.assertTrue(box(l,b.west()).countItem(Items.SAND)==1 && box(l,b.east()).countItem(CRUSHED_COPPER.get())==1,"opening one sand slot releases exactly one complete copper batch"))
            .thenExecute(()->{t.assertValueEqual(box(l,b.above()).countItem(Items.RAW_COPPER),0,"recovery takes the ore exactly once");
             t.assertValueEqual(initial-EnergyBuffer.storedJ(l,p.west(),l.getBlockState(p.west())),14000,"seven genuine batches including jam recovery draw exactly 14 kJ");
             System.out.println("CRUSHER_TRAIN_PASS head=1 rolls=2 elbow=true rerouted_belt=1 ore_dust=4 stone_gravel=1 blocked_ore=1 recovered=1 work=14000J held="+credit[0]+"J");})
            .thenExecute(()->{
                t.assertTrue(CrusherThroat.meshFits(),"full-rotation tooth tips nest in the opposite shaft's axial gaps");
                l.setBlockAndUpdate(b,l.getBlockState(b).setValue(CrusherRollBlock.PULLED,true));CrusherRollBlock.TRAIN.changed(l,b);
                t.assertTrue(!CrusherRollBlock.TRAIN.read(l,b).active()&&CrusherRollBlock.TRAIN.read(l,a).active(),"one removed shaft shuts off its own station, not the intact elbow");
                t.assertValueEqual(OreCrusherBlock.serviceAt(l,p),b,"the head identifies the specific missing roller station");
                l.setBlockAndUpdate(b,l.getBlockState(b).setValue(CrusherRollBlock.PULLED,false));CrusherRollBlock.TRAIN.changed(l,b);
                l.setBlockAndUpdate(b.east(),Blocks.STONE.defaultBlockState());
                var ports=MachinePorts.resolve(l,b,l.getBlockState(b));var hit=CrusherThroat.obstruction(l,b,ports,PRODUCT);
                t.assertTrue(hit!=null&&hit.pos().equals(b.east()),"blocked lower chute pinpoints the exact interference cell");
                put(l,b.above(),Items.RAW_IRON,1);
            }).thenExecuteAfter(40,()->{
                t.assertValueEqual(initial-EnergyBuffer.storedJ(l,p.west(),l.getBlockState(p.west())),14000,"claimed discharge space blocked: no new work");
                t.assertValueEqual(box(l,b.above()).countItem(Items.RAW_IRON),1,"blocked material remains at intake");
                barrel(l,b.east());var ports=MachinePorts.resolve(l,b,l.getBlockState(b));
                t.assertTrue(CrusherThroat.obstruction(l,b,ports,PRODUCT)==null,"real receiver is not a structural collision");
            }).thenWaitUntil(()->t.assertValueEqual(box(l,b.east()).countItem(CRUSHED_IRON.get()),1,"restoring outlet completes the same batch once"))
            .thenExecute(()->System.out.println("CRUSH_MIN_REAL parallel=true rightRollPulled=true otherStandOnline=true chuteBlockedAtOutlet=true restarted=1 faceOverlapPx="+CrusherThroat.FACE_OVERLAP))
            .thenSucceed();
    }
}
