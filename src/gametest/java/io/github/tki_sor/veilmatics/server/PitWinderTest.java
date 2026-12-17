package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import java.util.*;

@EventBusSubscriber(modid="veilmatics")
public final class PitWinderTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","mine_winder_split_levels");
    @SubscribeEvent public static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,PitWinderTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),6000,0,true)));}
    private static BlockPos reserve(ServerLevel l,BlockPos spawn){
        int cx=DeepLodes.cell(spawn.getX()),cz=DeepLodes.cell(spawn.getZ());
        for(int r=0;r<8;r++)for(int x=-r;x<=r;x++)for(int z=-r;z<=r;z++){
            if(Math.max(Math.abs(x),Math.abs(z))!=r)continue;
            var p=new BlockPos((cx+x)*64+24,234,(cz+z)*64+24);
            if(DeepLodes.at(l.getSeed(),p.getX(),p.getZ()).grade()==1)return p;
        }throw new AssertionError("No surveyed test seam found");
    }
    private static void put(ServerLevel l,List<BlockPos> touched,BlockPos p,BlockState s){touched.add(p);l.setBlockAndUpdate(p,s);}
    private static void put(ServerLevel l,List<BlockPos> touched,BlockPos p,Block b){put(l,touched,p,b.defaultBlockState());}
    private static void setup(ServerLevel l,List<BlockPos> touched,BlockPos a,int rise,boolean linked){
        put(l,touched,a.below(),Blocks.STONE);put(l,touched,a,SHAFT_COLLAR.get());
        for(int i=1;i<rise;i++)put(l,touched,a.above(i),!linked&&i==2?PLANT_FRAME.get():SKIP_GUIDE.get());
        put(l,touched,a.above(rise),HEAD_SHEAVE.get());
        put(l,touched,a.above(rise).north(),ORE_TIPPLER.get().defaultBlockState().setValue(PitWorks.Tippler.FACE,Direction.NORTH));
        put(l,touched,a.above(rise).north(2),Blocks.BARREL);
    }
    private static int count(ServerLevel l,BlockPos a,int rise,Item kind){return ((Container)l.getBlockEntity(a.above(rise).north(2))).countItem(kind);}
    private static void run(GameTestHelper h){
        var l=h.getLevel();var p=reserve(l,h.absolutePos(BlockPos.ZERO));
        var left=p.west();var right=p.east(2);var lower=left.above(2);var upper=right.above(4);
        var power=p.south(2);int x=p.getX()>>4,z=p.getZ()>>4;
        // Forcing a remote surveyed chunk queues a ticket; it does not
        // synchronously load its sections/entities in a headless test world.
        boolean added=l.setChunkForced(x,z,true);l.getChunk(x,z);var touched=new ArrayList<BlockPos>();
        var ore=DeepLodes.at(l.getSeed(),left.getX(),left.getZ());
        var kind=ore.material()==DeepLodes.Material.IRON?Items.RAW_IRON:Items.RAW_COPPER;
        int grade=ore.grade();int[] before={0};long[] began={0}, resumed={0};
        // Disposable native test world only. Use a surveyed genuine seam and
        // release our ticket and fixtures after checking its real saved balance.
        h.startSequence().thenWaitUntil(()->h.assertTrue(MechanicalPressBlock.active(l,p),"Surveyed test chunk must be ticking"))
        .thenExecute(()->{
            for(int dx=-2;dx<=2;dx++)for(int dz=-3;dz<=2;dz++)for(int dy=-1;dy<=6;dy++)
                h.assertTrue(l.getBlockState(p.offset(dx,dy,dz)).isAir(),"Choose empty test air; do not replace existing builds");
            began[0]=h.getTick();
            before[0]=DeepLodeReserves.remaining(l,left);
            setup(l,touched,left,2,true);setup(l,touched,right,4,false);put(l,touched,p.east(),PLANT_FRAME.get());
            put(l,touched,p,PIT_WINDER.get());put(l,touched,p.south(),POWER_CABLE.get());
            put(l,touched,power,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,Direction.NORTH).setValue(SteamGeneratorBlock.CHARGE,3));
            VoxelPlant.refresh(l,p);var shape=VoxelPlant.read(l,p);
            h.assertTrue(shape.formed(),"Open irregular winding works must form");
            h.assertValueEqual(PitWorks.survey(shape).size(),1,"A structural post is not a mine guide");
        }).thenWaitUntil(()->h.assertValueEqual(count(l,left,2,kind),grade,"Lower tipper delivered first physical skip"))
        .thenExecute(()->{
            h.assertTrue(h.getTick()-began[0]<=100,"Lower lift must finish within its paid windows once chunk is active");
            put(l,touched,lower.north().above(),Blocks.REDSTONE_BLOCK);
            h.assertValueEqual(count(l,right,4,kind),0,"Unlinked high station made nothing");
            h.assertValueEqual(DeepLodeReserves.remaining(l,right),before[0]-grade,"Both heads observe a single finite seam");
            h.assertValueEqual(((EnergyBuffer)l.getBlockEntity(power)).joules(),8000,"Lower four-kilojoule lift");
            put(l,touched,right.above(2),SKIP_GUIDE.get());VoxelPlant.refresh(l,p);
            h.assertValueEqual(PitWorks.survey(VoxelPlant.read(l,p)).size(),2,"Reconnected upper guide adds independent high level");
            put(l,touched,upper.north().above(),Blocks.REDSTONE_BLOCK);
        }).thenExecuteAfter(22,()->{
            h.assertValueEqual(((EnergyBuffer)l.getBlockEntity(power)).joules(),8000,"Held outlets do not consume");
            resumed[0]=h.getTick();put(l,touched,upper.north().above(),Blocks.AIR);
        }).thenWaitUntil(()->h.assertValueEqual(count(l,right,4,kind),grade,"Upper floor; "+VoxelPlant.read(l,p).phase()+", held="+SignalLanes.held(l,upper.north())+"/"+SignalLanes.held(l,right)+"/"+SignalLanes.held(l,p)+", winding="+l.getBlockState(upper).getValue(PitWorks.Sheave.ROLLING)+", power="+((EnergyBuffer)l.getBlockEntity(power)).joules()+", collar="+ProcessBuffer.get(l,right,false).joules()+", payable="+(DeepLodeReserves.observe(l,right)!=null)+", left="+count(l,left,2,kind)))
        .thenExecute(()->{
            h.assertTrue(h.getTick()-resumed[0]<=120,"Higher paid lift must finish within its separate working budget");
            System.out.printf("VEIL_PIT_TIMING: chunk-ready=%d upper-unblocked=%d delivered=%d%n",began[0],resumed[0],h.getTick());
            h.assertValueEqual(((EnergyBuffer)l.getBlockEntity(power)).joules(),3000,"Two extra guide steps cost the real extra kilojoule");
            h.assertValueEqual(DeepLodeReserves.remaining(l,left),before[0]-2*grade,"No reserve debit for idle or blocked time");
            h.assertValueEqual(count(l,left,2,kind),grade,"Lower outlet stayed locked");
            System.out.printf("VEIL_MINE_WINDER grade=%d lower=%d upper=%d, 4kJ+5kJ stock %d->%d%n",grade,grade,grade,before[0],before[0]-2*grade);
            for(var pos:touched.reversed())l.setBlockAndUpdate(pos,Blocks.AIR.defaultBlockState());
            if(added)l.setChunkForced(x,z,false);
        }).thenSucceed();
    }
}
