package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import java.util.*;
import net.minecraft.world.item.*;
import net.minecraft.world.Container;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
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
public final class InlandLakeTest {
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","native_lakeshore");
    @SubscribeEvent public static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,InlandLakeTest::works));}
    @SubscribeEvent public static void cases(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
            new TestData<>(e.registerEnvironment(ID),Level.OVERWORLD,Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),650,0,true,Rotation.NONE,false,1,1,true,2)));}
    static IndustrialTerrain.Tarn locate(ServerLevel l){
        var seed=l.getChunkSource().randomState().seed();
        for(int r=0;r<=14;r++)for(int x=-r;x<=r;x++)for(int z=-r;z<=r;z++){
            if(Math.abs(x)!=r&&Math.abs(z)!=r)continue;
            var a=IndustrialTerrain.catchment(seed,x*320+5,z*320+5);
            if(a.valid())return a;
        }
        throw new AssertionError("No generated finite lake on the seed in the sampled plateau");
    }
    static void set(ServerLevel l,BlockPos p,BlockState s){l.setBlock(p,s,Block.UPDATE_ALL);}
    static void install(GameTestHelper t,ServerLevel l,BlockPos wet){
        var p=wet.above();var bank=p.east(2);
        set(l,p,RIVER_PUMP.get().defaultBlockState().setValue(RiverPumpBlock.FACING,NORTH));
        set(l,p.south(),Blocks.BARREL.defaultBlockState());set(l,p.north(),Blocks.BARREL.defaultBlockState());
        var box=(Container)l.getBlockEntity(p.south());box.setItem(0,new ItemStack(Items.BUCKET));box.setChanged();
        set(l,bank,POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,WEST));
        set(l,p.east(),POWER_CABLE.get().defaultBlockState());t.assertTrue(EnergyBuffer.storeJ(l,bank,l.getBlockState(bank),Electrical.PUMP_J),"a finite source of physical pump work");
    }
    static int buckets(ServerLevel l,BlockPos wet){return ((Container)l.getBlockEntity(wet.above().north())).countItem(Items.WATER_BUCKET);}
    static void works(GameTestHelper t){
        var l=t.getLevel();
        if(!(l.getChunkSource().getGenerator() instanceof IndustrialGenerator)){
            // Ordinary CI runs on a synthetic flat test world. Prove that it
            // cannot mint lake stock. The full test runs on the industrial preset.
            var artificial=t.absolutePos(new BlockPos(1,5,1));set(l,artificial,Blocks.WATER.defaultBlockState());
            t.assertValueEqual(RiverReach.available(l,artificial),0,"flat-world bucket pool cannot mint freshwater");
            System.out.println("LAKE_FLAT_CONTROL: artificial water refused; industrial-world proof requires industrial preset");
            t.succeed();return;
        }
        var lake=locate(l);int y=lake.level();var wet=new BlockPos(lake.x()-4,y,lake.z());var second=new BlockPos(lake.x()+4,y,lake.z());
        var forced=new ArrayList<net.minecraft.world.level.ChunkPos>();
        for(int cx=(wet.getX()-20)>>4;cx<=(second.getX()+20)>>4;cx++)for(int cz=(wet.getZ()-20)>>4;cz<=(wet.getZ()+20)>>4;cz++){
            if(l.setChunkForced(cx,cz,true))forced.add(new net.minecraft.world.level.ChunkPos(cx,cz));l.getChunk(cx,cz);}
        t.assertTrue(l.getBlockState(wet).is(Blocks.WATER)&&l.getBlockState(second).is(Blocks.WATER)&&y>l.getSeaLevel(),"both pump feet sit on generated upland lake water; no water placed");
        int[] original={0};long[] at={0};LakeOutline.Pool[] chart={null};
        t.startSequence().thenWaitUntil(()->{
            t.assertTrue(PowerCableBlock.activePosition(l,wet.above().east(2))&&PowerCableBlock.activePosition(l,second.above().east(2)),"both natural shore chunks physically ticking");
            var s=InlandLakes.lookup(l,wet);var other=InlandLakes.lookup(l,second);
            t.assertTrue(s.pool()!=null&&s.pool().equals(other.pool()),"both natural banks resolve the same closed original shoreline");
            chart[0]=s.pool();original[0]=RiverReach.available(l,wet);at[0]=l.getGameTime();
        }).thenExecute(()->{
            t.assertValueEqual(original[0],chart[0].volume(),"original water depth times cell area");
            t.assertValueEqual(RiverReach.draw(l,wet,1000,true,n->0),0,"blocked receiver spends no lake stock");
            t.assertValueEqual(RiverReach.available(l,second),original[0],"the remote bank still has the original volume");
            install(t,l,wet);install(t,l,second);
        }).thenWaitUntil(()->t.assertTrue(buckets(l,wet)==1&&buckets(l,second)==1,"both independently powered original pumps have filled their actual buckets"))
        .thenExecute(()->{
            var remaining=RiverReach.available(l,second);int maxSeep=(int)(1+(l.getGameTime()-at[0])/20)*chart[0].seepage();
            t.assertValueEqual(remaining,RiverReach.available(l,wet),"reading either bank includes both withdrawals");
            t.assertTrue(remaining>=original[0]-2000&&remaining<=original[0]-2000+maxSeep,"only real spring recovery may offset two buckets");
            t.assertTrue(l.getBlockState(wet).is(Blocks.WATER)&&l.getBlockState(second).is(Blocks.WATER),"lake balance changes without erasing natural source blocks");
            var patch=wet.west(3).above(6);set(l,patch.below(),Blocks.STONE.defaultBlockState());set(l,patch,Blocks.WATER.defaultBlockState());
            t.assertValueEqual(RiverReach.available(l,patch),0,"placing a water source above the same bank cannot mint an additional lake");
            int fake=RiverReach.draw(l,patch,1000,true,n->1000);t.assertValueEqual(fake,0,"placing a second artificial source cannot produce industrial water");
            System.out.println("NATURAL_LAKE_PASS blocks="+chart[0].area()+" original="+original[0]+"mB shelfY="+lake.level()+" worldSea="+l.getSeaLevel()+" actualBuckets="+buckets(l,wet)+"+"+buckets(l,second)+" remaining="+remaining+"mB sourceBlocksRemain=true fakeDelivered="+fake+"mB");
            for(var f:forced)l.setChunkForced(f.x(),f.z(),false);
        }).thenSucceed();
    }
}
