package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class PitLandingTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"mine_divided_landings");
    @SubscribeEvent public static void register(RegisterEvent e){
        e.register(Registries.TEST_FUNCTION,r->r.register(ID,PitLandingTest::run));
    }
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
            new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"workshop_test"),12000,0,true)));
    }
    private static BlockPos find(ServerLevel l,BlockPos center){
        int cx=DeepLodes.cell(center.getX()),cz=DeepLodes.cell(center.getZ());
        for(int radius=0;radius<6;radius++)for(int x=-radius;x<=radius;x++)for(int z=-radius;z<=radius;z++){
            if(Math.max(Math.abs(x),Math.abs(z))!=radius)continue;
            var p=new BlockPos((cx+x)*64+40,234,(cz+z)*64+40);
            if(DeepLodes.at(l.getSeed(),p.getX(),p.getZ()).grade()==3)return p;
        }
        throw new IllegalStateException("No natural grade-three sample in test region");
    }
    private static void put(ServerLevel l,Set<BlockPos> cells,BlockPos p,BlockState s){
        cells.add(p);l.setBlockAndUpdate(p,s);
    }
    private static void put(ServerLevel l,Set<BlockPos> cells,BlockPos p,Block b){put(l,cells,p,b.defaultBlockState());}
    private static int power(ServerLevel l,BlockPos p){return EnergyBuffer.storedJ(l,p,l.getBlockState(p));}
    private static void run(GameTestHelper h){
        var l=h.getLevel();var core=find(l,h.absolutePos(BlockPos.ZERO));var foot=core.west();var crown=foot.above(4);
        var low=foot.above(2).north();var high=crown.east();var loBin=low.north();var hiBin=high.east();
        var boiler=core.south(2);var cells=new LinkedHashSet<BlockPos>();int x=core.getX()>>4,z=core.getZ()>>4;
        boolean forced=l.setChunkForced(x,z,true);l.getChunk(x,z);
        var seam=DeepLodes.at(l.getSeed(),foot.getX(),foot.getZ());var raw=seam.material()==DeepLodes.Material.IRON?Items.RAW_IRON:Items.RAW_COPPER;
        int[] start={0},oldCredit={0}; long[] resumed={0},upper={0};
        h.startSequence().thenWaitUntil(()->h.assertTrue(MechanicalPressBlock.active(l,core),"Surveyed seam ready"))
        .thenExecute(()->{
            for(int ix=-2;ix<=2;ix++)for(int iz=-2;iz<=2;iz++)for(int y=-1;y<=6;y++)
                h.assertTrue(l.getBlockState(core.offset(ix,y,iz)).isAir(),"Only build in clear test air");
            System.out.println("VEIL_MINE_SITE_READY "+h.getTick());start[0]=DeepLodeReserves.remaining(l,foot);
            put(l,cells,foot.below(),Blocks.STONE);put(l,cells,foot,SHAFT_COLLAR.get());
            for(int i=1;i<4;i++)put(l,cells,foot.above(i),SKIP_GUIDE.get());put(l,cells,crown,HEAD_SHEAVE.get());
            put(l,cells,low,ORE_TIPPLER.get().defaultBlockState().setValue(PitWorks.Tippler.FACE,Direction.NORTH));
            put(l,cells,high,ORE_TIPPLER.get().defaultBlockState().setValue(PitWorks.Tippler.FACE,Direction.EAST));
            put(l,cells,loBin,Blocks.BARREL);put(l,cells,hiBin,Blocks.BARREL);put(l,cells,high.above(),Blocks.REDSTONE_BLOCK);
            put(l,cells,core,PIT_WINDER.get());put(l,cells,core.south(),POWER_CABLE.get());
            put(l,cells,boiler,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,Direction.NORTH).setValue(SteamGeneratorBlock.CHARGE,3));
            VoxelPlant.refresh(l,core);
            var plan=PitWorks.survey(VoxelPlant.read(l,core));h.assertTrue(plan.size()==1&&plan.getFirst().tips().size()==2,"One actual shaft serves both landings");
        }).thenWaitUntil(()->{
            var b=ProcessBuffer.get(l,foot,false);h.assertTrue(b!=null&&b.joules()>0&&low.equals(b.pitDestination),"Lower working floor accepted its trip");
            h.assertValueEqual(b.pitLift().landing(),2,"Skip visual travels to real mid landing, not crown");
            h.assertValueEqual(b.pitLift().rise(),4,"Cable remains hung from retained crown");
        }).thenExecute(()->{
            var b=ProcessBuffer.get(l,foot,false);oldCredit[0]=b.joules();var reg=l.registryAccess();var tag=b.saveWithoutMetadata(reg);
            b.pitDestination=null;b.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING,reg,tag));
            h.assertTrue(low.equals(b.pitDestination),"Paid physical destination survives reload");
            put(l,cells,low.above(),Blocks.REDSTONE_BLOCK);put(l,cells,high.above(),Blocks.AIR);
        }).thenExecuteAfter(32,()->{
            h.assertValueEqual(12000-power(l,boiler),oldCredit[0],"Holding a departed trip does not dispatch a second one");
            h.assertValueEqual(DeepLodeReserves.remaining(l,foot),start[0],"No ore spent before actual delivery");
            resumed[0]=h.getTick();put(l,cells,low.above(),Blocks.AIR);
        }).thenWaitUntil(()->h.assertValueEqual(((Container)l.getBlockEntity(loBin)).countItem(raw),3,"Lower floor: resumed="+resumed[0]+" credit="+ProcessBuffer.get(l,foot,false).joules()+" target="+ProcessBuffer.get(l,foot,false).pitDestination+" power="+power(l,boiler)+" held="+SignalLanes.held(l,low)+" ready="+MechanicalPressBlock.active(l,core)+" highCt="+((Container)l.getBlockEntity(hiBin)).countItem(raw)))
        .thenExecute(()->{
            h.assertTrue(h.getTick()-resumed[0]<=100,"Paid lower trip within its physical period");upper[0]=h.getTick();h.assertValueEqual(power(l,boiler),8000,"Intermediate lift costs only 4kJ, not full crown charge");put(l,cells,low.above(),Blocks.REDSTONE_BLOCK);
        }).thenWaitUntil(()->h.assertValueEqual(((Container)l.getBlockEntity(hiBin)).countItem(raw),3,"Upper floor uses the very same shaft"))
        .thenExecute(()->{
            h.assertTrue(h.getTick()-upper[0]<=120,"Paid upper trip within its physical period");h.assertValueEqual(power(l,boiler),3000,"4kJ to low floor, 5kJ to high floor");h.assertValueEqual(DeepLodeReserves.remaining(l,foot),start[0]-6,"Single finite seam decreased by six physical ores");
            System.out.println("VEIL_MINE_LANDINGS: one four-high shaft dispatches 3 raw ore to 2-high north for 4 kJ, then 3 to 4-high east for 5 kJ; a held paid trip kept its landing over reload.");
            for(var p:new ArrayList<>(cells).reversed())l.setBlockAndUpdate(p,Blocks.AIR.defaultBlockState());
            if(forced)l.setChunkForced(x,z,false);
        }).thenSucceed();
    }
}
