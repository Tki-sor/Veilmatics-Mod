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
public final class CanalLiftTest{
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","freight_lock_headwater");
    @SubscribeEvent public static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,CanalLiftTest::run));}
    @SubscribeEvent public static void cases(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
        new TestData<>(e.registerEnvironment(ID),Level.OVERWORLD,Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1700,0,true,Rotation.NONE,false,1,1,true,2)));}
    static void put(ServerLevel l,BlockPos p,BlockState s){AqueductGameTest.set(l,p,s);}
    static void add(ServerLevel l,BlockPos p,Block block,Direction d){put(l,p,block.defaultBlockState().setValue(CanalLift.FACING,d));}
    record Rig(BlockPos core,BlockPos bin,BlockPos received,BlockPos supply,BlockPos faucet,BlockPos waterBin,BlockPos channel,BlockPos low,BlockPos high,List<BlockPos> floor,int rise){
        CanalLockEntity lift(ServerLevel l){return (CanalLockEntity)l.getBlockEntity(core);}
        int source(ServerLevel l){return AqueductGameTest.water(l,supply);}
        int remainder(ServerLevel l){return AqueductGameTest.water(l,waterBin)+AqueductCell.at(l,channel).stored();}
        int items(ServerLevel l,BlockPos p){return l.getBlockEntity(p) instanceof Container c?c.countItem(Items.COPPER_INGOT):0;}
    }
    static Rig build(ServerLevel l,BlockPos p,boolean corner){
        return build(l,p,corner,corner?3:2);
    }
    static Rig build(ServerLevel l,BlockPos p,boolean corner,int rise){
        int max=corner?1:0;
        List<BlockPos> floor=corner?List.of(p,p.east(),p.south()):List.of(p);
        for(int x=-1;x<=max+1;x++)for(int z=-1;z<=max+1;z++){
            var pad=p.offset(x,0,z);put(l,pad.below(),Blocks.STONE.defaultBlockState());
            for(int y=0;y<=rise;y++)put(l,pad.above(y),(floor.contains(pad)?Blocks.AIR:PLANT_FRAME.get()).defaultBlockState());
        }
        var core=p.north().west();put(l,core,CANAL_LIFT.get().defaultBlockState());
        for(int y=0;y<=rise;y++){
            add(l,p.north().above(y),LOCK_GUIDE.get(),SOUTH);
            if(corner){add(l,p.east(2).above(y),LOCK_GUIDE.get(),WEST);add(l,p.south(2).above(y),LOCK_GUIDE.get(),NORTH);}
        }
        BlockPos low;Direction lowDir;
        if(corner){low=p.west();lowDir=WEST;}else{low=p.south();lowDir=SOUTH;}
        var high=corner?p.east().north().above(rise):p.south().above(rise);var hd=corner?NORTH:SOUTH;
        add(l,low,LOCK_LANDING.get(),lowDir);add(l,high,LOCK_LANDING.get(),hd);
        var drain=(corner?p.south():p).west();var sourcePort=drain.above(rise);
        add(l,drain,LOCK_SLUICE.get(),WEST);add(l,sourcePort,LOCK_SLUICE.get(),WEST);
        var bin=low.relative(lowDir);var received=high.relative(hd);put(l,bin,Blocks.BARREL.defaultBlockState());put(l,received,Blocks.BARREL.defaultBlockState());
        ((Container)l.getBlockEntity(bin)).setItem(0,new ItemStack(Items.COPPER_INGOT,corner?12:4));
        var shoulder=sourcePort.west(2);var top=shoulder.above();put(l,shoulder,PLANT_FRAME.get().defaultBlockState());
        put(l,top,WATERWORKS_CORE.get().defaultBlockState());put(l,top.above(),VESSEL_CHAMBER.get().defaultBlockState());put(l,top.above(2),VESSEL_CHAMBER.get().defaultBlockState());
        // Both taps are below the sump so the whole measured charge can leave by gravity.
        var faucet=shoulder.west();put(l,faucet,AqueductGameTest.port(WEST,false));put(l,shoulder.east(),AqueductGameTest.port(EAST,true));VoxelPlant.refresh(l,top);
        var channel=drain.west();put(l,channel.below(),Blocks.STONE.defaultBlockState());AqueductGameTest.bed(l,channel,WEST);
        var mouth=channel.west();var waterBin=mouth.west();put(l,mouth,AqueductGameTest.port(EAST,false));put(l,waterBin,WATERWORKS_CORE.get().defaultBlockState());
        put(l,waterBin.west(),VESSEL_CHAMBER.get().defaultBlockState());put(l,waterBin.west(2),VESSEL_CHAMBER.get().defaultBlockState());
        VoxelPlant.refresh(l,waterBin);VoxelPlant.refresh(l,core);
        return new Rig(core,bin,received,top,faucet,waterBin,channel,low,high,floor,rise);
    }
    static void run(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(9,10,8));var free=new ArrayList<ChunkPos>();
        for(int x=(p.getX()-9)>>4;x<=(p.getX()+9)>>4;x++)for(int z=(p.getZ()-9)>>4;z<=(p.getZ()+22)>>4;z++){
            if(l.setChunkForced(x,z,true))free.add(new ChunkPos(x,z));l.getChunk(x,z);
        }
        var a=build(l,p,false);var b=build(l,p.south(12),true);
        // A roof within the wider travel shaft blocks the entire rigid platform.
        var obstruction=b.floor.get(2).above();put(l,obstruction,Blocks.STONE.defaultBlockState());
        t.startSequence().thenWaitUntil(()->t.assertTrue(PowerCableBlock.activePosition(l,a.core)&&PowerCableBlock.activePosition(l,b.core),"factory chunks active"))
          .thenExecute(()->{
            t.assertTrue(LockCourses.find(VoxelPlant.read(l,a.core))!=null&&LockCourses.find(VoxelPlant.read(l,b.core))!=null,"both built shapes form: "+VoxelPlant.read(l,a.core).phase()+"/"+VoxelPlant.read(l,b.core).phase());
            t.assertValueEqual(AqueductGameTest.fill(l,a.faucet,WEST,2000,true),2000,"finite two-bucket upper water supply");
            t.assertValueEqual(AqueductGameTest.fill(l,b.faucet,WEST,9000,true),9000,"finite nine-bucket upper water supply");
            put(l,a.received,Blocks.STONE.defaultBlockState()); // no place to unload
          }).thenWaitUntil(()->t.assertTrue(a.lift(l).water()==2000,"small deck rises on actual water: "+a.lift(l).status().getString()))
          .thenExecute(()->{
            t.assertTrue(a.lift(l).cargo().getCount()==4&&a.items(l,a.bin)==0&&a.source(l)==0,"no upper destination: cargo and raised water held");
            t.assertTrue(b.items(l,b.bin)==12&&b.lift(l).water()==0&&b.source(l)==9000,"blocked corner prevents pickup and costs no cargo or water");
            var at=a.core;var old=a.lift(l);var tag=old.saveWithFullMetadata(l.registryAccess());var state=l.getBlockState(at);
            var saved=BlockEntity.loadStatic(at,state,tag,l.registryAccess());t.assertTrue(saved instanceof CanalLockEntity,"native saved lock type");
            l.removeBlockEntity(at);l.setBlockEntity(saved);put(l,a.received,Blocks.BARREL.defaultBlockState());
            put(l,obstruction,Blocks.AIR.defaultBlockState());
          }).thenWaitUntil(()->t.assertTrue(a.items(l,a.received)==4&&b.items(l,b.received)==12&&a.remainder(l)==2000&&b.remainder(l)==9000,
                "real upper freight and returned water: "+a.items(l,a.received)+"/"+b.items(l,b.received)+" / "+a.remainder(l)+"/"+b.remainder(l)+" states "+a.lift(l).status().getString()+" "+b.lift(l).status().getString()))
          .thenExecute(()->{
            t.assertTrue(a.source(l)==0&&b.source(l)==0&&a.lift(l).water()==0&&b.lift(l).water()==0,"both lower races recover exactly the displaced water");
            t.assertTrue(b.lift(l).width()==3&&b.floor.size()==3&&l.getBlockState(p.south(12).east().south()).is(PLANT_FRAME.get()),"L-shaped float did not fill its concave fourth bay");
            for(var c:free)l.setChunkForced(c.x(),c.z(),false);
            System.out.println("CANAL_LIFT_PASS small=1x2 freight=4 water=2000mB L=3x3 freight=12 water=9000mB roofBlocksPickup=true savedCargoDeliveredOnce=true tailraceWater=11000mB");t.succeed();
          });
    }
}
