package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import io.github.tki_sor.veilmatics.simulation.RelayGear;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

@EventBusSubscriber(modid="veilmatics")
public final class SteelServiceFrameTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","steel_through_formed_shared_services");
    @SubscribeEvent public static void reg(RegisterEvent e){
        e.register(Registries.TEST_FUNCTION,r->r.register(ID,SteelServiceFrameTest::steel));
    }
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){
        var data=new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1000,0,true);
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),data));
    }
    private static int mask(Direction... ports){
        int bits=0;for(var d:ports)bits|=LoomPart.bit(d);return bits;
    }
    private static LoomPart water(Direction... ports){return new LoomPart(3,LoomPart.Kind.WATER,8,3,8,mask(ports),0,63,63,true);}
    private static LoomPart wire(Direction... ports){return power(8,ports);}
    private static LoomPart drop(Direction... ports){return power(13,ports);}
    private static LoomPart power(int z,Direction... ports){return new LoomPart(2,LoomPart.Kind.CABLE,8,13,z,mask(ports),0,63,63,true);}
    /// Geometry preflight shared with in-game placement, not a replacement for the integrated test.
    public static void main(String[] args){
        var cell=List.of(List.of(wire(EAST,SOUTH),water(EAST,SOUTH)),
                List.of(wire(NORTH,WEST),water(EAST,WEST)),List.of(drop(NORTH,DOWN),water(NORTH,WEST)),
                List.of(drop(UP,WEST)),List.of(drop(EAST,WEST)),List.of(drop(EAST,UP)));
        for(var fit:cell)if(!Conduits.fits(fit,false,false))throw new AssertionError("Physical lane geometry refused "+fit);
        System.out.println("All bench slots and capsule intersections pass Conduits.fits.");
    }
    private record Bench(BlockPos hearth,BlockPos frame,BlockPos relay,BlockPos waterSupply,BlockPos powerSupply,
                         BlockPos feed,BlockPos target,Set<BlockPos> placed) {
        int sourceJ(ServerLevel l){return EnergyBuffer.storedJ(l,powerSupply,l.getBlockState(powerSupply));}
        int relayJ(ServerLevel l){return EnergyBuffer.storedJ(l,relay,l.getBlockState(relay));}
        Container feed(ServerLevel l){return (Container)l.getBlockEntity(feed);}
        Container output(ServerLevel l){return (Container)l.getBlockEntity(target);}
    }
    private record Builder(ServerLevel level,Set<BlockPos> placed){
        void put(BlockPos p,BlockState s){placed.add(p);level.setBlockAndUpdate(p,s);}
        void put(BlockPos p,Block b){put(p,b.defaultBlockState());}
        void lanes(GameTestHelper h,BlockPos p,LoomPart... parts){
            placed.add(p);
            h.assertTrue(Conduits.set(level,p,List.of(parts),false),"Could not install actual utility segments at "+p);
        }
        void socket(GameTestHelper h,BlockPos p,MachinePorts.Role role,Direction face){
            var s=level.getBlockState(p);var config=MachinePorts.resolve(level,p,s).with(role,face);
            h.assertTrue(config.holds(level,p,s)||config.write(level,p,s),"Unable to set actual socket "+role+" at "+p);
        }
    }
    private static Bench build(GameTestHelper h,BlockPos p){
        var l=h.getLevel();var b=new Builder(l,new LinkedHashSet<>());
        var jacket=p.east(2);var q=jacket.north().east();var bend=q.south();var entry=q.east();
        var relay=entry.east();var normalPipe=relay.east();var wet=normalPipe.east();var dc=entry.north();
        var raw=p.west(2);var done=p.south(2);
        b.put(p,INDUCTION_HEARTH.get());b.put(p.west(),CHARGE_HATCH.get());b.put(p.south(),CASTING_TAP.get());
        b.put(p.above(),MELT_CRUCIBLE.get());b.put(p.above().west(),HEARTH_WINDING.get());
        b.put(p.east(),PLANT_FRAME.get());b.put(jacket,FOUNDRY_TUYERE.get());b.put(jacket.north(),PLANT_FRAME.get());
        b.put(q,PLANT_SERVICE_FRAME.get());
        b.put(raw,Blocks.BARREL);b.put(done,Blocks.BARREL);
        b.socket(h,p,MachinePorts.Role.POWER,DOWN);

        // The hose and the insulated cable enter the same corner frame from
        // east, bend to the south together, then separate onto actual sockets.
        h.assertTrue(List.of(wire(EAST,SOUTH),water(EAST,SOUTH)).stream()
                .allMatch(lane->PlantServiceFrame.clear(LoomGeometry.form(lane))),"Actual cable/hose never touch the four structural corners");
        b.lanes(h,q,wire(EAST,SOUTH),water(EAST,SOUTH));
        b.lanes(h,entry,wire(NORTH,WEST),water(EAST,WEST));
        b.lanes(h,bend,drop(NORTH,DOWN),water(NORTH,WEST));
        b.lanes(h,bend.below(),drop(UP,WEST));
        b.lanes(h,bend.below().west(),drop(EAST,WEST));b.lanes(h,bend.below().west(2),drop(EAST,WEST));
        b.lanes(h,p.below(),drop(EAST,UP));
        b.put(dc,POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,SOUTH));

        b.put(relay,RELAY_PUMP.get().defaultBlockState().setValue(RelayPumpBlock.FACING,WEST)
                       .setValue(RelayPumpBlock.GEAR,RelayGear.BOOST.ordinal()));
        b.put(normalPipe,FLUID_PIPE.get());b.put(wet,SURGE_TANK.get());
        b.socket(h,relay,MachinePorts.Role.WATER,EAST);
        b.socket(h,relay,MachinePorts.Role.PRODUCT,WEST);
        b.socket(h,wet,MachinePorts.Role.WATER,WEST);
        h.assertTrue(EnergyBuffer.storeJ(l,relay,l.getBlockState(relay),1000),"Finite relay drive paid, not a free source");
        h.assertTrue(EnergyBuffer.storeJ(l,dc,l.getBlockState(dc),12000),"Finite external furnace source");
        var plant=VoxelPlant.refresh(l,p);
        h.assertTrue(plant.formed()&&plant.parts().containsKey(q)&&l.getBlockState(q).is(PLANT_SERVICE_FRAME.get()),
                "The carrier is a real formed furnace member, not an external dummy block");
        h.assertTrue(p.equals(FoundryTuyere.owner(l,jacket,EAST)),"The jacket face stays really external");
        var bench=new Bench(p,q,relay,wet,dc,raw,done,b.placed());
        bench.feed(l).setItem(0,new ItemStack(IRON_PLATE.get(),4));
        bench.feed(l).setItem(1,Items.CHARCOAL.getDefaultInstance());
        return bench;
    }
    private static void steel(GameTestHelper h){
        var l=h.getLevel();var p=h.absolutePos(new BlockPos(14,0,10)).atY(215);
        var owned=new ArrayList<ChunkPos>();
        for(int x=(p.getX()-7)>>4;x<=((p.getX()+12)>>4);x++)for(int z=(p.getZ()-8)>>4;z<=((p.getZ()+6)>>4);z++)
            if(l.setChunkForced(x,z,true))owned.add(new ChunkPos(x,z));
        Bench[] bench={null};
        h.startSequence().thenWaitUntil(()->{
            for(var c:owned)h.assertTrue(MechanicalPressBlock.active(l,new BlockPos(c.x()*16+8,p.getY(),c.z()*16+8)),"Actual furnace chunks are ticking");
        }).thenExecute(()->{
            for(int x=-3;x<=8;x++)for(int y=-2;y<=3;y++)for(int z=-3;z<=3;z++)
                h.assertTrue(l.getBlockState(p.offset(x,y,z)).isAir(),"Disposable dry pad");
            bench[0]=build(h,p);
        }).thenIdle(24).thenExecute(()->{
            var b=bench[0];
            h.assertValueEqual(b.sourceJ(l),12000,"A real dry steel heat buys no electricity");
            h.assertTrue(b.output(l).isEmpty(),"A dry crucible does not manufacture steel");
            h.assertTrue(Conduits.set(l,b.frame(),List.of(water(EAST,SOUTH)),false),"Disconnect only the grounded cable");
            h.assertTrue(VoxelPlant.read(l,b.frame()).formed(),"Replacing one hidden lane preserves the steel support");
            try(var tx=Transaction.openRoot()){
                var tank=l.getCapability(Capabilities.Fluid.BLOCK,b.waterSupply(),WEST);
                h.assertTrue(tank!=null&&tank.insert(0,FluidResource.of(Fluids.WATER),500,tx)==500,"Prime only the remote surge tank");
                tx.commit();
            }
        }).thenWaitUntil(()->h.assertValueEqual(ProcessBuffer.water(l,p),500,"The real paid relay moves 500mB inside the formed corner support into the jacket"))
          .thenExecute(()->{
              var b=bench[0];
              h.assertValueEqual(b.relayJ(l),0,"Moving 500mB really paid 1 kJ at the external relay");
              h.assertValueEqual(ProcessBuffer.water(l,b.waterSupply()),0,"The relay did not create water");
              h.assertValueEqual(b.sourceJ(l),12000,"No hidden electrical bypass across the absent lane");
              h.assertTrue(b.output(l).isEmpty()&&b.feed(l).countItem(IRON_PLATE.get())==4&&b.feed(l).countItem(Items.CHARCOAL)==1,
                      "With coolant but no live cable, nothing consumed");
              h.assertTrue(Conduits.set(l,b.frame(),List.of(wire(EAST,SOUTH),water(EAST,SOUTH)),false),"Reinstall only the real electrical segment");
          }).thenWaitUntil(()->h.assertValueEqual(bench[0].output(l).countItem(STEEL_PLATE.get()),4,"Reconnected shared cable and real cooling support one batch"))
          .thenExecute(()->{
              var b=bench[0];
              h.assertValueEqual(b.sourceJ(l),4800,"Steel paid exactly 7.2 kJ through the formed corner");
              h.assertValueEqual(ProcessBuffer.water(l,b.hearth()),0,"Steel spent exactly its true cooling charge");
              h.assertTrue(b.feed(l).isEmpty()&&b.output(l).countItem(STEEL_PLATE.get())==4,"4 real iron plates + 1 charcoal, no duplicate charge");
              h.assertTrue(VoxelPlant.read(l,b.frame()).formed()&&l.getBlockState(b.frame()).is(PLANT_SERVICE_FRAME.get()),"Structural host still formed at shutdown");
              System.out.println("STEEL_FROM_FORMED_FRAME: same actual formed cell passed 500mB via paid 1kJ relay and 7.2kJ electric work to a furnace, dry and missing cable held exact charge, 4 true steel plates.");
              var reverse=new ArrayList<>(b.placed());Collections.reverse(reverse);
              for(var pos:reverse)l.setBlockAndUpdate(pos,Blocks.AIR.defaultBlockState());
              for(var c:owned)l.setChunkForced(c.x(),c.z(),false);
          }).thenSucceed();
    }
}
