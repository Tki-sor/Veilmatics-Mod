package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/// Two independent real cars approach at different heights. The manifold
/// extends in place, but both lines genuinely contend for the same water space.
@EventBusSubscriber(modid="veilmatics")
public final class RailFluidJunctionTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","rail_junction_shares_real_water");
    private static FluidResource water(){return FluidResource.of(Fluids.WATER);}
    @SubscribeEvent static void add(RegisterEvent e){
        e.register(Registries.TEST_FUNCTION,r->r.register(ID,RailFluidJunctionTest::run));
    }
    @SubscribeEvent static void add(RegisterGameTestsEvent e){
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
                new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1450,0,true)));
    }
    private record Berth(BlockPos arm,BlockPos neck,Direction face){
        BlockPos dock(){return arm.relative(face);}
        BlockPos far(){return dock().relative(face,9);}
        BlockPos loader(){return far().relative(face);}
        BlockPos supply(){return loader().relative(face);}
    }
    private static int stock(ServerLevel l,VesselLayouts.Example v){return ((WaterworksEntity)l.getBlockEntity(v.core())).volume();}
    private static int energy(ServerLevel l,BlockPos p){
        var battery=p.east(2);return EnergyBuffer.storedJ(l,battery,l.getBlockState(battery));
    }
    private static void change(GameTestHelper h,BlockPos p,Direction face,int n){
        var fluid=h.getLevel().getCapability(Capabilities.Fluid.BLOCK,p,face);
        h.assertTrue(fluid!=null,"Use the real tank capability, never pre-fill a wagon");
        try(var tx=Transaction.openRoot()){
            h.assertValueEqual(n>0?fluid.insert(0,water(),n,tx):fluid.extract(0,water(),-n,tx),Math.abs(n),"External water transaction");
            tx.commit();
        }
    }
    private static int drain(GameTestHelper h,VesselLayouts.Example vessel,int amount){
        var l=h.getLevel();
        for(var face:List.of(vessel.lowOutlet(),vessel.highOutlet())){
            var p=l.getBlockState(face);var dir=p.getValue(WaterworksBlock.Port.FACING);
            var tap=WaterworksEntity.tap(l,face,dir);
            if(tap==null||tap.available()<amount)continue;
            try(var bill=Transaction.openRoot()){
                if(tap.extract(0,water(),amount,bill)==amount){bill.commit();return amount;}
            }
        }
        String details=List.of(vessel.lowOutlet(),vessel.highOutlet()).stream().map(p->{
            var tap=WaterworksEntity.tap(l,p,null);
            return p+" "+l.getBlockState(p)+" signal="+l.hasNeighborSignal(p)+" form="+VoxelPlant.read(l,p).phase()
                    +" available="+(tap==null?"-":Integer.toString(tap.available()));
        }).reduce("",(a,b)->a+"; "+b);
        throw new IllegalStateException("Real outlet not usable for withdrawal: "+details);
    }
    private static void dock(GameTestHelper h,BlockPos p,Direction d,int order){
        var l=h.getLevel();
        l.setBlockAndUpdate(p,SHUTTLE_DOCK.get().defaultBlockState().setValue(ShuttleDockBlock.FACING,d));
        h.assertTrue(((ShuttleDockEntity)l.getBlockEntity(p)).prime(order,0,Items.WATER_BUCKET),"Actual hydraulic rail work order");
        l.setBlockAndUpdate(p.east(),POWER_CABLE.get().defaultBlockState());
        var store=p.east(2);
        l.setBlockAndUpdate(store,POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,WEST));
        h.assertTrue(EnergyBuffer.storeJ(l,store,l.getBlockState(store),4000),"Verified finite electrical feed");
    }
    private static RailTankCart freight(GameTestHelper h,Berth to){
        var l=h.getLevel();var from=to.loader();var feed=to.supply();
        l.setBlockAndUpdate(feed,SURGE_TANK.get().defaultBlockState());var s=l.getBlockState(feed);
        h.assertTrue(MachinePorts.resolve(l,feed,s).with(MachinePorts.Role.WATER,to.face().getOpposite()).write(l,feed,s),
                "Tank's real configured water face reaches loading station");
        change(h,feed,to.face().getOpposite(),4000);
        dock(h,from,to.face().getOpposite(),3);
        dock(h,to.dock(),to.face(),0);
        for(int i=1;i<=9;i++){
            var v=to.dock().relative(to.face(),i);boolean boost=i==3||i==7;
            l.setBlockAndUpdate(v.below(),(boost?Blocks.REDSTONE_BLOCK:Blocks.POLISHED_ANDESITE).defaultBlockState());
            l.setBlockAndUpdate(v,boost?Blocks.POWERED_RAIL.defaultBlockState().setValue(PoweredRailBlock.SHAPE,RailShape.NORTH_SOUTH)
                    .setValue(PoweredRailBlock.POWERED,true):Blocks.RAIL.defaultBlockState().setValue(RailBlock.SHAPE,RailShape.NORTH_SOUTH));
        }
        var v=to.far();
        var cart=RAIL_TANK_CART.get().create(l,EntitySpawnReason.SPAWN_ITEM_USE);
        h.assertTrue(cart!=null&&cart.volume()==0,"Original physical rail tanker begins empty");
        cart.setInitialPos(v.getX()+.5,v.getY()+RailTankItem.railHeight(l.getBlockState(v)),v.getZ()+.5);
        h.assertTrue(l.addFreshEntity(cart),"An actual parked cart at a clear rail end");
        return cart;
    }
    private static void assertSpan(GameTestHelper h,VoxelPlant.Snapshot s,int size,String why){
        h.assertTrue(s.formed(),why);var b=s.bounds();var lo=b.min();var hi=b.max();
        h.assertTrue(hi.getX()-lo.getX()+1==size&&hi.getY()-lo.getY()+1==size&&hi.getZ()-lo.getZ()+1==size,
                why+" without filling the whole cube");
    }
    private static boolean stopped(ServerLevel l,Berth b,RailTankCart c){
        return c.position().distanceToSqr(Vec3.atBottomCenterOf(b.dock().relative(b.face())))<.85
                &&c.getDeltaMovement().lengthSqr()<.0004;
    }
    private static void run(GameTestHelper h){
        var l=h.getLevel();var p=h.absolutePos(new BlockPos(8,0,8)).east(16).atY(197);
        var vessel=VesselLayouts.choose(p,3);int capacity=vessel.courses().capacity();
        var root=vessel.inlet().east();
        var a=new Berth(root.offset(1,0,-2),root.offset(1,0,-1),NORTH);
        var b=new Berth(root.offset(4,4,2),root.offset(4,3,0),SOUTH);
        var tracks=new Berth[]{a,b};var carts=new RailTankCart[2];
        var cut=new int[3];var chunks=new ArrayList<ChunkPos>();
        for(int x=(p.getX()-3)>>4;x<=(p.getX()+12)>>4;x++)
            for(int z=(p.getZ()-17)>>4;z<=(p.getZ()+20)>>4;z++){
                if(l.setChunkForced(x,z,true))chunks.add(new ChunkPos(x,z));
                l.getChunk(x,z);
            }
        h.startSequence().thenWaitUntil(()->{
            for(var check:List.of(root,a.supply(),b.supply(),a.dock(),b.dock()))
                h.assertTrue(MechanicalPressBlock.active(l,check),
                        "Real berth or pump not yet entity-ticking: "+check+" loaded="+l.isLoaded(check));
        }).thenExecute(()->{
            vessel.cells().forEach(l::setBlockAndUpdate);
            h.assertTrue(VoxelPlant.refresh(l,vessel.core()).formed(),"One true finite 57-bucket volume");
            change(h,vessel.inlet(),EAST,capacity-6000);
            l.setBlockAndUpdate(root,RAIL_FLUID_HEADER.get().defaultBlockState().setValue(RailFluidJunction.FACING,WEST));
            l.setBlockAndUpdate(root.east(),RAIL_FLUID_RISER.get().defaultBlockState());
            l.setBlockAndUpdate(a.neck(),RAIL_FLUID_RISER.get().defaultBlockState());
            l.setBlockAndUpdate(a.arm(),RAIL_FLUID_COUPLER.get().defaultBlockState().setValue(RailFluidJunction.FACING,NORTH));
            for(int y=0;y<3;y++)l.setBlockAndUpdate(root.offset(2,y,-1),PLANT_FRAME.get().defaultBlockState());
            assertSpan(h,VoxelPlant.refresh(l,root),3,"Single compact station");
            for(int x=2;x<=4;x++)l.setBlockAndUpdate(root.east(x),RAIL_FLUID_RISER.get().defaultBlockState());
            for(int y=1;y<=4;y++)l.setBlockAndUpdate(root.offset(4,y,0),RAIL_FLUID_RISER.get().defaultBlockState());
            l.setBlockAndUpdate(root.offset(4,4,1),RAIL_FLUID_RISER.get().defaultBlockState());
            l.setBlockAndUpdate(b.arm(),RAIL_FLUID_COUPLER.get().defaultBlockState().setValue(RailFluidJunction.FACING,SOUTH));
            var extended=VoxelPlant.refresh(l,root);
            assertSpan(h,extended,5,"Expanded elevated berth on the same header");
            h.assertTrue(extended.parts().size()<24,"Working staircase and open space, not a conventional filled cube");
            carts[0]=freight(h,a);carts[1]=freight(h,b);
        }).thenWaitUntil(()->{
            h.assertTrue(stock(l,vessel)==capacity&&carts[0].volume()+carts[1].volume()==2000,
                    "Two actual 4B arrivals share exactly 6B of free space");
            h.assertTrue(energy(l,a.loader())<4000&&energy(l,b.loader())<4000&&energy(l,a.dock())<4000&&energy(l,b.dock())<4000,
                    "Both senders and both receivers worked and used their own power");
            h.assertTrue(stopped(l,a,carts[0])||stopped(l,b,carts[1]),"At least one cart really waits for free volume");
        }).thenExecute(()->{
            cut[0]=carts[1].volume()>0?1:0;var berth=tracks[cut[0]];
            cut[1]=carts[cut[0]].volume();cut[2]=energy(l,berth.dock());
            l.setBlockAndUpdate(berth.neck(),PLANT_FRAME.get().defaultBlockState());
            h.assertTrue(VoxelPlant.refresh(l,root).formed(),"Real service remains formed with the healthy berth");
            h.assertTrue(RailFluidJunction.transfer(l,berth.arm(),berth.face(),false)==null,
                    "An installed but disconnected coupler cannot pull through a bare structural frame");
        }).thenExecuteAfter(9,()->{
            h.assertValueEqual(drain(h,vessel,2000),2000,"A genuine outlet withdraws two buckets from the original vessel");
        }).thenExecuteAfter(38,()->{
            var berth=tracks[cut[0]];
            h.assertTrue(carts[cut[0]].volume()==cut[1]&&energy(l,berth.dock())==cut[2],
                    "No loss or payment while the actual neck is replaced by a support");
            l.setBlockAndUpdate(berth.neck(),RAIL_FLUID_RISER.get().defaultBlockState());
            h.assertTrue(VoxelPlant.refresh(l,root).formed(),"Restored original wet route");
        }).thenWaitUntil(()->h.assertTrue(carts[0].volume()==0&&carts[1].volume()==0&&stock(l,vessel)==capacity,
                "The same original cars delivered the retained water with no additional source")).thenExecute(()->{
            h.assertTrue(ProcessBuffer.water(l,a.supply())==0&&ProcessBuffer.water(l,b.supply())==0,"Exactly the original eight buckets left the two real sources");
            System.out.println("RAIL_JUNCTION_SHARED_PASS 3^3 to airy 5^3 with two original 4B rail arrivals; one real 57B tank accepted only 6B until drawn. A bare frame blocked the selected arm without payment, restored duct delivered the original remainder.");
            for(var cart:carts)cart.discard();
            for(var ch:chunks)l.setChunkForced(ch.x(),ch.z(),false);
        }).thenSucceed();
    }
}
