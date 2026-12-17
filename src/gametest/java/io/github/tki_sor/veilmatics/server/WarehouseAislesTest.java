package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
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

@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class WarehouseAislesTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"parallel_warehouse_aisles");
    @SubscribeEvent public static void functions(RegisterEvent e){
        e.register(Registries.TEST_FUNCTION,r->r.register(ID,WarehouseAislesTest::work));
    }
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){
        var env=e.registerEnvironment(ID);
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
                new TestData<>(env,Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"workshop_test"),500,0,true)));
    }
    private static void work(GameTestHelper h){
        var l=h.getLevel();var base=new BlockPos(3,2,3);
        for(int x=0;x<5;x++)for(int z=0;z<5;z++)h.setBlock(base.offset(x,0,z),PLANT_FRAME.get());
        var core=base.east(2);
        h.setBlock(core,WAREHOUSE_CONTROLLER.get());
        var cable=core.north();var battery=cable.north();
        h.setBlock(cable,POWER_CABLE.get());
        h.setBlock(battery,POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,Direction.SOUTH));
        h.assertTrue(EnergyBuffer.storeJ(l,h.absolutePos(battery),h.getBlockState(battery),5000),"Finite real power through a cable");
        var ia=base.offset(1,1,0);var ib=base.offset(3,1,0);
        var rail=WAREHOUSE_TRACK.get().defaultBlockState().setValue(WarehouseBlock.Track.AXIS,Direction.Axis.Z);
        var gate=WAREHOUSE_PORT.get().defaultBlockState();
        for(var p:new BlockPos[]{ia,ib}){
            h.setBlock(p,gate.setValue(WarehouseBlock.Port.FACING,Direction.NORTH));
            h.setBlock(p.south(),rail);h.setBlock(p.south(2),WAREHOUSE_SHUTTLE.get());h.setBlock(p.south(3),rail);
            h.setBlock(p.south(4),gate.setValue(WarehouseBlock.Port.FACING,Direction.SOUTH).setValue(WarehouseBlock.Port.OUTLET,true));
            h.setBlock(p.north(),Blocks.BARREL);h.setBlock(p.south(5),Blocks.BARREL);
        }
        h.setBlock(ia.west().south(2),WAREHOUSE_BAY.get());
        h.setBlock(ib.east().south(2),WAREHOUSE_BAY.get());
        for(var d:new BlockPos[]{base.offset(0,1,4),base.offset(2,1,4),base.offset(0,2,4),base.offset(0,3,4)})
            h.setBlock(d,PLANT_FRAME.get());
        var shape=VoxelPlant.refresh(l,h.absolutePos(core));
        h.assertTrue(shape.formed()&&shape.bounds().x()==5&&shape.bounds().y()==4&&shape.bounds().z()==5,
                "One irregular warehouse around two physical routes");
        var a=h.getBlockEntity(ia,WarehouseGate.class);var b=h.getBlockEntity(ib,WarehouseGate.class);
        var rawA=h.getBlockEntity(ia.north(),BarrelBlockEntity.class);var rawB=h.getBlockEntity(ib.north(),BarrelBlockEntity.class);
        var binA=h.getBlockEntity(ia.south(5),BarrelBlockEntity.class);var binB=h.getBlockEntity(ib.south(5),BarrelBlockEntity.class);
        rawA.setItem(0,new ItemStack(Items.COPPER_INGOT,2));rawB.setItem(0,new ItemStack(IRON_PLATE.get(),2));
        h.startSequence().thenWaitUntil(()->{
            h.assertTrue(a.journey()!=null&&b.journey()!=null,"Two genuine, independently paid simultaneous lifts");
            h.assertTrue(a.journey().since()==b.journey().since(),"Two tracks share a service window, not a single global transfer");
        }).thenExecute(()->{
            h.setBlock(ia.south(),Blocks.AIR);VoxelPlant.refresh(l,h.absolutePos(core));
            h.assertTrue(WarehouseDispatch.strandedGate(l,h.absolutePos(ia)),"Broken physical route diagnoses the disconnected gate");
            h.assertTrue(!WarehouseDispatch.strandedGate(l,h.absolutePos(ib)),"Busy parallel route does not report a broken aisle");
        }).thenExecuteAfter(100,()->{
            h.assertValueEqual(binA.countItem(Items.COPPER_INGOT),0,"A gap is a real break");
            h.assertValueEqual(rawA.countItem(Items.COPPER_INGOT),1,"Do not start another job on the cut route");
            h.assertTrue(a.journey()!=null&&!a.advertised()&&a.offer().is(Items.COPPER_INGOT),"One paid copper parcel remains safely held");
            h.assertValueEqual(binB.countItem(IRON_PLATE.get()),2,"Other aisle still delivers both plates");
            h.assertValueEqual(EnergyBuffer.storedJ(l,h.absolutePos(battery),h.getBlockState(battery)),3800,"Only one held and four completed legs were paid");
            h.setBlock(ia.south(),rail);VoxelPlant.refresh(l,h.absolutePos(core));
            h.assertTrue(!WarehouseDispatch.strandedGate(l,h.absolutePos(ia)),"Connecting the real rail clears the warning");
        }).thenWaitUntil(()->h.assertValueEqual(binA.countItem(Items.COPPER_INGOT),2,"Both copper parcels arrive when the track is real again"))
          .thenExecute(()->{
            h.assertTrue(a.journey()==null&&b.journey()==null&&rawA.isEmpty()&&rawB.isEmpty()
                    &&binA.countItem(IRON_PLATE.get())==0&&binB.countItem(Items.COPPER_INGOT)==0,"No loss, mixed delivery, or phantom stock");
            h.assertValueEqual(EnergyBuffer.storedJ(l,h.absolutePos(battery),h.getBlockState(battery)),3080,"Eight 240J legs, without double-charging the cut route");
            System.out.println("VEIL_WAREHOUSE_AISLES: 5x4x5, 2 simultaneous paid trolleys, actual cut and restart, 2 copper and 2 plates, 1920 J.");
        }).thenSucceed();
    }
}
