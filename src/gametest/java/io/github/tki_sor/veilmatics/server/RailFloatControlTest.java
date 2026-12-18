package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;

import java.util.ArrayList;
import java.util.List;
import io.github.tki_sor.veilmatics.simulation.FloatContact;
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

/// Actual remote tank fullness brakes its own receiving stop over a co-grid
/// wire. The receiving stop still draws power over the separate copper lane.
@EventBusSubscriber(modid="veilmatics")
public final class RailFloatControlTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","float_brakes_real_rail_tanker");
    @SubscribeEvent static void add(RegisterEvent e){
        e.register(Registries.TEST_FUNCTION,r->r.register(ID,RailFloatControlTest::run));
    }
    @SubscribeEvent static void add(RegisterGameTestsEvent e){
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
                new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1200,0,true)));
    }
    private static ShuttleDockEntity dock(ServerLevel l,BlockPos p){return (ShuttleDockEntity)l.getBlockEntity(p);}
    private static int battery(ServerLevel l,BlockPos p){
        var bank=p.north(2);return EnergyBuffer.storedJ(l,bank,l.getBlockState(bank));
    }
    private static int stock(ServerLevel l,VesselLayouts.Example z){
        return ((WaterworksEntity)l.getBlockEntity(z.core())).volume();
    }
    private static boolean at(BlockPos p,RailTankCart c){
        return c.position().distanceToSqr(Vec3.atBottomCenterOf(p))<.85&&c.getDeltaMovement().lengthSqr()<.0004;
    }
    private static void addWater(GameTestHelper t,BlockPos p,Direction d,int amount){
        var port=t.getLevel().getCapability(Capabilities.Fluid.BLOCK,p,d);
        t.assertTrue(port!=null,"A genuine waterworks port");
        try(var tx=Transaction.openRoot()){
            t.assertValueEqual(port.insert(0,FluidResource.of(Fluids.WATER),amount,tx),amount,"Physically fill the live water port, not the wagon");
            tx.commit();
        }
    }
    private static void install(GameTestHelper h,BlockPos p,Direction face,int order,int modes) {
        var l=h.getLevel();
        l.setBlockAndUpdate(p,SHUTTLE_DOCK.get().defaultBlockState().setValue(ShuttleDockBlock.FACING,face));
        h.assertTrue(dock(l,p).prime(order,modes,Items.WATER_BUCKET),"Real water terminal setting");
        l.setBlockAndUpdate(p.north(),POWER_CABLE.get().defaultBlockState());
        var energy=p.north(2);
        l.setBlockAndUpdate(energy,POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,SOUTH));
        h.assertTrue(EnergyBuffer.storeJ(l,energy,l.getBlockState(energy),4000),"Finite external traction and exchange energy");
    }
    private static LoomPart lane(int id,LoomPart.Kind kind,int y,Direction a,Direction b){
        int sides=LoomPart.bit(a)|LoomPart.bit(b);
        return new LoomPart(id,kind,8,y,8,sides,0,sides,sides,true);
    }
    private static void lay(GameTestHelper h,BlockPos p,LoomPart... lines){
        h.assertTrue(Conduits.set(h.getLevel(),p,List.of(lines),false),"Physical selected signal and copper conductors");
    }
    private static void control(GameTestHelper h,VesselLayouts.Example receiver,BlockPos dock){
        var l=h.getLevel();var probe=receiver.core().north();
        l.setBlockAndUpdate(probe,FLOAT_SWITCH.get().defaultBlockState().setValue(FloatSwitchBlock.FACING,SOUTH));
        ((FloatSwitch)l.getBlockEntity(probe)).fitStops(l,new FloatContact(14,16,false,false));
        var head=probe.north();
        lay(h,head,lane(1,LoomPart.Kind.SIGNAL,13,SOUTH,EAST));
        for(int i=1;i<4;i++)lay(h,head.east(i),lane(1,LoomPart.Kind.SIGNAL,13,WEST,EAST));
        var edge=head.east(4);
        lay(h,edge,lane(1,LoomPart.Kind.SIGNAL,13,WEST,SOUTH));
        for(int i=1;i<=2;i++)lay(h,edge.south(i),lane(1,LoomPart.Kind.SIGNAL,13,NORTH,SOUTH));
        lay(h,edge.south(3),lane(1,LoomPart.Kind.SIGNAL,13,NORTH,WEST));
        l.setBlockAndUpdate(dock.north(),Blocks.AIR.defaultBlockState());
        lay(h,dock.north(),lane(1,LoomPart.Kind.CABLE,8,NORTH,SOUTH),lane(2,LoomPart.Kind.SIGNAL,13,EAST,SOUTH));
    }
    private static void removeWater(GameTestHelper t,BlockPos p,Direction side,int amount){
        var port=t.getLevel().getCapability(Capabilities.Fluid.BLOCK,p,side);
        t.assertTrue(port!=null,"Physically reachable discharge below the float");
        try(var tx=Transaction.openRoot()){
            t.assertValueEqual(port.extract(0,FluidResource.of(Fluids.WATER),amount,tx),amount,"Actual water drawn from the higher plant reserve");
            tx.commit();
        }
    }
    static void run(GameTestHelper t){
        var l=t.getLevel();
        var p=t.absolutePos(new BlockPos(4,0,4)).atY(208).east(17);var q=p.west(16).north();
        var a=VesselLayouts.choose(p,5);var b=VesselLayouts.choose(q,3);
        var send=a.lowOutlet().west();var receive=b.inlet().east();var start=send.west();var end=receive.east();
        int reserve=a.courses().below16(a.lowOutlet().getY()*16+8),capacity=b.courses().capacity();
        var cargo=new RailTankCart[1];
        var chunks=new ArrayList<ChunkPos>();
        for(int x=(q.getX()-3)>>4;x<=(p.getX()+6)>>4;x++)
            for(int z=(q.getZ()-5)>>4;z<=(p.getZ()+6)>>4;z++)if(l.setChunkForced(x,z,true))chunks.add(new ChunkPos(x,z));
        t.startSequence().thenWaitUntil(()->{
            for(var c:chunks)t.assertTrue(MechanicalPressBlock.active(l,new BlockPos(c.x()*16+8,208,c.z()*16+8)),
                    "Both live stations and actual control route are loaded");
        }).thenExecute(()->{
            a.cells().forEach(l::setBlockAndUpdate);b.cells().forEach(l::setBlockAndUpdate);
            t.assertTrue(VoxelPlant.refresh(l,a.core()).formed()&&VoxelPlant.refresh(l,b.core()).formed(),"Unequal actual waterworks on two sites");
            install(t,send,WEST,3,0);install(t,receive,EAST,0,4);
            control(t,b,receive);
            addWater(t,a.inlet(),EAST,reserve+4000);addWater(t,b.inlet(),EAST,capacity);
            for(int x=end.getX();x<=start.getX();x++){
                var rail=new BlockPos(x,start.getY(),start.getZ());
                boolean boost=x!=end.getX()&&x!=start.getX()&&Math.floorMod(x-start.getX(),5)==3;
                l.setBlockAndUpdate(rail.below(),(boost?Blocks.REDSTONE_BLOCK:Blocks.POLISHED_ANDESITE).defaultBlockState());
                l.setBlockAndUpdate(rail,boost?Blocks.POWERED_RAIL.defaultBlockState().setValue(PoweredRailBlock.SHAPE,RailShape.EAST_WEST)
                        .setValue(PoweredRailBlock.POWERED,true):Blocks.RAIL.defaultBlockState().setValue(RailBlock.SHAPE,RailShape.EAST_WEST));
            }
            var c=RAIL_TANK_CART.get().create(l,EntitySpawnReason.SPAWN_ITEM_USE);
            t.assertTrue(c!=null,"Native tanker entity");c.setInitialPos(start.getX()+.5,start.getY()+RailTankItem.railHeight(l.getBlockState(start)),start.getZ()+.5);
            t.assertTrue(l.addFreshEntity(c),"Real clear starting cart");cargo[0]=c;
        }).thenWaitUntil(()->{
            var sensor=l.getBlockState(b.core().north());
            t.assertTrue(sensor.getValue(FloatSwitchBlock.POWERED)&&!l.hasNeighborSignal(receive)
                    &&SignalLanes.held(l,receive),"Actual full-water float has an insulated physical path, NOT direct redstone");
            t.assertTrue(at(end,cargo[0])&&cargo[0].volume()==4000
                    &&dock(l,receive).state()==ShuttleDockEntity.State.HELD,
                    "Remote signal causes station brake state, not merely hydraulic backpressure");
        }).thenExecuteAfter(62,()->{
            t.assertTrue(at(end,cargo[0])&&cargo[0].volume()==4000&&stock(l,b)==capacity
                    &&battery(l,receive)==4000&&battery(l,send)==3250,"No ghost transfer or departure during the remote hold");
            removeWater(t,b.lowOutlet(),WEST,8000);
        }).thenWaitUntil(()->t.assertTrue(!SignalLanes.held(l,receive)&&cargo[0].volume()==0&&stock(l,b)==capacity-4000
                    &&battery(l,receive)==3250,"Exact intended water after release, and paid 750 J through independent copper co-route"))
        .thenWaitUntil(()->t.assertTrue(at(start,cargo[0])&&stock(l,a)==reserve,"The same wagon returns empty on the physical rails"))
        .thenExecute(()->{
            System.out.println("RAIL_FLOAT_CONTROL_PASS real full tank drove brake via multi-bend insulated pair sharing receiver copper; no vanilla signal, no hold payment. Physical 8B draw opened low stop; 4B delivered, same wagon returned, 750J each dock.");
            cargo[0].discard();for(var c:chunks)l.setChunkForced(c.x(),c.z(),false);
        }).thenSucceed();
    }
}
