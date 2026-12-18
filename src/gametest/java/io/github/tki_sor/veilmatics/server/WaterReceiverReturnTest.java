package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;

import java.util.ArrayList;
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

/// Different real volume plants on one physical line. The receiver has
/// two buckets free; the extra two buckets must stay in the actual wagon.
@EventBusSubscriber(modid="veilmatics")
public final class WaterReceiverReturnTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","full_water_receiver_returns_remainder");
    @SubscribeEvent static void add(RegisterEvent e){
        e.register(Registries.TEST_FUNCTION,r->r.register(ID,WaterReceiverReturnTest::run));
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
    static void run(GameTestHelper t){
        var l=t.getLevel();
        var p=t.absolutePos(new BlockPos(4,0,4)).atY(208).east(17);var q=p.west(16).north();
        var a=VesselLayouts.choose(p,5);var b=VesselLayouts.choose(q,3);
        var send=a.lowOutlet().west();var receive=b.inlet().east();var start=send.west();var end=receive.east();
        int reserve=a.courses().below16(a.lowOutlet().getY()*16+8),capacity=b.courses().capacity();
        var cargo=new RailTankCart[1];
        var chunks=new ArrayList<ChunkPos>();
        for(int x=(q.getX()-3)>>4;x<=(p.getX()+6)>>4;x++)
            for(int z=(q.getZ()-4)>>4;z<=(p.getZ()+6)>>4;z++)if(l.setChunkForced(x,z,true))chunks.add(new ChunkPos(x,z));
        t.startSequence().thenWaitUntil(()->{
            for(var c:chunks)t.assertTrue(MechanicalPressBlock.active(l,new BlockPos(c.x()*16+8,208,c.z()*16+8)),
                    "Both physical ship berths and their real connecting track tick");
        }).thenExecute(()->{
            a.cells().forEach(l::setBlockAndUpdate);b.cells().forEach(l::setBlockAndUpdate);
            t.assertTrue(VoxelPlant.refresh(l,a.core()).formed()&&VoxelPlant.refresh(l,b.core()).formed(),"Two differently shaped real waterworks");
            install(t,send,WEST,3,0);install(t,receive,EAST,0,0);
            addWater(t,a.inlet(),EAST,reserve+4000);addWater(t,b.inlet(),EAST,capacity-2000);
            for(int x=end.getX();x<=start.getX();x++){
                var rail=new BlockPos(x,start.getY(),start.getZ());
                boolean boost=x!=end.getX()&&x!=start.getX()&&Math.floorMod(x-start.getX(),5)==3;
                l.setBlockAndUpdate(rail.below(),(boost?Blocks.REDSTONE_BLOCK:Blocks.POLISHED_ANDESITE).defaultBlockState());
                l.setBlockAndUpdate(rail,boost?Blocks.POWERED_RAIL.defaultBlockState().setValue(PoweredRailBlock.SHAPE,RailShape.EAST_WEST)
                        .setValue(PoweredRailBlock.POWERED,true):Blocks.RAIL.defaultBlockState().setValue(RailBlock.SHAPE,RailShape.EAST_WEST));
            }
            var c=RAIL_TANK_CART.get().create(l,EntitySpawnReason.SPAWN_ITEM_USE);
            t.assertTrue(c!=null,"Native tanker entity");c.setInitialPos(start.getX()+.5,start.getY()+RailTankItem.railHeight(l.getBlockState(start)),start.getZ()+.5);
            t.assertTrue(l.addFreshEntity(c),"Starts as a real empty car");cargo[0]=c;
        }).thenWaitUntil(()->t.assertTrue(stock(l,b)==capacity&&at(end,cargo[0])&&cargo[0].volume()==2000,
                "First visit really unloads exactly the space available and retains the rest"))
        .thenExecuteAfter(62,()->{
            t.assertTrue(at(end,cargo[0])&&battery(l,receive)==3750&&battery(l,send)==3250,
                    "Strict old rule does not depart after partial delivery");
            dock(l,receive).toggleReturn(l);
            t.assertValueEqual(dock(l,receive).dispatchSettings(),4,"A separate persisted blueprint-compatible receiver setting");
            t.assertTrue(ShuttleDockEntity.validDispatch(0,4,Items.WATER_BUCKET)
                    &&!ShuttleDockEntity.validDispatch(2,4,Items.WATER_BUCKET)
                    &&!ShuttleDockEntity.validDispatch(0,4,Items.COPPER_INGOT),"Cannot install receiver semantics into an outbound or foreign freight plan");
            var port=b.inlet();l.setBlockAndUpdate(port,l.getBlockState(port).setValue(WaterworksBlock.Port.FACING,NORTH));
        }).thenExecuteAfter(60,()->{
            t.assertTrue(at(end,cargo[0])&&battery(l,receive)==3750&&stock(l,b)==capacity
                    &&dock(l,receive).state()==ShuttleDockEntity.State.TANK_PIPE,
                    "An actually disconnected port cannot be confused with a full receiver");
            var port=b.inlet();l.setBlockAndUpdate(port,l.getBlockState(port).setValue(WaterworksBlock.Port.FACING,EAST));
        }).thenExecuteAfter(18,()->t.assertTrue(at(end,cargo[0])&&battery(l,receive)==3750,"Brief full service cannot release the car"))
        .thenWaitUntil(()->t.assertTrue(dock(l,receive).state()==ShuttleDockEntity.State.PARTIAL&&cargo[0].volume()==2000
                &&battery(l,receive)==3500,"One real departure cost and no water loss after four full checks"))
        .thenWaitUntil(()->t.assertTrue(at(start,cargo[0])&&cargo[0].volume()==2000&&stock(l,a)==reserve,"Two actual buckets returned to the source rail berth"))
        .thenExecute(()->addWater(t,a.inlet(),EAST,2000))
        .thenWaitUntil(()->t.assertTrue(at(end,cargo[0])&&cargo[0].volume()==4000&&dock(l,receive).state()==ShuttleDockEntity.State.FULL,
                "Same vehicle begins a new visit with four buckets at an already full receiver"))
        .thenExecuteAfter(73,()->{
            t.assertTrue(at(end,cargo[0])&&cargo[0].volume()==4000&&stock(l,b)==capacity&&battery(l,receive)==3500
                    &&battery(l,send)==2750&&stock(l,a)==reserve,"No delivery this visit: never launches a paid empty circuit");
            System.out.println("WATER_RECEIVER_RETURN_PASS actual 4B unloaded 2B, returned exact 2B; strict and broken receiver wait, paid one departure, next 4B visit did not cycle without delivery.");
            cargo[0].discard();for(var c:chunks)l.setChunkForced(c.x(),c.z(),false);
        }).thenSucceed();
    }
}
