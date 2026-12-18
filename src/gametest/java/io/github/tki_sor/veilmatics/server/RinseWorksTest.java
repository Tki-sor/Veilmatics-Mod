package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import java.util.*;
import net.minecraft.world.item.*;
import net.minecraft.world.Container;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

@EventBusSubscriber(modid="veilmatics")
public final class RinseWorksTest {
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","polished_waterworks");
    @SubscribeEvent public static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,RinseWorksTest::works));}
    @SubscribeEvent public static void cases(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
            new TestData<>(e.registerEnvironment(ID),Level.OVERWORLD,Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),950,0,true,Rotation.NONE,false,1,1,true,2)));}
    static void set(ServerLevel l,BlockPos p,BlockState s){l.setBlock(p,s,Block.UPDATE_ALL);}
    static void crate(ServerLevel l,BlockPos p){set(l,p,Blocks.BARREL.defaultBlockState());}
    static void give(ServerLevel l,BlockPos p,Item item,int n){var c=(Container)l.getBlockEntity(p);c.setItem(0,new ItemStack(item,n));c.setChanged();}
    static int count(ServerLevel l,BlockPos p,Item i){return ((Container)l.getBlockEntity(p)).countItem(i);}
    static void charge(ServerLevel l,BlockPos p,int j){if(!EnergyBuffer.storeJ(l,p,l.getBlockState(p),j))throw new AssertionError("battery rejected "+j+" at "+p);}
    static int left(ServerLevel l,BlockPos p){return EnergyBuffer.storedJ(l,p,l.getBlockState(p));}
    record Yard(BlockPos p,BlockPos bank,BlockPos coal,BlockPos drums,int raw,int price){
        WaterworksEntity tank(ServerLevel l){return (WaterworksEntity)l.getBlockEntity(p);}
        String info(ServerLevel l){return "raw="+tank(l).volume()+" clean="+tank(l).pureWater()+" bank="+left(l,bank)+" carbon="+tank(l).charcoalLife()+" "+tank(l).polishInfo().getString();}
    }
    static int fill(ServerLevel l,BlockPos p,int amount){
        var cap=l.getCapability(Capabilities.Fluid.BLOCK,p,SOUTH);
        if(cap==null)return 0;
        try(var tx=Transaction.openRoot()){int n=cap.insert(0,FluidResource.of(Fluids.WATER),amount,tx);tx.commit();return n;}
    }
    static Yard build(ServerLevel l,BlockPos p,boolean rich){
        var f=p.west();var c=f.north();var c2=c.north();var head=rich?p.north(2):c.north();var mouth=rich?NORTH:EAST;
        var active=rich?c2:c;var bank=active.west(2);var bedBox=f.west();var drums=head.relative(mouth);var port=p.south();
        set(l,p,WATERWORKS_CORE.get().defaultBlockState());set(l,p.east(),VESSEL_CHAMBER.get().defaultBlockState());
        set(l,port,VESSEL_PORT.get().defaultBlockState().setValue(WaterworksBlock.Port.FACING,SOUTH));
        set(l,f,CARBON_FILTER.get().defaultBlockState().setValue(RinsePart.Mouth.FACING,WEST));
        set(l,c,ION_COLUMN.get().defaultBlockState());if(rich)set(l,c2,ION_COLUMN.get().defaultBlockState());
        set(l,head,RINSE_HEAD.get().defaultBlockState().setValue(RinsePart.Mouth.FACING,mouth));
        crate(l,bedBox);crate(l,drums);set(l,bank,POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,EAST));
        set(l,active.west(),POWER_CABLE.get().defaultBlockState());VoxelPlant.refresh(l,p);
        return new Yard(p,bank,bedBox,drums,rich?4500:5000,rich?20000:16000);
    }
    static void plate(ServerLevel l,BlockPos q){
        var st=PLATING_BATH.get().defaultBlockState();set(l,q,st);MachinePorts.resolve(l,q,st).with(MachinePorts.Role.FEED,NORTH).with(MachinePorts.Role.REAGENT,WEST).with(MachinePorts.Role.PRODUCT,EAST).write(l,q,st);
        set(l,q.south(),RINSE_HEAD.get().defaultBlockState().setValue(RinsePart.Mouth.FACING,SOUTH));
        for(var a:List.of(q.north(),q.west(),q.east()))crate(l,a);
        set(l,q.below().west(),POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,EAST));
        set(l,q.below(),POWER_CABLE.get().defaultBlockState());give(l,q.north(),SILICA_PLATE.get(),4);give(l,q.west(),Items.COPPER_NUGGET,8);charge(l,q.below().west(),32000);
    }
    static void works(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(6,14,5));var q=p.east(20);
        var forced=new ArrayList<net.minecraft.world.level.ChunkPos>();
        for(int x=(p.getX()-8)>>4;x<=(q.getX()+8)>>4;x++)for(int z=(p.getZ()-10)>>4;z<=(p.getZ()+6)>>4;z++){
            if(l.setChunkForced(x,z,true))forced.add(new net.minecraft.world.level.ChunkPos(x,z));l.getChunk(x,z);}
        var a=build(l,p,false);var b=build(l,q,true);var bath=q.north(5);
        for(var y:List.of(a,b)){
            t.assertValueEqual(fill(l,y.p.south(),y.raw),y.raw,"real raw water inlet accepts the finite batch");
            charge(l,y.bank,y.price);
        }
        t.startSequence().thenExecuteAfter(20,()->{
            for(var y:List.of(a,b)){
                t.assertValueEqual(y.tank(l).volume(),y.raw,"no charcoal: no raw water withdrawn");t.assertValueEqual(left(l,y.bank),y.price,"no charcoal: no power");
                give(l,y.coal,Items.CHARCOAL,1);}
        }).thenExecuteAfter(128,()->{
            for(var y:List.of(a,b)){
                t.assertValueEqual(y.tank(l).pureWater(),2000,"one finite charge makes half a drum: "+y.info(l));
                t.assertValueEqual(left(l,y.bank),0,"bank physically exhausted");charge(l,y.bank,y.price);}
        }).thenExecuteAfter(145,()->{
            for(var y:List.of(a,b)){t.assertValueEqual(y.tank(l).pureWater(),4000,"sealed product held for a real empty drum: "+y.info(l));
                t.assertValueEqual(y.tank(l).volume(),0,"one or two actual columns change the raw-water bill");t.assertValueEqual(y.tank(l).charcoalLife(),0,"one charcoal exhausted");t.assertValueEqual(left(l,y.bank),0,"no unpaid separator work");
                give(l,y.drums,EMPTY_CANISTER.get(),1);}
        }).thenExecuteAfter(16,()->{
            for(var y:List.of(a,b)){t.assertValueEqual(count(l,y.drums,RINSE_CANISTER.get()),1,"only actual clean drum returned");t.assertValueEqual(y.tank(l).pureWater(),0,"product removed from station");}
            t.assertValueEqual(bath.south(2),b.drums,"one shared real warehouse, no transferred inventory in fixture");
            plate(l,bath);
        }).thenExecuteAfter(365,()->{
            var tank=ProcessBuffer.get(l,bath,false);
            System.out.println("RINSE_ACTUAL a="+a.info(l)+" b="+b.info(l)+" chips="+count(l,bath.east(),ETCHED_CRYSTAL.get())+" cleanBath="+tank.cleanRinse+" bathJ="+left(l,bath.below().west())+" copper="+count(l,bath.west(),Items.COPPER_NUGGET));
            t.assertValueEqual(count(l,bath.east(),ETCHED_CRYSTAL.get()),4,"four real etched wafers");
            t.assertValueEqual(count(l,bath.west(),Items.COPPER_NUGGET),0,"two nuggets per finished wafer");t.assertValueEqual(count(l,bath.north(),SILICA_PLATE.get()),0,"four real substrates");
            t.assertValueEqual(tank.waterMb(),0,"no raw water was secretly substituted");t.assertValueEqual(tank.cleanRinse,3000,"one quarter bucket per plate; rest stays in bath");t.assertValueEqual(left(l,bath.below().west()),0,"4 dips spent 32 kJ");
            t.assertValueEqual(count(l,b.drums,EMPTY_CANISTER.get()),1,"empty drum returned once");t.assertValueEqual(count(l,b.drums,RINSE_CANISTER.get()),0,"no cloned drum");
            System.out.println("POLISHED_WATER_PASS single=5000mB/32000J double=4500mB/40000J clean=4000mB each charcoal=1 each wafers=4 copper=8 returnedEmpty=1 retainedClean=3000mB");
            for(var f:forced)l.setChunkForced(f.x(),f.z(),false);
        }).thenSucceed();
    }
}
