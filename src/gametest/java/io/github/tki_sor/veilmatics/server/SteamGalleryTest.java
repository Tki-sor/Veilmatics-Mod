package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.simulation.Expansion;
import io.github.tki_sor.veilmatics.simulation.PressureBank;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class SteamGalleryTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"pressure_gallery");
    private static final BlockPos CORE=new BlockPos(5,2,5);
    @SubscribeEvent public static void functions(RegisterEvent e) {
        e.register(Registries.TEST_FUNCTION,r->r.register(ID,SteamGalleryTest::works));
    }
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e) {
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
                new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"workshop_test"),420,0,true)));
    }
    private static BlockPos at(int x,int y,int z) { return CORE.offset(x,y,z); }
    private static void shape(GameTestHelper t,boolean tall) {
        SteamReservoirLayouts.cells(tall).forEach((v,s)->{
            var p=CORE.offset(v);
            if (t.getBlockState(p).getBlock()!=s.getBlock()) t.setBlock(p,s);
        });
        VoxelPlant.refresh(t.getLevel(),t.absolutePos(CORE));
    }
    private static boolean dimensions(VoxelPlant.Snapshot s,int size,int pods) {
        return s.formed() && s.bounds().x()==size && s.bounds().y()==size && s.bounds().z()==size
                && s.count(SteamReservoirBlock.BANK)==pods;
    }
    private static void works(GameTestHelper t) {
        var world=t.getLevel();
        var boiler=CORE.west(3);
        var fuel=boiler.above();
        var water=boiler.west();
        t.setBlock(fuel,Blocks.BARREL);t.setBlock(water,Blocks.BARREL);
        var coal=t.getBlockEntity(fuel,BarrelBlockEntity.class);
        var pail=t.getBlockEntity(water,BarrelBlockEntity.class);
        coal.setItem(0,new ItemStack(Items.COAL,3));
        pail.setItem(0,new ItemStack(Items.WATER_BUCKET));
        pail.setItem(1,new ItemStack(Items.WATER_BUCKET));
        pail.setItem(2,new ItemStack(Items.WATER_BUCKET));
        shape(t,false);
        t.setBlock(CORE.west(2),STEAM_DUCT.get().defaultBlockState()
                .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WEST,true)
                .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.EAST,true));
        t.setBlock(boiler,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,EAST));
        var low=at(1,1,1);
        var bridge=at(2,0,1);
        var high=at(3,4,3);
        var hall=t.getBlockEntity(CORE,SteamGallery.class);
        var node=t.absolutePos(CORE);
        var ground=VoxelPlant.read(world,node);
        t.assertTrue(dimensions(ground,3,1),"first open 3×3×3 does not form");
        var groundPod=t.getBlockEntity(low,SteamGallery.class);
        t.assertValueEqual(groundPod.bank.strokes(),0,"no precharge");
        t.startSequence().thenWaitUntil(()->{
            t.assertValueEqual(groundPod.bank.energyJ(),Expansion.BATCH_J,"fill from one paid boiler fire");
        }).thenExecute(()->{
            t.assertValueEqual(coal.getItem(0).getCount(),2,"one physical coal gone");
            t.assertTrue(pail.getItem(0).is(Items.BUCKET),"one physical bucket returned");
            t.assertTrue(groundPod.bank.canCondense(),"wet origin kept");
            t.assertTrue(t.getBlockState(low).getValue(SteamReservoirBlock.Pod.PRESSURIZED),"visible true charge");
            var in=t.absolutePos(CORE.west());
            t.assertTrue(SteamGallery.offer(world,in,WEST,true)==SteamMain.Admission.NONE,"inlet cannot be used in reverse");
            shape(t,true);
            t.assertTrue(dimensions(VoxelPlant.read(world,node),5,3),"same core extends into freeform 5×5×5");
            t.assertTrue(t.getBlockState(at(2,1,2)).isAir(),"passage stays open");
        }).thenWaitUntil(()->{
            var things=VoxelPlant.read(world,node);
            t.assertValueEqual(hall.stats(world,things).energy(),3*Expansion.BATCH_J,"three real chambers, paid not borrowed");
        }).thenExecute(()->{
            t.assertTrue(coal.isEmpty(),"exactly three coal charged");
            t.assertTrue(pail.getItem(0).is(Items.BUCKET)&&pail.getItem(1).is(Items.BUCKET)
                    &&pail.getItem(2).is(Items.BUCKET),"exactly three buckets charged");
            t.setBlock(CORE.west(2),Blocks.AIR);
            t.setBlock(bridge,Blocks.AIR);
            var isolated=t.getBlockEntity(high,SteamGallery.class);
            t.assertTrue(!VoxelPlant.read(world,t.absolutePos(high)).formed() && isolated.bank.energyJ()==Expansion.BATCH_J,
                    "detached upper vessels retain their own charge");
            t.assertValueEqual(hall.stats(world,VoxelPlant.read(world,node)).energy(),Expansion.BATCH_J,"does not borrow isolated stock");
            // No NBT rewrites before the split. Reattach real structure and
            // repaint from the world; don't give the reservoir a refill.
            t.setBlock(bridge,PLANT_FRAME.get());
            var active=VoxelPlant.refresh(world,node);
            t.assertValueEqual(hall.stats(world,active).energy(),3*Expansion.BATCH_J,"same charge after reconnect");
            var a=SteamMain.select(world,t.absolutePos(CORE.north(2)),SOUTH);
            var top=t.absolutePos(at(2,4,2));
            var b=SteamMain.select(world,top.above(),DOWN);
            t.assertTrue(a.stroke(world,false)==SteamMain.Admission.WET && b.stroke(world,false)==SteamMain.Admission.WET,
                    "preview on two outward feeds sees the same genuine grade");
            t.assertValueEqual(hall.stats(world,active).energy(),3*Expansion.BATCH_J,"previews paid nothing");
            t.assertTrue(a.stroke(world,true)==SteamMain.Admission.WET && b.stroke(world,true)==SteamMain.Admission.WET,
                    "lower and upper real face deliveries both out");
            t.assertValueEqual(hall.stats(world,active).energy(),3*Expansion.BATCH_J-2*Expansion.EXPANDED_J,
                    "two real drains debit exactly two strokes");
            // Existing engine taps the lower outlet. It must still work after
            // the boiler is physically out of the local steam circuit.
            t.setBlock(CORE.north(2),STEAM_DUCT.get().defaultBlockState()
                    .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.NORTH,true)
                    .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.SOUTH,true));
            t.setBlock(CORE.north(3),IMPULSE_TURBINE.get().defaultBlockState().setValue(ImpulseTurbineBlock.FACING,NORTH));
            t.setBlock(CORE.north(4),ELECTRIC_MOTOR.get().defaultBlockState().setValue(ElectricMotorBlock.FACING,NORTH));
        }).thenExecuteAfter(PressureBank.RECOVERY_TICKS,()->{
            int used = PowerCableBlock.transfer(world,t.absolutePos(CORE.north(4)),SOUTH,4000,4000,true);
            t.assertValueEqual(used,4000,"existing turbine ran on stored steam through the actual pipe");
            t.assertValueEqual(hall.stats(world,VoxelPlant.read(world,node)).energy(),3*Expansion.BATCH_J-3*Expansion.EXPANDED_J,
                    "machine debited one paid admission");
            System.out.println("PRESSURE_GALLERY_PASS three real boiler batches, crooked five-storey wings, isolated storage and two steam mains");
        }).thenSucceed();
    }
}
