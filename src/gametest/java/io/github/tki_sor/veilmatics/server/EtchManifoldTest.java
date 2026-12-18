package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class EtchManifoldTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","etch_manifold_actual_faces");
    @SubscribeEvent static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,EtchManifoldTest::run));}
    @SubscribeEvent static void tests(RegisterGameTestsEvent e){
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
                new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),250,0,true)));
    }
    private static BlockState tube(Direction... faces){
        int mask=0; for(var f:faces)mask|=1<<f.get3DDataValue();
        return ETCHING_MANIFOLD.get().defaultBlockState().setValue(EtchManifoldBlock.CHANNELS,mask);
    }

    private static void run(GameTestHelper t){
        var l=t.getLevel();var core=new BlockPos(6,5,6);var localBath=core.south();var inlet=localBath.west(2);
        var cross=localBath.west();var inletLeg=cross.below();var foot=localBath.below();var drain=foot.south();
        var root=t.absolutePos(core);var bath=t.absolutePos(localBath);var fresh=t.absolutePos(inlet);var used=t.absolutePos(drain);
        EtchingLayouts.cells(false).forEach((relative,state)->t.setBlock(core.offset(relative),state));
        t.setBlock(inlet,ETCHING_RINSE.get().defaultBlockState().setValue(EtchingPart.Port.FACING,WEST));
        t.setBlock(cross,tube(WEST,EAST,DOWN));
        t.setBlock(inletLeg,tube(UP));
        t.setBlock(foot,tube(UP,SOUTH));
        t.setBlock(drain,ETCHING_SETTLER.get().defaultBlockState().setValue(EtchingPart.Port.FACING,SOUTH));
        VoxelPlant.refresh(l,root);
        t.startSequence()
         .thenWaitUntil(()->t.assertTrue(VoxelPlant.read(l,root).formed(),"real wet gallery and return trap are formed"))
         .thenExecute(()->{
             var route=EtchManifoldRoutes.read(VoxelPlant.read(l,root));
             t.assertTrue(route.connectedSupply(fresh,bath)&&route.connectedReturn(bath,used),
                     "actual intake reaches bath and actual below trap reaches return while two adjacent sockets stay shut");
             t.assertTrue(route.ducts().get(t.absolutePos(cross))!=route.ducts().get(t.absolutePos(foot)),
                     "fresh and waste must remain separate despite a shared chassis");
             t.setBlock(inletLeg,tube(UP,EAST));
             t.setBlock(foot,tube(UP,SOUTH,WEST));
             VoxelPlant.refresh(l,root);
         }).thenExecute(()->{
             var route=EtchManifoldRoutes.read(VoxelPlant.read(l,root));
             var joined=route.ducts().get(t.absolutePos(cross));
             t.assertTrue(joined!=null&&joined.kind()==EtchManifoldRoutes.Kind.MIXED
                     &&!route.connectedSupply(fresh,bath)&&!route.connectedReturn(bath,used),
                     "the physical cross-connection now joins both ends; it can neither fill nor recover");
             t.setBlock(foot,tube(UP,SOUTH));
             VoxelPlant.refresh(l,root);
         }).thenExecute(()->{
             var separate=EtchManifoldRoutes.read(VoxelPlant.read(l,root));
             t.assertTrue(separate.connectedSupply(fresh,bath)&&separate.connectedReturn(bath,used),
                     "a single real closed side breaks the unwanted connection in both directions");
             t.setBlock(foot,Blocks.AIR);
             t.setBlock(drain,Blocks.AIR);
             t.setBlock(localBath.above(),tube(DOWN,SOUTH));
             t.setBlock(localBath.above().south(),ETCHING_SETTLER.get().defaultBlockState().setValue(EtchingPart.Port.FACING,SOUTH));
             VoxelPlant.refresh(l,root);
         }).thenExecute(()->{
             var replacement=EtchManifoldRoutes.read(VoxelPlant.read(l,root));
             var high=t.absolutePos(localBath.above().south());
             t.assertTrue(replacement.connectedSupply(fresh,bath)&&!replacement.connectedReturn(bath,high),
                     "a route from above a bath cannot act as a gravity drain");
             System.out.println("ETCH_MANIFOLD_FACES_PASS realFresh=true realBottomReturn=true mixedBlocked=true oneWayClosureBreaksBoth=true topDrain=false");
             t.succeed();
         });
    }
}
