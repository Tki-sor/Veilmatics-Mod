package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

@EventBusSubscriber(modid="veilmatics")
public final class AqueductGameTest{
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","terraced_aqueduct");
    @SubscribeEvent public static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,AqueductGameTest::run));}
    @SubscribeEvent public static void cases(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
            new TestData<>(e.registerEnvironment(ID),Level.OVERWORLD,Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1100,0,true,Rotation.NONE,false,1,1,true,2)));}
    static void set(ServerLevel l,BlockPos p,BlockState s){l.setBlock(p,s,Block.UPDATE_ALL);}
    static void bed(ServerLevel l,BlockPos p,Direction d){set(l,p,AQUEDUCT.get().defaultBlockState().setValue(AqueductBlock.FACING,d));}
    static void pier(ServerLevel l,BlockPos p){set(l,p.below(3),Blocks.STONE.defaultBlockState());set(l,p.below(2),AQUEDUCT_PIER.get().defaultBlockState());set(l,p.below(),AQUEDUCT_PIER.get().defaultBlockState());}
    static BlockState port(Direction d,boolean out){return VESSEL_PORT.get().defaultBlockState().setValue(WaterworksBlock.Port.FACING,d).setValue(WaterworksBlock.Port.OUTLET,out);}
    static int fill(ServerLevel l,BlockPos p,Direction side,int mb,boolean commit){
        var t=l.getCapability(Capabilities.Fluid.BLOCK,p,side);if(t==null)return 0;
        try(var tx=Transaction.openRoot()){int n=t.insert(0,FluidResource.of(Fluids.WATER),mb,tx);if(commit)tx.commit();return n;}
    }
    static int water(ServerLevel l,BlockPos p){return ((WaterworksEntity)l.getBlockEntity(p)).volume();}
    static BlockPos tank(ServerLevel l,BlockPos mouth,Direction face){
        var core=mouth.relative(face.getOpposite());set(l,core,WATERWORKS_CORE.get().defaultBlockState());set(l,core.above(),VESSEL_CHAMBER.get().defaultBlockState());set(l,mouth,port(face,false));VoxelPlant.refresh(l,core);return core;
    }
    static void run(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(9,15,9));var banks=new ArrayList<ChunkPos>();
        for(int cx=(p.getX()-6)>>4;cx<=(p.getX()+11)>>4;cx++)for(int cz=(p.getZ()-5)>>4;cz<=(p.getZ()+9)>>4;cz++){if(l.setChunkForced(cx,cz,true))banks.add(new ChunkPos(cx,cz));l.getChunk(cx,cz);}
        var top=p.west(2);set(l,top,WATERWORKS_CORE.get().defaultBlockState());set(l,top.above(),VESSEL_CHAMBER.get().defaultBlockState());
        set(l,p.west(),port(EAST,true));set(l,top.west(),port(WEST,false));VoxelPlant.refresh(l,top);
        var lines=new ArrayList<BlockPos>();for(int x=0;x<=6;x++){var s=p.east(x);bed(l,s,EAST);lines.add(s);}pier(l,p);pier(l,p.east(6));
        var cross=p.east(3);var slider=cross.above();set(l,slider,AQUEDUCT_WEIR.get().defaultBlockState().setValue(AqueductBlock.FACING,SOUTH));set(l,slider.above(),Blocks.REDSTONE_BLOCK.defaultBlockState());
        var main=p.east(7).below();bed(l,main,EAST);pier(l,main);lines.add(main);var a=tank(l,main.east(),WEST);
        var q=cross.south().below();bed(l,q,SOUTH);pier(l,q);lines.add(q);var b=tank(l,q.south(),NORTH);
        var lev=p.north(3).above(2);bed(l,lev,EAST); // isolated, the nearest stone is five courses below
        t.assertTrue(!AqueductBlock.supported(l,lev),"an isolated hanging bed has no hydraulic service");
        t.assertValueEqual(fill(l,lev,WEST,1000,true),0,"no water enters the unsupported shelf");
        t.assertTrue(AqueductBlock.supported(l,cross),"the middle bed is held by real piers three cells away");
        int[] shut={0};
        t.startSequence().thenWaitUntil(()->t.assertTrue(PowerCableBlock.activePosition(l,cross),"waterway loaded")).thenExecute(()->{
            t.assertValueEqual(fill(l,top.west(),WEST,6500,false),6500,"raw source actually has room");t.assertValueEqual(water(l,top),0,"simulated fill does not pay water");
            t.assertValueEqual(fill(l,top.west(),WEST,6500,true),6500,"finite six and a half buckets paid once");
        }).thenWaitUntil(()->{
            t.assertTrue(water(l,a)>=175,"gravity from the high tank passed a six-course bridge into the low tank");
            t.assertValueEqual(water(l,b),0,"the installed redstone weir closes only the side channel");
            shut[0]=water(l,a);
        }).thenExecute(()->{
            set(l,slider.above(),Blocks.AIR.defaultBlockState());AqueductBlock.wake(l,cross,1);
        }).thenWaitUntil(()->{
            t.assertTrue(water(l,b)>=200,"real water reaches the lower branch after weir opens; no new source");
            t.assertTrue(water(l,a)>=shut[0],"main channel remained connected");
        }).thenExecute(()->{
            var end=p.east(6);set(l,end.below(),Blocks.AIR.defaultBlockState());t.assertTrue(!AqueductBlock.supported(l,end),"removing the actual far pier breaks the long unsupported span");
            var wet=(AqueductCell)l.getBlockEntity(end);int cargo=wet.stored();
            t.assertValueEqual(fill(l,end,NORTH,1000,true),0,"unsupported shelf cannot be supplied remotely");
            pier(l,end);t.assertValueEqual(wet.stored(),cargo,"repair retains real water rather than copying or deleting it");
            var up=lev.east().above();pier(l,lev);pier(l,up);bed(l,up,EAST);
            t.assertValueEqual(fill(l,lev,WEST,1000,true),1000,"separate low test bed receives a paid bucket");
        }).thenExecuteAfter(45,()->{
            int local=0;for(var s:lines)local+=((AqueductCell)l.getBlockEntity(s)).stored();
            t.assertValueEqual(water(l,top)+local+water(l,a)+water(l,b),6500,"source, every actual channel bed and both reservoirs must balance exactly");
            t.assertValueEqual(((AqueductCell)l.getBlockEntity(lev.east().above())).stored(),0,"unpowered open water never climbs");
            t.assertValueEqual(((AqueductCell)l.getBlockEntity(lev)).stored(),1000,"low bucket remains in the receiving shelf");
            t.assertTrue(AqueductBlock.plan(l.getBlockState(cross)).getValue(AqueductBlock.WATER)==0,"drawings cannot duplicate water level");
            System.out.println("AQUEDUCT_PASS upper="+water(l,top)+"mB inChannels="+local+"mB main="+water(l,a)+"mB branch="+water(l,b)+"mB total=6500mB closedBranch=0mB unsupported=0mB uphill=0mB");
            for(var c:banks)l.setChunkForced(c.x(),c.z(),false);
        }).thenSucceed();
    }
}
