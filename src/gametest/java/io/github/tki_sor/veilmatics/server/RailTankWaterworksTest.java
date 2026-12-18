package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

@EventBusSubscriber(modid="veilmatics")
public final class RailTankWaterworksTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","bulk_tank_cart_waterworks");
    @SubscribeEvent static void functions(RegisterEvent e){
        e.register(Registries.TEST_FUNCTION,r->r.register(ID,RailTankWaterworksTest::work));
    }
    @SubscribeEvent static void tests(RegisterGameTestsEvent e){
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
                new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1800,0,true)));
    }

    private record Yard(ServerLevel l,Set<BlockPos> blocks) {
        void put(BlockPos p,BlockState s){blocks.add(p);l.setBlockAndUpdate(p,s);}
        void put(BlockPos p,Block b){put(p,b.defaultBlockState());}
        void dock(GameTestHelper h,BlockPos p,Direction front,boolean loading){
            put(p,SHUTTLE_DOCK.get().defaultBlockState().setValue(ShuttleDockBlock.FACING,front));
            h.assertTrue(dock(p).prime(loading?5:0,false,Items.WATER_BUCKET),"One real fitted fluid transfer order");
        }
        ShuttleDockEntity dock(BlockPos at){return (ShuttleDockEntity)l.getBlockEntity(at);}
        void battery(GameTestHelper h,BlockPos dock,int budget){
            put(dock.north(),POWER_CABLE.get());
            var source=dock.north(2);
            put(source,POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,SOUTH));
            h.assertTrue(EnergyBuffer.storeJ(l,source,l.getBlockState(source),budget),"Power is physical terminal stock");
        }
        int energy(BlockPos dock){return EnergyBuffer.storedJ(l,dock.north(2),l.getBlockState(dock.north(2)));}
    }

    private static void work(GameTestHelper h){
        var l=h.getLevel();
        var sourceAt=h.absolutePos(new BlockPos(4,0,4)).atY(208).east(17);
        var destAt=sourceAt.west(23).north();
        var source=VesselLayouts.choose(sourceAt,5);
        var target=VesselLayouts.choose(destAt,3);
        var send=source.lowOutlet().west();
        var receive=target.inlet().east();
        var start=send.west();
        var end=receive.east();
        int reserve=source.courses().below16(source.lowOutlet().getY()*16+8);
        int amount=RailTankCart.CAPACITY;
        int original=reserve+amount;
        var y=new Yard(l,new LinkedHashSet<>());
        var forced=new ArrayList<ChunkPos>();
        for(int x=(destAt.getX()-3)>>4;x<=(sourceAt.getX()+7)>>4;x++)
            for(int z=(destAt.getZ()-4)>>4;z<=(sourceAt.getZ()+8)>>4;z++)
                if(l.setChunkForced(x,z,true))forced.add(new ChunkPos(x,z));
        var car=new RailTankCart[1];
        h.startSequence().thenWaitUntil(()->{
            for(var chunk:forced)
                h.assertTrue(MechanicalPressBlock.active(l,new BlockPos(chunk.x()*16+8,208,chunk.z()*16+8)),
                        "The actual journey spans loaded rail and vessel chunks");
        }).thenExecute(()->{
            source.cells().forEach(y::put);
            target.cells().forEach(y::put);
            h.assertTrue(VoxelPlant.refresh(l,source.core()).formed()&&VoxelPlant.refresh(l,target.core()).formed(),
                    "Two separately formed real waterworks, different size and shape");
            h.assertValueEqual(VesselWorksTest.put(l,source.inlet(),EAST,original,true),original,"Finite real water is put through a real inlet");
            var targetCapacity=target.courses().capacity();
            h.assertValueEqual(VesselWorksTest.put(l,target.inlet(),EAST,targetCapacity,true),targetCapacity,"Receiver begins full");
            y.dock(h,send,WEST,true);y.dock(h,receive,EAST,false);
            y.battery(h,send,0);y.battery(h,receive,3000);
            for(int x=end.getX();x<=start.getX();x++){
                var p=new BlockPos(x,start.getY(),start.getZ());
                var boost=x!=end.getX()&&x!=start.getX()&&Math.floorMod(x-start.getX(),6)==3;
                y.put(p.below(),boost?Blocks.REDSTONE_BLOCK:Blocks.POLISHED_ANDESITE);
                y.put(p,boost?Blocks.POWERED_RAIL.defaultBlockState().setValue(PoweredRailBlock.SHAPE,RailShape.EAST_WEST)
                                .setValue(PoweredRailBlock.POWERED,true)
                        :Blocks.RAIL.defaultBlockState().setValue(RailBlock.SHAPE,RailShape.EAST_WEST));
            }
            var tank=RAIL_TANK_CART.get().create(l,EntitySpawnReason.SPAWN_ITEM_USE);
            h.assertTrue(tank!=null,"Registered physical tank vehicle");
            tank.setInitialPos(start.getX()+.5,start.getY()+RailTankItem.railHeight(l.getBlockState(start)),start.getZ()+.5);
            h.assertTrue(l.addFreshEntity(tank),"An actual train without buckets, containers or set-motion shortcuts");
            car[0]=tank;
        }).thenExecuteAfter(40,()->{
            h.assertValueEqual(car[0].volume(),0,"Nothing loaded without energy");
            h.assertValueEqual(stock(l,source.core()),original,"No source debit for an unpowered dock");
            h.assertValueEqual(y.dock(send).state(),ShuttleDockEntity.State.LOW,"A real valid route reached the unpowered check");
            y.battery(h,send,3000);
        }).thenWaitUntil(()->{
            h.assertTrue(car[0].position().distanceToSqr(Vec3.atBottomCenterOf(end))<.6,
                    "Paid empty-car release cannot teleport; the loaded car travels the existing full track");
            h.assertValueEqual(y.dock(receive).state(),ShuttleDockEntity.State.FULL,"The live tank reached the closed full receiver");
        }).thenExecuteAfter(45,()->{
            h.assertValueEqual(car[0].volume(),amount,"A full receiver cannot erase any onboard water");
            h.assertValueEqual(stock(l,source.core()),reserve,"The source paid each transported milliBucket exactly once");
            h.assertValueEqual(stock(l,target.core()),target.courses().capacity(),"No water overflow is fictionalized");
            h.assertValueEqual(y.energy(send),750,"Eight real water packets and one departure bought 2.25kJ");
            h.assertValueEqual(y.energy(receive),3000,"Full receiver neither consumes power nor makes phantom deliveries");
            var out=WaterworksEntity.tap(l,target.lowOutlet(),WEST);
            h.assertTrue(out!=null,"Real drain to free destination space");
            try(var tx=Transaction.openRoot()){
                h.assertValueEqual(out.extract(0,FluidResource.of(Fluids.WATER),amount,tx),amount,"Drain a real 16 buckets");
                tx.commit();
            }
        }).thenWaitUntil(()->{
            h.assertValueEqual(car[0].volume(),0,"The whole tank transfers back into finite plant storage");
            h.assertValueEqual(stock(l,target.core()),target.courses().capacity(),"Every drained bucket got replaced");
            h.assertTrue(car[0].position().distanceToSqr(Vec3.atBottomCenterOf(end))>4,
                    "Empty tanker has undertaken its real return journey");
        }).thenExecute(()->{
            h.assertValueEqual(y.energy(receive),750,"The receiver buys eight discharge strokes and one departure");
            h.assertValueEqual(stock(l,source.core())+stock(l,target.core())+amount,original+target.courses().capacity(),
                    "Conservation across loaded vehicle, both physical factories, and the separately drained water");
            h.assertTrue(car[0].getPickResult().getItem()==RAIL_TANK_CART_ITEM.get()
                    &&RailTankCart.retained(car[0].getPickResult())==0,"Creative pick never copies a finite liquid inventory");
            System.out.println("RAIL_TANK_WORKS: 16,000mB direct from a real stepped 5x5x5 plant to a separate hollow 3x3x3 plant; powered train crossed actual rails, waited full without expense or loss, then discharged and returned. 2.25kJ per stop.");
            car[0].discard();
            var reset=new ArrayList<>(y.blocks());java.util.Collections.reverse(reset);
            for(var p:reset)l.setBlockAndUpdate(p,Blocks.AIR.defaultBlockState());
            for(var c:forced)l.setChunkForced(c.x(),c.z(),false);
        }).thenSucceed();
    }

    private static int stock(ServerLevel l,BlockPos p){
        return ((WaterworksEntity)l.getBlockEntity(p)).volume();
    }
}
