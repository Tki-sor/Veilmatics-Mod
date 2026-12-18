package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.ReedTerraceTest.*;
import static net.minecraft.core.Direction.*;
import net.minecraft.core.*;import net.minecraft.resources.*;import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;import net.minecraft.gametest.framework.*;
import net.minecraft.world.Container;import net.minecraft.world.item.*;import net.minecraft.world.level.*;import net.minecraft.world.level.block.*;
import net.neoforged.bus.api.SubscribeEvent;import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class ClayWorksTest {
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","clay_wash_floor");
    @SubscribeEvent public static void funcs(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,ClayWorksTest::works));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Level.OVERWORLD,Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1300,0,true,Rotation.NONE,false,1,1,true,2)));}
    static int count(ServerLevel l,BlockPos p,Item item){return ((Container)l.getBlockEntity(p)).countItem(item);}
    static int stage(ServerLevel l,BlockPos p){return l.getBlockState(p).getValue(ClayWorks.STAGE);}
    static void works(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(6,9,7));var first=p.east();var corner=first.south();var lower=corner.below();var high=first.east().above();
        var hiOut=first.below();var loOut=lower.below();var belt=hiOut.north();var box1=belt.north();var box2=loOut.south();var blade=loOut.west();var raw=p.west();var water=p.north();
        var chunks=new java.util.ArrayList<ChunkPos>();for(int x=(p.getX()-3)>>4;x<=(p.getX()+6)>>4;x++)for(int z=(p.getZ()-4)>>4;z<=(p.getZ()+9)>>4;z++){if(l.setChunkForced(x,z,true))chunks.add(new ChunkPos(x,z));l.getChunk(x,z);}
        face(l,p,CLAY_WASHER.get(),EAST);for(var q:new BlockPos[]{first,corner,lower,high})bl(l,q,SETTLING_BED.get());
        face(l,hiOut,FILTER_PLATEN.get(),NORTH);face(l,loOut,FILTER_PLATEN.get(),SOUTH);
        face(l,high.below(),FILTER_PLATEN.get(),EAST);face(l,blade,CLAY_CUTTER.get(),EAST);
        put(l,belt,BELT.get().defaultBlockState().setValue(TransportBlock.FACING,NORTH));
        bl(l,box1,Blocks.BARREL);bl(l,box2,Blocks.BARREL);bl(l,raw,Blocks.BARREL);src(l,water,SOUTH);
        ((Container)l.getBlockEntity(raw)).setItem(0,new ItemStack(Items.DIRT,2));VoxelPlant.refresh(l,p);
        var s=VoxelPlant.read(l,p);var plan=ClayWashFloor.survey(ProcessBuffer.get(l,p,false),s);
        t.assertTrue(s.formed()&&s.count(ClayWorks.BED)==4&&plan.lines().size()==2&&plan.lines().stream().filter(ClayWashFloor.Line::split).count()==1,"geometry: upper unreachable bed not counted, actual descending corner and single crosscut installed");
        t.assertValueEqual(fund(l,water,NORTH,500),500,"finite water credited to aqueduct");
        t.startSequence().thenExecuteAfter(80,()->{
            t.assertTrue(count(l,raw,Items.DIRT)==2&&AqueductCell.at(l,water).stored()==500,"no real shaft means neither material nor water spent");
            for(int k=1;k<=3;k++)put(l,p.south(k),SHAFT.get().defaultBlockState().setValue(RotatedPillarBlock.AXIS,Direction.Axis.Z));
            shaft(l,p.south(3),SOUTH);
        }).thenWaitUntil(()->{
            t.assertTrue(count(l,box1,Items.CLAY)==1&&count(l,box2,Items.CLAY_BALL)==4,"both real packages reached their differently pitched exits; warehouse="+count(l,box1,Items.CLAY)+"/"+count(l,box2,Items.CLAY_BALL)+" input="+count(l,raw,Items.DIRT)+" water="+AqueductCell.at(l,water).stored()+" stages="+stage(l,first)+"/"+stage(l,lower));
        }).thenExecute(()->{
            t.assertTrue(count(l,raw,Items.DIRT)==0&&AqueductCell.at(l,water).stored()==0&&stage(l,high)==0,"no duplication or water above the feed lip");
            face(l,blade,CLAY_CUTTER.get(),WEST);VoxelPlant.refresh(l,p);
            t.assertTrue(ClayWashFloor.survey(ProcessBuffer.get(l,p,false),VoxelPlant.read(l,p)).lines().stream().noneMatch(ClayWashFloor.Line::split),"wrong-way cutter no longer divides a clay block");
            ((Container)l.getBlockEntity(raw)).setItem(0,new ItemStack(Items.DIRT));
            ((Container)l.getBlockEntity(raw)).setItem(1,new ItemStack(Items.MUD));
        }).thenWaitUntil(()->{
            t.assertTrue(count(l,box1,Items.CLAY)+count(l,box2,Items.CLAY)==2,"already-wet mud drains without creating process water; dry dirt is still waiting");
        }).thenExecute(()->{
            t.assertTrue(count(l,raw,Items.DIRT)==1&&count(l,raw,Items.MUD)==0&&count(l,box2,Items.CLAY_BALL)==4&&AqueductCell.at(l,water).stored()==0,"one correct input for each of three outputs");
            for(var c:chunks)l.setChunkForced(c.x(),c.z(),false);
            System.out.println("CLAY_FLOOR_PASS paths=2 connectedBeds=4 distinctLevels=2 paidDirt=2 paidWater=500mB extraMud=1 outputClayBlocks=2 outputClayBalls=4 dryDirtHeld=1 uphillThroughput=0");t.succeed();
        });
    }
}
