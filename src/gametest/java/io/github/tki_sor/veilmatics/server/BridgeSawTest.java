package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import static io.github.tki_sor.veilmatics.server.DressingYardTest.*;
import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.UUID;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class BridgeSawTest{
    private static final Identifier ID=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"stone_bridge_single_blade");
    @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,BridgeSawTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(
        e.registerEnvironment(ID),Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"workshop_test"),950,0,true)));}
    static void run(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(2,2,5));var a=p.east();var b=p.east(4);var home=a.above(2);
        place(l,p,DRESSING_MOTOR.get());for(var f:new BlockPos[]{p.above(),p.above(2),p.east(2),p.east(3)})place(l,f,PLANT_FRAME.get());
        bed(l,a,NORTH);bed(l,b,NORTH);
        l.setBlockAndUpdate(home,TRAVELLING_SAW.get().defaultBlockState().setValue(DressingMill.FACE,NORTH));
        var rail=SAW_RUNWAY.get().defaultBlockState().setValue(DressingBridge.Runway.AXIS,Direction.Axis.X);
        for(int i=1;i<=3;i++)l.setBlockAndUpdate(home.east(i),rail);
        for(var f:new BlockPos[]{a.north(),a.south(),b.north(),b.south()})place(l,f,Blocks.BARREL);
        var rawA=(Container)l.getBlockEntity(a.south());var rawB=(Container)l.getBlockEntity(b.south());
        var outA=(Container)l.getBlockEntity(a.north());var outB=(Container)l.getBlockEntity(b.north());
        var head=(SawTrolley)l.getBlockEntity(home);var g=VoxelPlant.refresh(l,p);
        t.assertTrue(g.formed()&&DressingMill.fixed(g).isEmpty()&&DressingMill.stations(g).size()==2&&DressingBridge.discover(g).size()==1,"one physical travelling blade spans both open workstations");
        var actor=new FakePlayer(l,new GameProfile(UUID.randomUUID(),"mason"));select(l,a,actor,Items.STONE_BRICKS);select(l,b,actor,Items.SMOOTH_STONE_SLAB);
        rawB.setItem(0,new ItemStack(Items.SMOOTH_STONE));rawB.setChanged();place(l,home.east().below(),Blocks.COBBLESTONE);
        place(l,p.north(),POWER_CABLE.get());var boiler=p.north(2);
        l.setBlockAndUpdate(boiler,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,SOUTH).setValue(SteamGeneratorBlock.CHARGE,4));
        t.startSequence().thenExecuteAfter(45,()->{
            t.assertTrue(head.at()==0&&rawB.countItem(Items.SMOOTH_STONE)==1&&outB.isEmpty(),"blocked blade stays home and does not cut a distant tucked-away blank");
            t.assertValueEqual(EnergyBuffer.storedJ(l,boiler,l.getBlockState(boiler)),16000,"no payment for a blocked rail");
            place(l,home.east().below(),Blocks.AIR);
        }).thenWaitUntil(()->t.assertTrue(outB.countItem(Items.SMOOTH_STONE_SLAB)==2,"carriage travelled three real spaces then cut the upper-rail stone")).thenExecute(()->{
            t.assertValueEqual(head.at(),3,"blade is physically at the far bed");
            t.assertValueEqual(EnergyBuffer.storedJ(l,boiler,l.getBlockState(boiler)),14200,"three moves cost 600 J, one cut costs 1200 J");
            place(l,home.east(2),Blocks.AIR);VoxelPlant.refresh(l,p);rawA.setItem(0,new ItemStack(Items.STONE,2));rawA.setChanged();
        }).thenExecuteAfter(50,()->{
            t.assertTrue(head.at()==3&&rawA.countItem(Items.STONE)==2&&outA.isEmpty(),"detached far carriage is not teleported back or duplicated");
            t.assertValueEqual(EnergyBuffer.storedJ(l,boiler,l.getBlockState(boiler)),14200,"broken return track drains no energy");
            l.setBlockAndUpdate(home.east(2),rail);VoxelPlant.refresh(l,p);
        }).thenWaitUntil(()->t.assertTrue(outA.countItem(Items.STONE_BRICKS)==2,"after track repair the same blade returns, then cuts both near stones")).thenExecute(()->{
            t.assertTrue(head.at()==0&&rawA.isEmpty()&&rawB.isEmpty()&&outB.countItem(Items.SMOOTH_STONE_SLAB)==2,"one blade, conserved stocks and separate products");
            t.assertValueEqual(EnergyBuffer.storedJ(l,boiler,l.getBlockState(boiler)),11200,"six powered moves plus three actual stonecuts: 4800 J");
            System.out.println("VEIL_BRIDGE_SAW: one physical suspended blade, two separately selected saw benches, three player-built rail spans. Obstruction blocked travel for zero work. 3 paid moves to cut one smooth stone into 2 slabs; mid-rail removed with blade at far end prevented any remote cut or teleport. Repair, 3 paid return moves, cut two stone into 2 stone bricks. Total six moves/1200 J + three cuts/3600 J.");
        }).thenSucceed();
    }
}
