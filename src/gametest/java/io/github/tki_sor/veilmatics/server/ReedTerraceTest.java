package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

@EventBusSubscriber(modid="veilmatics")
public final class ReedTerraceTest {
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","reed_terraces");
    @SubscribeEvent public static void funcs(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,ReedTerraceTest::works));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Level.OVERWORLD,Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1900,0,true,Rotation.NONE,false,1,1,true,2)));}
    static void put(ServerLevel l,BlockPos p,BlockState s){l.setBlock(p,s,Block.UPDATE_ALL);}
    static void bl(ServerLevel l,BlockPos p,Block b){put(l,p,b.defaultBlockState());}
    static void src(ServerLevel l,BlockPos p,Direction d){bl(l,p.below(),Blocks.STONE);put(l,p,AQUEDUCT.get().defaultBlockState().setValue(AqueductBlock.FACING,d));}
    static int fund(ServerLevel l,BlockPos p,Direction side,int n){
        var port=AqueductCell.terminal(l,p,side);if(port==null)return 0;
        try(var tx=Transaction.openRoot()){int got=port.insert(0,FluidResource.of(Fluids.WATER),n,tx);tx.commit();return got;}}
    static void face(ServerLevel l,BlockPos p,Block b,Direction d){put(l,p,b.defaultBlockState().setValue(ReedTerrace.FACING,d));}
    static int crop(ServerLevel l,BlockPos p){return l.getBlockState(p).getValue(ReedTerrace.GROWTH);}
    static void shaft(ServerLevel l,BlockPos reel,Direction dir){
        var axle=reel.relative(dir);var wheel=reel.relative(dir,2);
        put(l,axle,SHAFT.get().defaultBlockState().setValue(RotatedPillarBlock.AXIS,dir.getAxis()));
        put(l,wheel,WATER_WHEEL.get().defaultBlockState().setValue(RotatedPillarBlock.AXIS,dir.getAxis()));
        bl(l,wheel.east(3),Blocks.STONE);
        for(int i=1;i<=2;i++){var p=wheel.east(i);bl(l,p.below(),Blocks.STONE);bl(l,p.north(),Blocks.STONE);bl(l,p.south(),Blocks.STONE);bl(l,p,Blocks.AIR);}
        bl(l,wheel.east(2),Blocks.WATER);
    }
    static int stock(ServerLevel l,BlockPos box){var c=(Container)l.getBlockEntity(box);return c.countItem(Items.SUGAR_CANE);}
    static void works(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(7,10,7));var a=p.east();var b=a.east();var deep=b.south().below();var tall=b.north().above();var lowerRow=deep.south();
        var low=p.west();var upperGate=tall.west();var high=upperGate.north();var reel=b.east();var topReel=tall.east();
        var belt=reel.east();var box=belt.east();var topBox=topReel.east();
        var chunks=new java.util.ArrayList<ChunkPos>();for(int x=(p.getX()-3)>>4;x<=(p.getX()+9)>>4;x++)for(int z=(p.getZ()-6)>>4;z<=(p.getZ()+6)>>4;z++){if(l.setChunkForced(x,z,true))chunks.add(new ChunkPos(x,z));l.getChunk(x,z);}
        face(l,p,TERRACE_HEADGATE.get(),Direction.WEST);src(l,low,Direction.EAST);bl(l,b.below(),PLANT_FRAME.get());bl(l,p.north(),PLANT_FRAME.get());bl(l,p.north().above(),PLANT_FRAME.get());bl(l,upperGate,PLANT_FRAME.get());
        var seed=new ItemStack(Items.SUGAR_CANE,5);
        for(var plot:new BlockPos[]{a,b,deep,lowerRow,tall}){for(int i=1;i<12;i++)bl(l,plot.above(i),Blocks.AIR);bl(l,plot,REED_TERRACE.get());t.assertTrue(ReedTerrace.Bed.plant(l,plot,seed,false),"a real cane is planted once per bed");}
        face(l,reel,CANE_REEL.get(),Direction.WEST);bl(l,deep.above(),Blocks.STONE);
        bl(l,belt,Blocks.STONE);bl(l,box,Blocks.BARREL);VoxelPlant.refresh(l,p);t.setTime(6000);
        t.startSequence().thenExecuteAfter(35,()->{
            t.assertTrue(VoxelPlant.read(l,p).formed()&&seed.isEmpty(),"open terraces form and five root stalks were consumed");
            t.assertTrue(crop(l,a)==1&&crop(l,b)==1&&crop(l,deep)==1&&crop(l,lowerRow)==1&&crop(l,tall)==1,"empty aqueduct makes no crops");
            t.assertValueEqual(fund(l,low,Direction.WEST,300),300,"pay from 300mB of actual finite canal inventory");
        }).thenWaitUntil(()->{
            t.assertTrue(crop(l,a)==4&&crop(l,b)==4,"both sunlit beds ripen, with no harvest or output yet");
            t.assertValueEqual(AqueductCell.at(l,low).stored(),0,"two plants cost 3x50mB each");
            t.assertTrue(crop(l,deep)==1&&crop(l,lowerRow)==1&&crop(l,tall)==1,"open bed behind a blocked spill lip also stays dry; upper bench never irrigates uphill");
        }).thenExecute(()->{
            face(l,upperGate,TERRACE_INLET.get(),Direction.NORTH);src(l,high,Direction.SOUTH);bl(l,deep.above(),Blocks.AIR);
            face(l,topReel,CANE_REEL.get(),Direction.WEST);bl(l,topBox,Blocks.BARREL);VoxelPlant.refresh(l,p);
            t.assertValueEqual(fund(l,low,Direction.WEST,300),300,"pay for both beds of the unobstructed lower branch");
            t.assertValueEqual(fund(l,high,Direction.NORTH,150),150,"separate upper canal paid from its own stock");
        }).thenWaitUntil(()->{
            t.assertTrue(crop(l,deep)==4&&crop(l,lowerRow)==4&&crop(l,tall)==4,"sunlit lower terrace and separately supplied high terrace ripen");
            t.assertTrue(crop(l,a)==4&&crop(l,b)==4&&stock(l,box)==0,"full crops are not cut into blocked storage or without a shaft");
            t.assertValueEqual(AqueductCell.at(l,low).stored()+AqueductCell.at(l,high).stored(),0,"all fifteen stages consumed exactly 750mB");
        }).thenExecute(()->{
            put(l,belt,BELT.get().defaultBlockState().setValue(TransportBlock.FACING,Direction.EAST));
        }).thenExecuteAfter(45,()->{
            t.assertTrue(stock(l,box)==0&&crop(l,b)==4,"an available belt does not substitute for shaft power");
            shaft(l,reel,Direction.SOUTH);shaft(l,topReel,Direction.NORTH);
        }).thenWaitUntil(()->{
            t.assertValueEqual(stock(l,box),4,"two gated stalks from each of two beds travel over the actual belt");
            t.assertValueEqual(stock(l,topBox),2,"a separate high cutter delivers two stalks from its own row");
        }).thenExecute(()->{
            t.assertTrue(crop(l,a)==1&&crop(l,b)==1&&crop(l,tall)==1&&crop(l,deep)==4&&crop(l,lowerRow)==4,"three real roots remain; unserved lower crop stays standing");
            t.assertTrue(REED_TERRACE.get().planState(l.getBlockState(deep)).getValue(ReedTerrace.GROWTH)==0,"no copying paid roots through a construction drawing");
            for(var c:chunks)l.setChunkForced(c.x(),c.z(),false);
            System.out.println("REED_TERRACE_PASS suppliedSeed=5 lowCanal=600mB highCanal=150mB shadedAndUphill=0mB lowBelt=4cane highCrate=2cane uncutRipe=2 spillBlocked=holds untouchedDownstream=1 waterRemaining=0mB");t.succeed();
        });
    }
}
