package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/// Put a single irregular works across a real iron/copper geology boundary.
/// The fixture supplies measured battery charges and books the old rich reserves
/// to stockpiles. No liquor, paid growth or crystals are injected.
@EventBusSubscriber(modid="veilmatics")
public final class BrineWorksTest {
    static final Identifier TEST=Identifier.fromNamespaceAndPath("veilmatics","twin_seam_crystallizer");
    @SubscribeEvent public static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(TEST,BrineWorksTest::run));}
    @SubscribeEvent public static void register(RegisterGameTestsEvent e){
        e.registerTest(TEST,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,TEST),
            new TestData<>(e.registerEnvironment(TEST),Level.OVERWORLD,Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1600,0,true,Rotation.NONE,false,1,1,true,2)));
    }
    static BlockPos between(ServerLevel l,BlockPos anchor){
        int cx=Math.floorDiv(anchor.getX(),64),cz=Math.floorDiv(anchor.getZ(),64);
        for(int r=0;r<=16;r++) for(int dx=-r;dx<=r;dx++) for(int dz=-r;dz<=r;dz++){
            if(Math.max(Math.abs(dx),Math.abs(dz))!=r)continue;
            var p=new BlockPos((cx+dx)*64-2,180,(cz+dz)*64+23);
            var a=DeepLodes.at(l.getSeed(),p.getX()-1,p.getZ()+1).material();var b=DeepLodes.at(l.getSeed(),p.getX()+5,p.getZ()+1).material();
            if(a!=DeepLodes.Material.NONE && b!=DeepLodes.Material.NONE && a!=b)return p;
        }throw new IllegalStateException("No surveyed border between the two ores");
    }
    static void state(ServerLevel l,BlockPos p,net.minecraft.world.level.block.state.BlockState s){l.setBlockAndUpdate(p,s);}
    static void set(ServerLevel l,BlockPos p,Block b){state(l,p,b.defaultBlockState());}
    static void box(ServerLevel l,BlockPos site){set(l,site,Blocks.BARREL);}
    static Container bin(ServerLevel l,BlockPos site){return (Container)l.getBlockEntity(site);}
    static void port(ServerLevel l,BlockPos p,Direction dir,int mode){state(l,p,BRINE_HEADER.get().defaultBlockState().setValue(BrineWorksBlock.Port.FACING,dir).setValue(BrineWorksBlock.Port.MODE,mode));}
    static BlockPos rack(BlockPos p,int k){return p.offset(2*k-1,1,0);}
    static BlockPos tank(BlockPos p){return p.offset(2,0,0);}
    static void build(ServerLevel l,BlockPos p){
        for(int x=0;x<5;x++)for(int z=0;z<3;z++)if(x==0||x==4||z==0||z==2)set(l,p.offset(x,0,z),PLANT_FRAME.get());
        // A 5x3x3 elbow spanning two real wells with an open central walk-through.
        set(l,tank(p),BRINE_WORKS.get());set(l,tank(p).above(),BRINE_VAT.get());set(l,tank(p).above(2),BRINE_VAT.get());
        for(int k=1;k<=2;k++)state(l,rack(p,k),GROWTH_RACK.get().defaultBlockState().setValue(BrineWorksBlock.Rack.SEED,k));
        port(l,p,WEST,0);port(l,p.east(4),EAST,0);
        for(int k=1;k<=2;k++){var out=p.offset((k-1)*4,0,2);port(l,out,SOUTH,k+1);box(l,out.south());}
        VoxelPlant.refresh(l,tank(p));
    }
    static BlockPos liftBattery(BlockPos h){return h.below().north();}
    static void supply(ServerLevel l,BlockPos p,Direction face,int joules){
        state(l,p,POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,face));
        if(!EnergyBuffer.storeJ(l,p,l.getBlockState(p),joules))throw new IllegalStateException("Unloaded finite source "+p);
    }
    static int left(ServerLevel l,BlockPos p){return EnergyBuffer.storedJ(l,p,l.getBlockState(p));}
    record Rig(BlockPos head,BlockPos mast,Item ore,DeepLodes.Material mat){}
    static Rig drill(GameTestHelper t,BlockPos h){
        var l=t.getLevel();var m=h.south();var mat=DeepLodes.at(l.getSeed(),m.getX(),m.getZ()).material();
        var item=mat==DeepLodes.Material.COPPER?Items.RAW_COPPER:Items.RAW_IRON;
        set(l,m.below(3),Blocks.STONE);for(int i=1;i<=2;i++)state(l,m.below(i),SHAFT.get().defaultBlockState().setValue(RotatedPillarBlock.AXIS,Axis.Y));
        state(l,m,POWERED_MINE.get().defaultBlockState().setValue(PoweredMineBlock.FACING,NORTH));
        box(l,h.north());state(l,h,HYDRO_HOIST.get().defaultBlockState().setValue(HydroHoistBlock.FACING,NORTH));set(l,h.above(),HOIST_FRAME.get());
        var s=l.getBlockState(h);var ports=MachinePorts.resolve(l,h,s);
        t.assertTrue(ports.side(MachinePorts.Role.SHAFT)==SOUTH && ports.side(MachinePorts.Role.PRODUCT)==NORTH,"shaft/product physical orientation");
        var cap=l.getCapability(Capabilities.Fluid.BLOCK,h,ports.side(MachinePorts.Role.WATER));
        t.assertTrue(cap!=null,"hoist water socket");
        try(var tx=Transaction.openRoot()){
            t.assertValueEqual(cap.insert(0,FluidResource.of(Fluids.WATER),2000,tx),2000,"two measured buckets for two lifts");tx.commit();
        }
        set(l,h.below(),POWER_CABLE.get());supply(l,liftBattery(h),SOUTH,20000);
        return new Rig(m,h,item,mat);
    }
    static void exhaust(GameTestHelper t,Rig rig){
        var l=t.getLevel();var ore=rig.ore();int old=DeepLodeReserves.remaining(l,rig.head());
        t.assertTrue(old>0,"naturally rich deposit");
        var loc=rig.head().south(3);box(l,loc);var warehouse=bin(l,loc);
        t.assertTrue(old<=warehouse.getContainerSize()*64,"reserve fits in real store");
        t.assertTrue(DeepLodeReserves.extract(l,rig.head(),rig.mat(),old,()->{
            int n=old;for(int i=0;n>0;i++){int v=Math.min(n,64);warehouse.setItem(i,new ItemStack(ore,v));n-=v;}warehouse.setChanged();return true;
        }),"seeded old mine history to its stockpile");
        t.assertTrue(DeepLodeReserves.remaining(l,rig.head())==0 && warehouse.countItem(ore)==old,"no orphaned rich ore");
        supply(l,liftBattery(rig.mast()),SOUTH,20000);
    }
    static void run(GameTestHelper t){
        var l=t.getLevel();var p=between(l,t.absolutePos(BlockPos.ZERO));var forced=new ArrayList<ChunkPos>();
        for(int x=(p.getX()-17)>>4;x<=(p.getX()+21)>>4;x++)for(int z=(p.getZ()-15)>>4;z<=(p.getZ()+19)>>4;z++)
            {if(l.setChunkForced(x,z,true))forced.add(new ChunkPos(x,z));l.getChunk(x,z); }
        Rig[] rigs=new Rig[2];BrineWorksEntity[] core=new BrineWorksEntity[1];long[] moment={0};
        t.startSequence().thenWaitUntil(()->t.assertTrue(MechanicalPressBlock.active(l,p.west())&&MechanicalPressBlock.active(l,p.east(5)),"adjacent natural seams are loaded"))
          .thenExecute(()->{
            build(l,p);rigs[0]=drill(t,p.west());rigs[1]=drill(t,p.east(5));core[0]=(BrineWorksEntity)l.getBlockEntity(tank(p));
            var shape=VoxelPlant.read(l,tank(p));t.assertTrue(shape.formed() && l.getBlockState(p.offset(2,0,1)).isAir(),"assembled around unfilled space");
            t.assertTrue(BrineWorksEntity.admit(l,p,EAST,1,1)==0,"wrong face accepts nothing");
            System.out.println("BRINE_WORKS_START cells="+shape.parts().size()+" region="+p+" left="+rigs[0].mat()+" right="+rigs[1].mat());
          }).thenWaitUntil(()->{
            if(l.getGameTime()%200==0)for(var r:rigs)System.out.println("BRINE_HOIST mat="+r.mat()+" qty="+bin(l,r.mast().north()).countItem(r.ore())+" buffer="+ProcessBuffer.water(l,r.mast())+" mode="+ProcessBuffer.get(l,r.mast(),false).mode()+" battery="+left(l,liftBattery(r.mast())));
            for(var r:rigs)t.assertValueEqual(bin(l,r.mast().north()).countItem(r.ore()),1,"first paid rich seam haul");
          }).thenExecute(()->{
            t.assertTrue(core[0].stock(1)+core[0].stock(2)==0,"rich rock makes ore but no mother liquor");
            for(var r:rigs){t.assertValueEqual(left(l,liftBattery(r.mast())),0,"20kJ charged to a landed load");exhaust(t,r);}
          }).thenWaitUntil(()->{
            for(var r:rigs)t.assertValueEqual(bin(l,r.mast().north()).countItem(r.ore()),2,"second real haul on exhausted seam");
            t.assertTrue(core[0].stock(1)==1&&core[0].stock(2)==1,"both independent origins in one works");
          }).thenExecute(()->{
            for(var r:rigs){t.assertValueEqual(left(l,liftBattery(r.mast())),0,"second 20kJ charged");t.assertValueEqual(ProcessBuffer.water(l,r.mast()),0,"two paid buckets used");}
            t.assertTrue(core[0].capacity()==16&&core[0].energy(1)==0&&core[0].energy(2)==0,"no grid, no crystal growth");
            for(int k=1;k<=2;k++){
                var b=rack(p,k).north(2);set(l,rack(p,k).north(),POWER_CABLE.get());supply(l,b,SOUTH,6000);
            }
            moment[0]=l.getGameTime();
          }).thenWaitUntil(()->{
            t.assertValueEqual(bin(l,p.south(3)).countItem(Items.QUARTZ),2,"quartz bin");
            t.assertValueEqual(bin(l,p.east(4).south(3)).countItem(Items.AMETHYST_SHARD),4,"amethyst bin");
          }).thenExecute(()->{
            t.assertTrue(bin(l,p.south(3)).countItem(Items.AMETHYST_SHARD)==0&&bin(l,p.east(4).south(3)).countItem(Items.QUARTZ)==0,"no ghosts in other bin");
            t.assertTrue(core[0].stock(1)+core[0].stock(2)+core[0].ready(1)+core[0].ready(2)==0,"all paid crop lots are accounted for");
            t.assertTrue(left(l,rack(p,1).north(2))+left(l,rack(p,2).north(2))==0,"exactly 12 kJ spent growing on two racks");
            System.out.println("BRINE_WORKS_PASS occupied="+VoxelPlant.read(l,tank(p)).parts().size()+" footprint=5x3x3 gallery=true sources=2 rich_byproducts=0 lean_lots=1+1 hoist_J=80000 hoist_water_mB=4000 rack_J=12000 quartz=2 amethyst_shards=4 crop_ticks="+(l.getGameTime()-moment[0]));
            for(var c:forced)l.setChunkForced(c.x(),c.z(),false);
          }).thenSucceed();
    }
}
