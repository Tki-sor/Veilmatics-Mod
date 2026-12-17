package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class WarehouseYardTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"warehouse_real_parcels");
    @SubscribeEvent public static void functions(RegisterEvent e){
        e.register(Registries.TEST_FUNCTION,r->r.register(ID,WarehouseYardTest::run));
    }
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){
        var env=e.registerEnvironment(ID);
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
                new TestData<>(env,Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"workshop_test"),1300,0,true)));
    }
    private static void belt(GameTestHelper h,BlockPos p,Direction d){
        h.setBlock(p.below(),Blocks.STONE);
        h.setBlock(p,BELT.get().defaultBlockState().setValue(TransportBlock.FACING,d));
    }
    private static BarrelBlockEntity bin(GameTestHelper h,BlockPos p){
        h.setBlock(p,Blocks.BARREL);
        return h.getBlockEntity(p,BarrelBlockEntity.class);
    }
    private static WarehouseGate gate(GameTestHelper h,BlockPos p,Direction side,boolean output,Item filter){
        h.setBlock(p,WAREHOUSE_PORT.get().defaultBlockState().setValue(WarehouseBlock.Port.FACING,side)
                .setValue(WarehouseBlock.Port.OUTLET,output));
        var head=h.getBlockEntity(p,WarehouseGate.class);
        head.sample(filter);
        return head;
    }
    private static int joules(GameTestHelper h,BlockPos p){return EnergyBuffer.storedJ(h.getLevel(),h.absolutePos(p),h.getBlockState(p));}

    private static void run(GameTestHelper h){
        var l=h.getLevel();var p=new BlockPos(3,2,5);var core=h.absolutePos(p);
        var input=p.north();var output=p.east(2);var storage=p.east();
        var feeder=bin(h,input.north(2));
        var gen=p.below().west();
        h.setBlock(gen,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,Direction.EAST)
                .setValue(SteamGeneratorBlock.CHARGE,7));
        h.setBlock(p.below(),Blocks.AIR);
        belt(h,input.north(),Direction.SOUTH);
        belt(h,output.east(),Direction.EAST);
        h.setBlock(output.east(2),Blocks.STONE);
        h.setBlock(p,WAREHOUSE_CONTROLLER.get());
        h.setBlock(storage,WAREHOUSE_BAY.get());
        gate(h,input,Direction.NORTH,false,Items.AIR);
        gate(h,output,Direction.EAST,true,Items.COPPER_INGOT);
        for(int i=0;i<3;i++)h.setBlock(p.south().above(i),PLANT_FRAME.get());
        var small=VoxelPlant.refresh(l,core);
        h.assertTrue(small.formed()&&small.bounds().x()==3&&small.bounds().y()==3&&small.bounds().z()==3,"A 3³ dock formed");
        feeder.setItem(0,new ItemStack(Items.COPPER_INGOT,6));
        feeder.setItem(1,new ItemStack(IRON_PLATE.get(),3));
        h.startSequence().thenExecuteAfter(60,()->{
            var rack=h.getBlockEntity(storage,WarehouseStock.class);
            h.assertTrue(!h.getBlockEntity(input,WarehouseGate.class).empty()&&rack.isEmpty()&&joules(h,gen)==28000,
                    "No power: only one real parcel waits at the gate and the shelf remains empty");
            h.setBlock(p.below(),POWER_CABLE.get());
        }).thenWaitUntil(()->{
            var rack=h.getBlockEntity(storage,WarehouseStock.class);
            h.assertTrue(rack.countItem(Items.COPPER_INGOT)==4 && rack.countItem(IRON_PLATE.get())==3
                            &&!h.getBlockEntity(output,WarehouseGate.class).empty(),
                    "Blocked ribbon leaves first copper on belt, second at gate, four others and three plates in real bay");
        }).thenExecute(()->{
            // Actual connected stepped side wing with a second bay and an independent outlet.
            for(int i=2;i<4;i++)h.setBlock(p.south(i),PLANT_FRAME.get());
            for(int i=1;i<=4;i++)h.setBlock(p.south(3).east(i),PLANT_FRAME.get());
            var wing=p.south(3).east(4);
            h.setBlock(wing.above(),WAREHOUSE_BAY.get());
            for(int i=2;i<=4;i++)h.setBlock(wing.above(i),PLANT_FRAME.get());
            h.setBlock(wing.west().above(),WAREHOUSE_SHUTTLE.get());
            var upper=wing.above().north();
            gate(h,upper,Direction.NORTH,true,IRON_PLATE.get());
            bin(h,upper.north());
            bin(h,output.east(2));
            var expanded=VoxelPlant.refresh(l,core);
            h.assertTrue(expanded.formed()&&expanded.bounds().x()==5&&expanded.bounds().y()==5&&expanded.bounds().z()==5
                            &&expanded.count(WarehouseBlock.STORAGE)==2&&expanded.count(WarehouseBlock.DRIVE)==1,
                    "Independent 5³ stepped warehouse has two real inventory bays and a drive");
            h.assertTrue(l.isEmptyBlock(h.absolutePos(p.offset(2,2,2))),"Missing centre remains actual empty space");
        }).thenWaitUntil(()->{
            h.assertValueEqual(h.getBlockEntity(output.east(2),BarrelBlockEntity.class).countItem(Items.COPPER_INGOT),6,"Copper left by belt");
            h.assertValueEqual(h.getBlockEntity(p.offset(4,1,1),BarrelBlockEntity.class).countItem(IRON_PLATE.get()),3,"Plates left at the independent upper head");
        }).thenExecute(()->{
            h.assertTrue(feeder.isEmpty()&&h.getBlockEntity(storage,WarehouseStock.class).isEmpty()
                    &&h.getBlockEntity(p.offset(4,1,3),WarehouseStock.class).isEmpty(),"No hidden stock or duplicate output");
            h.assertValueEqual(joules(h,gen),23680,"9 real putaways and 9 picks at 240J each");
            System.out.println("VEIL_WAREHOUSE: same core 3x3x3 -> irregular 5x5x5; 27->54 real slots; 6 copper via belt and 3 plates through upper filtered port; stalled and restarted; 4.32 kJ paid");
        }).thenSucceed();
    }
}
