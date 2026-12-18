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
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class ShortTankDepartureTest {
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","short_liquid_freight");
    @SubscribeEvent static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,ShortTankDepartureTest::run));}
    @SubscribeEvent static void register(RegisterGameTestsEvent e){
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
            new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),850,0,true)));
    }
    private static ShuttleDockEntity dock(ServerLevel l,BlockPos p){return (ShuttleDockEntity)l.getBlockEntity(p);}
    private static int battery(ServerLevel l,BlockPos p){var bank=p.north(2);return EnergyBuffer.storedJ(l,bank,l.getBlockState(bank));}
    private static int stock(ServerLevel l,BlockPos p){return ((WaterworksEntity)l.getBlockEntity(p)).volume();}
    private static void stand(GameTestHelper h,BlockPos p,Direction facing,int order,boolean dryPartial){
        var l=h.getLevel();l.setBlockAndUpdate(p,SHUTTLE_DOCK.get().defaultBlockState().setValue(ShuttleDockBlock.FACING,facing));
        h.assertTrue(dock(l,p).prime(order,dryPartial,Items.WATER_BUCKET),"Normal accepted water order");
        l.setBlockAndUpdate(p.north(),POWER_CABLE.get().defaultBlockState());
        var power=p.north(2);l.setBlockAndUpdate(power,POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,SOUTH));
        h.assertTrue(EnergyBuffer.storeJ(l,power,l.getBlockState(power),3000),"Actual terminal power budget");
    }
    static void run(GameTestHelper h){
        var l=h.getLevel();var p=h.absolutePos(new BlockPos(4,0,4)).atY(208).east(17);var q=p.west(16).north();
        var a=VesselLayouts.choose(p,5);var b=VesselLayouts.choose(q,3);
        var send=a.lowOutlet().west();var receive=b.inlet().east();var start=send.west();var end=receive.east();
        var baseReserve=a.courses().below16(a.lowOutlet().getY()*16+8);var load=new RailTankCart[1];
        var pinned=new ArrayList<ChunkPos>();
        for(int x=(q.getX()-3)>>4;x<=(p.getX()+6)>>4;x++)for(int z=(q.getZ()-4)>>4;z<=(p.getZ()+6)>>4;z++)
            if(l.setChunkForced(x,z,true))pinned.add(new ChunkPos(x,z));
        h.startSequence().thenWaitUntil(()->{
            for(var c:pinned)h.assertTrue(MechanicalPressBlock.active(l,new BlockPos(c.x()*16+8,208,c.z()*16+8)),"The actual rail route and mechanical utilities are ticking");
        }).thenExecute(()->{
            a.cells().forEach(l::setBlockAndUpdate);b.cells().forEach(l::setBlockAndUpdate);
            h.assertTrue(VoxelPlant.refresh(l,a.core()).formed()&&VoxelPlant.refresh(l,b.core()).formed(),"Real unequal tank shapes");
            stand(h,send,WEST,3,true); // Existing legacy dry-cart flexibility must not change strict wet behavior.
            stand(h,receive,EAST,0,false);
            for(int x=end.getX();x<=start.getX();x++){
                var rail=new BlockPos(x,start.getY(),start.getZ());
                var boost=x!=end.getX()&&x!=start.getX()&&Math.floorMod(x-start.getX(),5)==3;
                l.setBlockAndUpdate(rail.below(),(boost?Blocks.REDSTONE_BLOCK:Blocks.POLISHED_ANDESITE).defaultBlockState());
                l.setBlockAndUpdate(rail,boost?Blocks.POWERED_RAIL.defaultBlockState().setValue(PoweredRailBlock.SHAPE,RailShape.EAST_WEST).setValue(PoweredRailBlock.POWERED,true)
                  :Blocks.RAIL.defaultBlockState().setValue(RailBlock.SHAPE,RailShape.EAST_WEST));
            }
            var tank=RAIL_TANK_CART.get().create(l,EntitySpawnReason.SPAWN_ITEM_USE);
            h.assertTrue(tank!=null,"Registered physical tanker");
            tank.setInitialPos(start.getX()+.5,start.getY()+RailTankItem.railHeight(l.getBlockState(start)),start.getZ()+.5);
            h.assertTrue(l.addFreshEntity(tank),"Actual empty tank car");load[0]=tank;
            dock(l,send).toggleReturn(l);
            h.assertTrue(dock(l,send).dispatchSettings()==3,"Explicit separate wet dispatch preference");
        }).thenExecuteAfter(54,()->{
            h.assertTrue(load[0].volume()==0&&battery(l,send)==3000&&load[0].position().distanceToSqr(Vec3.atBottomCenterOf(start))<.8,
                    "Even opted-in, an empty tanker did not cycle or consume power");
            dock(l,send).toggleReturn(l);
            h.assertValueEqual(dock(l,send).dispatchSettings(),1,"Dry preference alone cannot affect the wet default");
            var inlet=l.getCapability(Capabilities.Fluid.BLOCK,a.inlet(),EAST);
            h.assertTrue(inlet!=null,"Actual source waterworks inlet capability");
            try(var tx=Transaction.openRoot()){
                h.assertValueEqual(inlet.insert(0,FluidResource.of(Fluids.WATER),baseReserve+2000,tx),
                    baseReserve+2000,"A real supply with only two accessible buckets");
                tx.commit();
            }
        }).thenWaitUntil(()->h.assertValueEqual(load[0].volume(),2000,"Exactly one physical loading stroke"))
        .thenExecuteAfter(58,()->{
            h.assertTrue(load[0].position().distanceToSqr(Vec3.atBottomCenterOf(start))<.8&&battery(l,send)==2750
                &&stock(l,a.core())==baseReserve&&stock(l,b.core())==0,"Strict default stays below the requested four buckets even if the old item setting is permissive");
            dock(l,send).toggleReturn(l);
            var port=a.lowOutlet();l.setBlockAndUpdate(port,l.getBlockState(port).setValue(WaterworksBlock.Port.FACING,NORTH));
        }).thenExecuteAfter(53,()->{
            h.assertTrue(dock(l,send).state()==ShuttleDockEntity.State.TANK_PIPE&&battery(l,send)==2750
                &&load[0].volume()==2000,"A disconnected outlet is not a brief or empty water supply");
            var port=a.lowOutlet();l.setBlockAndUpdate(port,l.getBlockState(port).setValue(WaterworksBlock.Port.FACING,WEST));
        }).thenExecuteAfter(20,()->{
            h.assertTrue(load[0].position().distanceToSqr(Vec3.atBottomCenterOf(start))<.8&&battery(l,send)==2750,
                "A transient dry stroke cannot cause an immediate paid departure");
        }).thenWaitUntil(()->h.assertTrue(dock(l,send).state()==ShuttleDockEntity.State.PARTIAL&&load[0].volume()==2000
                       &&battery(l,send)==2500,"Four actual empty quotes launch the physically loaded short batch using exactly one departure charge"))
        .thenWaitUntil(()->{
            h.assertTrue(stock(l,b.core())==2000&&load[0].volume()==0&&battery(l,receive)==2500
                    &&load[0].position().distanceToSqr(Vec3.atBottomCenterOf(end))>4,"Destination transfers the entire real partial load, then sends the genuine empty vehicle back");
        }).thenExecute(()->{
            System.out.println("SHORT_LIQUID_PASS strict4B stayed with 2B; opt-in stayed empty and disconnected; waited for dry windows; 2B crossed actual rail at 500J each stop.");
            load[0].discard();
            for(var c:pinned)l.setChunkForced(c.x(),c.z(),false);
        }).thenSucceed();
    }
}
