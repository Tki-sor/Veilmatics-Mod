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
public final class PitBeltTipperTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"mine_belt_tippler");
    @SubscribeEvent public static void register(RegisterEvent e){
        e.register(Registries.TEST_FUNCTION,r->r.register(ID,PitBeltTipperTest::run));
    }
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
            new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"workshop_test"),6000,0,true)));
    }
    private static BlockPos find(ServerLevel l,BlockPos center){
        int cx=DeepLodes.cell(center.getX()),cz=DeepLodes.cell(center.getZ());
        for(int radius=0;radius<6;radius++)for(int x=-radius;x<=radius;x++)for(int z=-radius;z<=radius;z++){
            if(Math.max(Math.abs(x),Math.abs(z))!=radius)continue;
            var p=new BlockPos((cx+x)*64+24,234,(cz+z)*64+24);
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
        var l=h.getLevel();var core=find(l,h.absolutePos(BlockPos.ZERO));var collar=core.west();
        var head=collar.above(4);var lip=head.north();var belt=lip.north();var receiver=belt.north();
        var power=core.south(2);var cells=new LinkedHashSet<BlockPos>();int cx=core.getX()>>4,cz=core.getZ()>>4;
        boolean keep=l.setChunkForced(cx,cz,true);l.getChunk(cx,cz);
        var seam=DeepLodes.at(l.getSeed(),collar.getX(),collar.getZ());
        var item=seam.material()==DeepLodes.Material.IRON?Items.RAW_IRON:Items.RAW_COPPER;
        int[] original={0},first={0};
        h.startSequence().thenWaitUntil(()->h.assertTrue(MechanicalPressBlock.active(l,core),"Real natural test seam loaded"))
        .thenExecute(()->{
            for(int x=-3;x<=2;x++)for(int z=-4;z<=2;z++)for(int y=-1;y<=5;y++)
                h.assertTrue(l.getBlockState(core.offset(x,y,z)).isAir(),"Don't replace existing world blocks");
            original[0]=DeepLodeReserves.remaining(l,collar);
            put(l,cells,collar.below(),Blocks.STONE);put(l,cells,collar,SHAFT_COLLAR.get());
            for(int i=1;i<4;i++)put(l,cells,collar.above(i),SKIP_GUIDE.get());
            put(l,cells,head,HEAD_SHEAVE.get());
            put(l,cells,core,PIT_WINDER.get());
            put(l,cells,lip,ORE_TIPPLER.get().defaultBlockState().setValue(PitWorks.Tippler.FACE,Direction.NORTH));
            put(l,cells,belt.below(),Blocks.STONE);
            put(l,cells,belt,BELT.get().defaultBlockState().setValue(TransportBlock.FACING,Direction.NORTH));
            put(l,cells,core.south(),POWER_CABLE.get());
            put(l,cells,power,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,Direction.NORTH)
                    .setValue(SteamGeneratorBlock.CHARGE,3));
            VoxelPlant.refresh(l,core);
            var layout=PitWorks.survey(VoxelPlant.read(l,core));
            h.assertTrue(layout.size()==1&&layout.getFirst().rise()==4,"Actual four-rise column with open side tipper");
        }).thenWaitUntil(()->{
            h.assertValueEqual(DeepLodeReserves.remaining(l,collar),original[0]-1,"One and only one real ore unit has reached the belt");
            var live=TransportBlockEntity.present(l,belt);
            h.assertTrue(live instanceof TransportBlockEntity line&&line.cargo().is(item),"Actual high belt is carrying raw ore, not a fake inventory");
        }).thenExecute(()->{first[0]=power(l,power);h.assertTrue(first[0]>=10333&&first[0]<=10334,"One third of the five-kilojoule skip");})
          .thenExecuteAfter(65,()->{
            h.assertValueEqual(DeepLodeReserves.remaining(l,collar),original[0]-1,"Blocked route cannot consume the other two units");
            h.assertValueEqual(power(l,power),first[0],"Blocked belt cannot buy another trip");
            put(l,cells,receiver,Blocks.BARREL);
        }).thenWaitUntil(()->h.assertValueEqual(DeepLodeReserves.remaining(l,collar),original[0]-3,"Actual cleared belt accepts the remaining two one by one"))
          .thenExecute(()->put(l,cells,lip.above(),Blocks.REDSTONE_BLOCK))
          .thenWaitUntil(()->{
            var b=(Container)l.getBlockEntity(receiver);
            h.assertValueEqual(b.countItem(item),3,"Three genuine ore pieces reached the normal receiver");
        }).thenExecute(()->{
            h.assertValueEqual(power(l,power),7000,"The full grade-three skip is exactly 5000 J, not one charge per ore piece");
            h.assertValueEqual(DeepLodeReserves.remaining(l,collar),original[0]-3,"Real mineral ledger agrees with the delivered physical count");
            System.out.println("VEIL_PIT_TIPPER_BELT: grade3 at four-rise head; blocked belt only spent one ore share, cleared to 3 real ore for exactly 5 kJ.");
            var reverse=new ArrayList<>(cells);Collections.reverse(reverse);for(var p:reverse)l.setBlockAndUpdate(p,Blocks.AIR.defaultBlockState());
            if(keep)l.setChunkForced(cx,cz,false);
        }).thenSucceed();
    }
}
