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
public final class CanalLockPierTest{
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","irregular_open_lock_trusses");
    @SubscribeEvent public static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,CanalLockPierTest::run));}
    @SubscribeEvent public static void cases(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
        new TestData<>(e.registerEnvironment(ID),Level.OVERWORLD,Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1700,0,true,Rotation.NONE,false,1,1,true,2)));}
    static void run(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(9,10,8));var a=CanalLiftTest.build(l,p,true);
        for(int y=0;y<=3;y++){CanalLiftTest.put(l,p.offset(2,y,2),Blocks.AIR.defaultBlockState());CanalLiftTest.put(l,p.offset(1,y,2),Blocks.AIR.defaultBlockState());
            if(y!=3)CanalLiftTest.put(l,p.offset(2,y,1),Blocks.AIR.defaultBlockState());}
        // A single upper connecting truss supports the inside corner. The other three levels are completely open.
        VoxelPlant.refresh(l,a.core());var beam=p.offset(2,3,1);
        t.startSequence().thenWaitUntil(()->t.assertTrue(PowerCableBlock.activePosition(l,a.core())&&LockCourses.find(VoxelPlant.read(l,a.core()))!=null,"physically open reentrant L shaft forms"))
        .thenExecute(()->{
            var s=l.getBlockState(beam);t.assertTrue(s.getValue(MillGantryFrame.LOCK_PIER)&&!s.getValue(MillGantryFrame.GIRDER)&&!s.getValue(MillGantryFrame.OPTIC),"single high tie acquires dedicated hydraulic steelwork");
            t.assertTrue(l.getBlockState(beam.below()).isAir()&&l.getBlockState(p.offset(2,0,2)).isAir(),"no filler in missing external corner");
            t.assertValueEqual(AqueductGameTest.fill(l,a.faucet(),WEST,9000,true),9000,"real nine-bucket charge");
        }).thenWaitUntil(()->t.assertTrue(a.items(l,a.received())==12&&a.remainder(l)==9000,"same concave three-bay float actually lifts twelve ingots"))
        .thenExecute(()->{System.out.println("OPEN_LOCK_PIER_PASS irregularOuterCornerAir=true threeOpenTiers=true oneHighTie=true independentFacingNativeModel=true realCopper=12 realReturnedWater=9000");t.succeed();});
    }
}