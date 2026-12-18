package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class GangueScreenTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"mine_accessory_minerals");
    @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,GangueScreenTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
            new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"workshop_test"),12000,0,true)));}
    private static BlockPos site(ServerLevel l,BlockPos base){
        int cx=DeepLodes.cell(base.getX())+61,cz=DeepLodes.cell(base.getZ())+197;
        for(int i=0;i<100000;i++){
            var p=new BlockPos((cx+i%256)*64+7,242,(cz+i/256)*64+8);var ore=DeepLodes.at(l.getSeed(),p.getX(),p.getZ());
            var gangue=GangueScreen.seam(l.getSeed(),ore);
            if(ore.grade()==3&&gangue.stride()==4&&gangue.offset()==1)return p;
        }throw new IllegalStateException("No natural test seam with a 1-in-4 accessory interval");
    }
    static void put(ServerLevel l,Set<BlockPos> map,BlockPos p,BlockState b){map.add(p);l.setBlockAndUpdate(p,b);}
    static void put(ServerLevel l,Set<BlockPos> map,BlockPos p,Block b){put(l,map,p,b.defaultBlockState());}
    static int energy(ServerLevel l,BlockPos b){return EnergyBuffer.storedJ(l,b,l.getBlockState(b));}
    static int count(ServerLevel l,BlockPos p,Item sample){var box=MechanicalPressBlock.inventory(l,p);return box==null?0:box.countItem(sample);}
    static void run(GameTestHelper t){
        var l=t.getLevel();var foot=site(l,t.absolutePos(BlockPos.ZERO));var core=foot.east();var head=foot.above(2);
        var lip=head.north();var screen=lip.below();var main=lip.north();var belt=screen.west();var side=belt.west();
        var boiler=core.south(2);var ore=DeepLodes.at(l.getSeed(),foot.getX(),foot.getZ());
        var raw=ore.material()==DeepLodes.Material.IRON?Items.RAW_IRON:Items.RAW_COPPER;
        var companion=GangueScreen.seam(l.getSeed(),ore).material();
        int[] start={0};int cx=foot.getX()>>4,cz=foot.getZ()>>4;boolean add=l.setChunkForced(cx,cz,true);l.getChunk(cx,cz);
        var map=new LinkedHashSet<BlockPos>();
        t.startSequence().thenWaitUntil(()->t.assertTrue(MechanicalPressBlock.active(l,foot),"Natural seam and machinery tick"))
        .thenExecute(()->{
            for(int x=-2;x<=1;x++)for(int z=-2;z<=2;z++)for(int y=-1;y<=2;y++)
                t.assertTrue(l.getBlockState(foot.offset(x,y,z)).isAir(),"Only use unoccupied test air");
            start[0]=DeepLodeReserves.remaining(l,foot);t.assertValueEqual(start[0],ore.initialUnits(),"Never seed or reset a used deposit");
            put(l,map,foot.below(),Blocks.STONE);put(l,map,foot,SHAFT_COLLAR.get());put(l,map,foot.above(),SKIP_GUIDE.get());
            put(l,map,head,HEAD_SHEAVE.get());put(l,map,lip,ORE_TIPPLER.get().defaultBlockState().setValue(PitWorks.Tippler.FACE,Direction.NORTH));
            put(l,map,core,PIT_WINDER.get());put(l,map,screen,GANGUE_SCREEN.get().defaultBlockState().setValue(GangueScreen.FACE,Direction.WEST));
            put(l,map,main,Blocks.BARREL);put(l,map,core.south(),POWER_CABLE.get());
            put(l,map,boiler,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,Direction.NORTH).setValue(SteamGeneratorBlock.CHARGE,4));
            t.assertTrue(VoxelPlant.refresh(l,core).formed(),"Fines chute below the skip is a real member of the bent pit");
        }).thenWaitUntil(()->t.assertValueEqual(count(l,main,raw),6,"Two real three-unit skips before the second paid grain blocks"))
        .thenExecuteAfter(140,()->{
            var buf=ProcessBuffer.get(l,screen,false);t.assertValueEqual(buf.workshop().tray(MachinePorts.Role.PRODUCT).countItem(companion),1,"One physical mineral, not an infinite hidden store");
            t.assertValueEqual(start[0]-DeepLodeReserves.remaining(l,foot),6,"Backed-up screen does not deplete another piece");
            t.assertValueEqual(energy(l,boiler),8000,"No new hoist payment while the next lot cannot land");
            var registry=l.registryAccess();var saved=buf.saveWithoutMetadata(registry);buf.hatch=null;
            buf.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING,registry,saved));
            t.assertValueEqual(buf.workshop().tray(MachinePorts.Role.PRODUCT).countItem(companion),1,"Saved ore receipt persists in the blocked screen");
            put(l,map,belt.below(),Blocks.STONE);put(l,map,belt,BELT.get().defaultBlockState().setValue(TransportBlock.FACING,Direction.WEST));put(l,map,side,Blocks.BARREL);
        }).thenWaitUntil(()->t.assertValueEqual(count(l,side,companion),3,"All three real companion minerals travelled to the second store"))
        .thenExecute(()->{
            t.assertValueEqual(count(l,main,raw),12,"Separate main store keeps all twelve raw units");
            t.assertValueEqual(count(l,main,companion)+count(l,side,raw),0,"No mixed outputs");
            t.assertValueEqual(energy(l,boiler),0,"Four skips settled precisely 16 kJ");
            t.assertValueEqual(start[0]-DeepLodeReserves.remaining(l,foot),12,"Seam charged once, for ore actually delivered");
            System.out.println("VEIL_GANGUE: 12 "+raw+" + 3 "+companion+" from a single finite deposit, 16 kJ. Blocked after ore #6 at 8 kJ with one grain in the tray, saved/reopened, independent side belt cleared; no extra depletion.");
            for(var p:new ArrayList<>(map).reversed())l.setBlockAndUpdate(p,Blocks.AIR.defaultBlockState());if(add)l.setChunkForced(cx,cz,false);
        }).thenSucceed();
    }
}
