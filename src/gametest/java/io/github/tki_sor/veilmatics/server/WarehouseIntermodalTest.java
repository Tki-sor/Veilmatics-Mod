package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.vehicle.minecart.MinecartChest;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class WarehouseIntermodalTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","actual_multilevel_intermodal_yard");
    @SubscribeEvent static void functions(RegisterEvent e){
        e.register(Registries.TEST_FUNCTION,r->r.register(ID,WarehouseIntermodalTest::work));
    }
    @SubscribeEvent static void tests(RegisterGameTestsEvent e){
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
                new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1300,0,true)));
    }

    private record Yard(ServerLevel l,Set<BlockPos> added) {
        void put(BlockPos p, Block b){put(p,b.defaultBlockState());}
        void put(BlockPos p,BlockState s){added.add(p);l.setBlockAndUpdate(p,s);}
        void battery(GameTestHelper h,BlockPos p,Direction facing,int joules){
            put(p,POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,facing));
            h.assertTrue(EnergyBuffer.storeJ(l,p,l.getBlockState(p),joules),"Real power reserve");
        }
        void inlet(BlockPos p,Direction f,boolean out,Item i){
            put(p,WAREHOUSE_PORT.get().defaultBlockState().setValue(WarehouseBlock.Port.FACING,f).setValue(WarehouseBlock.Port.OUTLET,out));
            ((WarehouseGate)l.getBlockEntity(p)).sample(i);
        }
        void dock(GameTestHelper h,BlockPos p,Direction f,int order,Item item){
            put(p,SHUTTLE_DOCK.get().defaultBlockState().setValue(ShuttleDockBlock.FACING,f));
            h.assertTrue(((ShuttleDockEntity)l.getBlockEntity(p)).prime(order,false,item),"Real terminal with an actual cargo order");
            for(int n=1;n<5;n++){
                var q=p.relative(f,n);
                put(q.below(),Blocks.STONE);
                put(q,Blocks.RAIL.defaultBlockState().setValue(RailBlock.SHAPE,f.getAxis().isHorizontal()&&f.getAxis()==Direction.Axis.Z
                        ?RailShape.NORTH_SOUTH:RailShape.EAST_WEST));
            }
            put(p.relative(f,5),Blocks.STONE);
        }
        MinecartChest wagon(GameTestHelper h,BlockPos p){
            var c=new MinecartChest(EntityTypes.CHEST_MINECART,l);
            c.setPos(Vec3.atBottomCenterOf(p).add(0,.08,0));
            h.assertTrue(l.addFreshEntity(c),"Genuine vanilla freight cart at the berth");
            return c;
        }
        Container bin(BlockPos p){return (Container)l.getBlockEntity(p);}
        int energy(BlockPos p){return EnergyBuffer.storedJ(l,p,l.getBlockState(p));}
    }

    private static ShuttleDockEntity dock(ServerLevel l,BlockPos p){
        return (ShuttleDockEntity)l.getBlockEntity(p);
    }

    private static void work(GameTestHelper h){
        var l=h.getLevel();var p=h.absolutePos(new BlockPos(8,0,7)).atY(208);
        var y=new Yard(l,new LinkedHashSet<>());
        var core=p.east(2);var coreSource=core.below().west();
        var ironIn=p.offset(1,1,0);var ironOut=p.offset(1,3,4);
        var copperIn=p.offset(3,1,0);var copperOut=p.offset(3,3,4);
        var ironDock=ironIn.north();var copperDock=copperOut.south();
        var ia=ironDock.west(2);var ca=copperDock.east(2);
        var copperSupply=copperIn.north(2);var ironSink=ironOut.south(2);
        var ironShelf=p.offset(0,3,2);var copperShelf=p.offset(4,3,2);
        var srcRail=ironDock.north();var dstRail=copperDock.south();
        var carts=new MinecartChest[2];
        var own=new ArrayList<ChunkPos>();
        for(int x=(p.getX()-4)>>4;x<=(p.getX()+8)>>4;x++)for(int z=(p.getZ()-7)>>4;z<=(p.getZ()+11)>>4;z++)
            if(l.setChunkForced(x,z,true))own.add(new ChunkPos(x,z));

        h.startSequence().thenWaitUntil(()->{
            for(var c:own)h.assertTrue(MechanicalPressBlock.active(l,new BlockPos(c.x()*16+8,208,c.z()*16+8)),
                    "Entire actual intermodal station is ticking");
        }).thenExecute(()->{
            // Irregular upper body, open maintenance space between the lift
            // cores. No fixed-volume auto-build or virtual freight inventory.
            for(int x=0;x<5;x++)for(int z=0;z<=4;z++)y.put(p.offset(x,0,z),PLANT_FRAME.get());
            y.put(core,WAREHOUSE_CONTROLLER.get());y.put(core.below(),POWER_CABLE.get());y.battery(h,coreSource,EAST,6000);
            var row=WAREHOUSE_TRACK.get().defaultBlockState().setValue(WarehouseBlock.Track.AXIS,Direction.Axis.Z);
            for(int x: new int[]{1,3}){
                y.put(p.offset(x,1,1),row);
                y.put(p.offset(x,1,2),WAREHOUSE_SHUTTLE.get());
                y.put(p.offset(x,2,2),row.setValue(WarehouseBlock.Track.AXIS,Direction.Axis.Y));
                y.put(p.offset(x,3,2),WAREHOUSE_SHUTTLE.get());
                y.put(p.offset(x,3,3),row);
            }
            y.put(p.offset(4,2,2),PLANT_FRAME.get());
            y.put(ironShelf,WAREHOUSE_BAY.get());y.put(copperShelf,WAREHOUSE_BAY.get());
            y.inlet(ironIn,NORTH,false,Items.COPPER_INGOT);
            y.inlet(copperIn,NORTH,false,Items.COPPER_INGOT);
            y.inlet(ironOut,SOUTH,true,Items.IRON_INGOT);
            y.inlet(copperOut,SOUTH,true,Items.AIR);
            var personal=new ItemStack(Items.COPPER_INGOT,4);
            personal.set(DataComponents.CUSTOM_NAME,Component.literal("Engineering samples"));
            y.bin(copperShelf).setItem(0,personal);
            y.bin(copperShelf).setItem(1,new ItemStack(Items.GOLD_INGOT,4));
            y.bin(copperShelf).setChanged();
            y.put(ironDock.west(),POWER_CABLE.get());y.battery(h,ia,EAST,2000);y.dock(h,ironDock,NORTH,0,null);
            y.put(copperDock.east(),POWER_CABLE.get());y.battery(h,ca,WEST,2000);y.dock(h,copperDock,SOUTH,2,Items.COPPER_INGOT);
            var ribbon=BELT.get().defaultBlockState().setValue(TransportBlock.FACING,SOUTH);
            y.put(copperIn.north(),ribbon);y.put(copperSupply,Blocks.BARREL);
            y.put(ironOut.south(),ribbon);y.put(ironSink,Blocks.BARREL);
            var g=VoxelPlant.refresh(l,core);
            h.assertTrue(g.formed()&&g.bounds().y()==4&&!g.parts().containsKey(p.offset(2,2,2)),"Variable exterior, two open lift lanes in one real warehouse");
            h.assertTrue(WarehouseDispatch.trainRoute(l,(WarehouseGate)l.getBlockEntity(ironIn))
                    && WarehouseDispatch.trainRoute(l,(WarehouseGate)l.getBlockEntity(copperOut)),
                    "Both separate-level real railway mouths have an actual internal path");
            var full=y.bin(ironShelf);
            for(int i=0;i<full.getContainerSize();i++)full.setItem(i,new ItemStack(Items.COBBLESTONE,64));
            carts[0]=y.wagon(h,srcRail);carts[0].setItem(0,new ItemStack(Items.IRON_INGOT,2));
            carts[0].setItem(1,new ItemStack(Items.RAW_GOLD,1));
            var ironParcel=ParcelItem.seal(new ItemStack(Items.IRON_INGOT,4));
            var copperParcel=ParcelItem.seal(new ItemStack(Items.COPPER_INGOT,4));
            h.assertTrue(!ironParcel.isEmpty()&&!copperParcel.isEmpty(),"Test starts with two actual sealed parcels");
            carts[0].setItem(2,ironParcel);carts[0].setChanged();
            carts[1]=y.wagon(h,dstRail);carts[1].setItem(0,copperParcel);carts[1].setChanged();
        }).thenWaitUntil(()->{
            h.assertValueEqual(dock(l,ironDock).state(),ShuttleDockEntity.State.WAREHOUSE_ORDER,
                    "Real warehouse dock reports the missing loose sample");
        }).thenExecute(()->dock(l,ironDock).set(l,true,new ItemStack(Items.IRON_INGOT)))
        .thenWaitUntil(()->{
            h.assertValueEqual(dock(l,ironDock).state(),ShuttleDockEntity.State.WAREHOUSE_FILTER,
                    "A wrong warehouse port filter is separate from a full shelf");
        }).thenExecute(()->((WarehouseGate)l.getBlockEntity(ironIn)).sample(Items.IRON_INGOT))
        .thenExecuteAfter(45,()->{
            h.assertValueEqual(carts[0].countItem(Items.IRON_INGOT),2,"A full physical rack takes nothing");
            h.assertValueEqual(y.energy(ia),2000,"No mineral is removed or station power bought while blocked");
            h.assertValueEqual(y.energy(ca),2000,"An unfed train does not buy work");
            h.assertValueEqual(y.energy(coreSource),6000,"Warehouse has never bought hidden travel");
            h.assertTrue(((WarehouseGate)l.getBlockEntity(ironIn)).empty(),"Full warehouse leaves the train's two items on board");
            y.bin(ironShelf).removeItemNoUpdate(0);y.bin(ironShelf).setChanged();
            y.bin(copperSupply).setItem(0,new ItemStack(Items.COPPER_INGOT,2));y.bin(copperSupply).setChanged();
        }).thenWaitUntil(()->{
            h.assertValueEqual(y.bin(ironSink).countItem(Items.IRON_INGOT),2,"True rail import goes up the warehouse and out onto a belt");
            h.assertValueEqual(carts[1].countItem(Items.COPPER_INGOT),2,"Belt-fed copper comes out on a physically adjacent overhead train");
            h.assertTrue(carts[0].position().distanceToSqr(Vec3.atBottomCenterOf(srcRail))>1
                    && carts[1].position().distanceToSqr(Vec3.atBottomCenterOf(dstRail))>1,"Both vanilla carts depart along their own actual rails");
        }).thenExecute(()->{
            h.assertValueEqual(carts[0].countItem(Items.RAW_GOLD),1,"The named loose manifest never borrows its neighbor's item");
            h.assertTrue(ParcelItem.exact(carts[0].getItem(2),Items.IRON_INGOT,4)
                    &&ParcelItem.exact(carts[1].getItem(0),Items.COPPER_INGOT,4),
                    "Like-material sealed lots do not satisfy loose orders and never get unwrapped");
            var remaining=y.bin(copperShelf);
            h.assertTrue(y.bin(copperSupply).isEmpty()&&carts[0].countItem(Items.IRON_INGOT)==0,
                    "No phantom inventory after two true transfers");
            h.assertTrue(remaining.getItem(0).is(Items.COPPER_INGOT)&&remaining.getItem(0).getCount()==4
                    &&remaining.getItem(0).has(DataComponents.CUSTOM_NAME)&&remaining.countItem(Items.COPPER_INGOT)==4
                    &&remaining.countItem(Items.GOLD_INGOT)==4,
                    "The unset port follows the train's real manifest, reserving neither named copper nor unrelated gold");
            h.assertValueEqual(y.energy(ia),1250,"Direct import paid exactly two crane strokes plus one departure");
            h.assertValueEqual(y.energy(ca),1250,"Direct export paid exactly two crane strokes plus one departure");
            h.assertValueEqual(y.energy(coreSource),4080,"Both ingots each way paid two 240 J internal legs");
            System.out.println("INTERMODAL_WAREHOUSE_PASS: live stepped 5x4x5 warehouse, low train -> paid vertical rail -> high belt 2 iron; low belt -> paid vertical rail -> high train 2 copper. Empty/mismatched samples and full bay withheld work; both sealed parcels, alloy references and unrequested stock stayed in place. 1920J internal + 750J per rail dock.");
            carts[0].discard();carts[1].discard();
            var placed=new ArrayList<>(y.added());java.util.Collections.reverse(placed);
            for(var q:placed)l.setBlockAndUpdate(q,Blocks.AIR.defaultBlockState());
            for(var c:own)l.setChunkForced(c.x(),c.z(),false);
        }).thenSucceed();
    }
}
