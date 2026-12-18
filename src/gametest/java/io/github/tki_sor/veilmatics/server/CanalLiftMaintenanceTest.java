package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class CanalLiftMaintenanceTest{
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","freight_lock_service_return");
    @SubscribeEvent public static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,CanalLiftMaintenanceTest::run));}
    @SubscribeEvent public static void cases(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
        new TestData<>(e.registerEnvironment(ID),Level.OVERWORLD,Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1700,0,true,Rotation.NONE,false,1,1,true,2)));}
    static void run(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(9,10,8));var rig=CanalLiftTest.build(l,p,false);
        var actor=new net.neoforged.neoforge.common.util.FakePlayer(l,new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(),"dockwright"));
        actor.setPos(net.minecraft.world.phys.Vec3.atBottomCenterOf(rig.core().north()));actor.setShiftKeyDown(true);
        WorkshopReach.update(actor.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.BLOCK_INTERACTION_RANGE),true);
        t.startSequence().thenWaitUntil(()->t.assertTrue(PowerCableBlock.activePosition(l,rig.core()),"live factory chunk"))
        .thenExecute(()->t.assertValueEqual(AqueductGameTest.fill(l,rig.faucet(),WEST,1000,true),1000,"finite water for only half the journey"))
        .thenWaitUntil(()->t.assertTrue(rig.lift(l).water()==1000&&rig.lift(l).cargo().getCount()==4,"four real ingots stranded halfway"))
        .thenExecute(()->{
            var guide=p.north().above();CanalLiftTest.put(l,guide,Blocks.AIR.defaultBlockState());VoxelPlant.refresh(l,rig.core());
            CanalLiftTest.put(l,rig.channel(),Blocks.STONE.defaultBlockState());CanalLiftTest.put(l,rig.bin(),Blocks.STONE.defaultBlockState());
            var v=net.minecraft.world.phys.Vec3.atCenterOf(rig.core());
            l.getBlockState(rig.core()).useWithoutItem(l,actor,new net.minecraft.world.phys.BlockHitResult(v,NORTH,rig.core(),false));
            var lock=rig.lift(l);t.assertTrue(lock.status().getString().contains("original lower")||lock.status().getString().contains("原来的下水闸"),"survival hand requested maintenance even though original middle guide removed: "+lock.status().getString());
            var saved=BlockEntity.loadStatic(rig.core(),l.getBlockState(rig.core()),lock.saveWithFullMetadata(l.registryAccess()),l.registryAccess());
            t.assertTrue(saved instanceof CanalLockEntity,"saved physical lock");l.removeBlockEntity(rig.core());l.setBlockEntity(saved);
        }).thenIdle(35).thenExecute(()->{
            t.assertTrue(rig.lift(l).water()==1000&&rig.lift(l).cargo().getCount()==4&&rig.items(l,rig.received())==0,"blocked drain saved cargo and exact water after reload");
            AqueductGameTest.bed(l,rig.channel(),WEST);
        }).thenWaitUntil(()->t.assertTrue(rig.lift(l).water()==0&&rig.remainder(l)==1000,"only the actual old lower channel empties the deck"))
        .thenExecute(()->{
            t.assertTrue(rig.lift(l).cargo().getCount()==4&&rig.items(l,rig.received())==0,"deck touches bottom before handback; missing lower chest holds all freight");
            CanalLiftTest.put(l,rig.bin(),Blocks.BARREL.defaultBlockState());
        }).thenWaitUntil(()->t.assertTrue(rig.items(l,rig.bin())==4&&rig.lift(l).cargo().isEmpty(),"actual original landing receives entire load once"))
        .thenExecute(()->{t.assertTrue(rig.remainder(l)==1000&&rig.source(l)==0&&rig.items(l,rig.received())==0,"all finite water and freight conserved");
            System.out.println("LOCK_MAINTENANCE_PASS originalLower=4 originalUpper=0 paidWater=1000 returnedWater=1000 reload=true missingRail=true blockedDrain=true blockedBerth=true");t.succeed();});
    }
}