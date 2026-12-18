package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class WarehouseReservedShelfTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","shared_shelf_reserved_capacity");

    @SubscribeEvent static void functions(RegisterEvent e) {
        e.register(Registries.TEST_FUNCTION,r->r.register(ID,WarehouseReservedShelfTest::work));
    }
    @SubscribeEvent static void tests(RegisterGameTestsEvent e) {
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
                new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),700,0,true)));
    }

    private static void work(GameTestHelper h) {
        var l=h.getLevel();var base=new BlockPos(3,2,3);
        for(int x=0;x<5;x++)for(int z=0;z<5;z++)h.setBlock(base.offset(x,0,z),PLANT_FRAME.get());
        var core=base.east(2);var ax=h.absolutePos(core);
        h.setBlock(core,WAREHOUSE_CONTROLLER.get());
        var cable=core.north();var battery=cable.north();var dc=h.absolutePos(battery);
        h.setBlock(cable,POWER_CABLE.get());
        h.setBlock(battery,POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,SOUTH));
        h.assertTrue(EnergyBuffer.storeJ(l,dc,h.getBlockState(battery),3000),"Finite battery on the genuine warehouse bus");

        var ia=base.offset(1,1,0);var ib=base.offset(3,1,0);
        var rail=WAREHOUSE_TRACK.get().defaultBlockState().setValue(WarehouseBlock.Track.AXIS,Direction.Axis.Z);
        var gate=WAREHOUSE_PORT.get().defaultBlockState();
        for(var p:new BlockPos[]{ia,ib}){
            h.setBlock(p,gate.setValue(WarehouseBlock.Port.FACING,NORTH));
            h.setBlock(p.south(),rail);
            h.setBlock(p.south(2),WAREHOUSE_SHUTTLE.get());
            h.setBlock(p.south(3),rail);
            h.setBlock(p.south(4),gate.setValue(WarehouseBlock.Port.FACING,SOUTH).setValue(WarehouseBlock.Port.OUTLET,true));
            h.setBlock(p.north(),Blocks.BARREL);h.setBlock(p.south(5),Blocks.BARREL);
            h.getBlockEntity(p.south(4),WarehouseGate.class).sample(Items.GOLD_INGOT);
        }
        var a=h.getBlockEntity(ia,WarehouseGate.class);var b=h.getBlockEntity(ib,WarehouseGate.class);
        var rawA=h.getBlockEntity(ia.north(),BarrelBlockEntity.class);var rawB=h.getBlockEntity(ib.north(),BarrelBlockEntity.class);
        var centre=base.offset(2,1,2);
        var sideA=centre.west(2);
        var sideB=centre.east(2);
        for(var p:new BlockPos[]{centre,sideA,sideB}) h.setBlock(p,WAREHOUSE_BAY.get());
        var main=h.getBlockEntity(centre,WarehouseStock.class);
        var left=h.getBlockEntity(sideA,WarehouseStock.class);var right=h.getBlockEntity(sideB,WarehouseStock.class);
        int nearFull=main.getContainerSize()-1;
        for(int slot=0;slot<nearFull;slot++)main.setItem(slot,new ItemStack(Items.COBBLESTONE,64));
        main.setItem(nearFull,new ItemStack(Items.COPPER_INGOT,63));
        var full=VoxelPlant.refresh(l,ax);
        h.assertTrue(full.formed(),"One working formed volume with two independent physical rails and the shared middle bay");
        rawA.setItem(0,Items.COPPER_INGOT.getDefaultInstance());
        rawB.setItem(0,Items.COPPER_INGOT.getDefaultInstance());

        h.startSequence().thenWaitUntil(()->{
            h.assertTrue(a.journey()!=null && b.journey()!=null,"Two paid carts must be travelling together");
            h.assertValueEqual(a.journey().since(),b.journey().since(),"Same deployment window");
            h.assertTrue(!a.journey().shelf().equals(b.journey().shelf()),"A last slot cannot be sold to two separate aisles");
            h.assertTrue(a.journey().shelf().equals(h.absolutePos(centre))||b.journey().shelf().equals(h.absolutePos(centre)),
                    "One real cart still reserves the matching 63-stack");
            h.assertValueEqual(main.countItem(Items.COPPER_INGOT),63,"Reservations are not displayed as stock");
            h.assertValueEqual(left.countItem(Items.COPPER_INGOT)+right.countItem(Items.COPPER_INGOT),0,"Both actual items are still carried");
        }).thenWaitUntil(()->{
            h.assertValueEqual(main.countItem(Items.COPPER_INGOT),64,"One actual item finishes the shared stack");
            h.assertValueEqual(left.countItem(Items.COPPER_INGOT)+right.countItem(Items.COPPER_INGOT),1,"Fallback physically completes instead of blocking another aisle");
        }).thenExecute(()->{
            main.removeItem(nearFull,1);
            rawA.setItem(0,Items.COPPER_INGOT.getDefaultInstance());
        }).thenWaitUntil(()->{
            h.assertTrue(a.journey()!=null&&a.journey().shelf().equals(h.absolutePos(centre)),"Real paid return to the opened middle slot");
        }).thenExecute(()->{
            h.setBlock(ia.south(),Blocks.AIR);VoxelPlant.refresh(l,ax);
            rawB.setItem(0,Items.COPPER_INGOT.getDefaultInstance());
        }).thenWaitUntil(()->{
            h.assertTrue(a.journey()!=null&&!a.advertised()&&a.offer().is(Items.COPPER_INGOT),"Paused physical cart keeps its purchased parcel");
            h.assertTrue(b.journey()!=null&&b.journey().shelf().equals(h.absolutePos(sideB)),"Other path avoids the space held by the first cart despite the cut");
        }).thenWaitUntil(()->{
            h.assertValueEqual(left.countItem(Items.COPPER_INGOT)+right.countItem(Items.COPPER_INGOT),2,"Two physical fallback arrivals");
        }).thenExecute(()->{
            h.assertValueEqual(main.countItem(Items.COPPER_INGOT),63,"The missing track did not credit phantom stock");
            h.setBlock(ia.south(),rail);VoxelPlant.refresh(l,ax);
        }).thenWaitUntil(()->h.assertValueEqual(main.countItem(Items.COPPER_INGOT),64,"The held parcel actually arrives after reconnecting"))
          .thenExecute(()->{
              h.assertTrue(a.empty()&&b.empty()&&rawA.isEmpty()&&rawB.isEmpty(),"No duplicate, parked unpaid item or destroyed parcel");
              h.assertValueEqual(EnergyBuffer.storedJ(l,dc,h.getBlockState(battery)),2040,"Four genuine transport jobs at 240 J, no duplicate restart charge");
              System.out.println("WAREHOUSE_SHELF_COMMIT_PASS: two live rails quoted one last slot, chose true alternative without deadlock; cut paid cart kept its reservation, fallback delivered, and reconnect finished all four real parcels with 960J.");
          }).thenSucceed();
    }
}
