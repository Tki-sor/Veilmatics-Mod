package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class BucketElevatorTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","bucket_elevator_native_circuit");
    @SubscribeEvent public static void fn(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,BucketElevatorTest::run));}
    @SubscribeEvent public static void register(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1600,0,true)));}
    private static void power(GameTestHelper h,BlockPos head){
        var l=h.getLevel();var cell=head.west();var state=POWER_ACCUMULATOR.get().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,EAST).setValue(PowerAccumulatorBlock.CHARGE,1);
        l.setBlockAndUpdate(cell,state);h.assertTrue(EnergyBuffer.storeJ(l,cell,state,32_000),"charged real drive");
    }
    private static Container bin(ServerLevel l,BlockPos p){return (Container)l.getBlockEntity(p);}
    private static BucketFlight base(ServerLevel l,BlockPos p){return (BucketFlight)l.getBlockEntity(p);}
    static void run(GameTestHelper h){
        var l=h.getLevel();var p=h.absolutePos(new BlockPos(7,0,7)).atY(215);var supply=p.north();
        var t4=p.above(4);var t7=p.above(7);var o4=t4.east();var chute=t7.south();var dest=chute.below();
        var hold=new ArrayList<ChunkPos>();
        for(int x=(p.getX()-5)>>4;x<=(p.getX()+5)>>4;x++)for(int z=(p.getZ()-5)>>4;z<=(p.getZ()+5)>>4;z++)if(l.setChunkForced(x,z,true))hold.add(new ChunkPos(x,z));
        var marker=new long[1];
        h.startSequence().thenWaitUntil(()->{for(var c:hold)h.assertTrue(MechanicalPressBlock.active(l,new BlockPos(c.x()*16+8,215,c.z()*16+8)),"chunks active");}).thenExecute(()->{
            l.setBlockAndUpdate(p,BUCKET_BOOT.get().defaultBlockState().setValue(PalletFrameBlock.FACE,NORTH));
            l.setBlockAndUpdate(supply,Blocks.BARREL.defaultBlockState());bin(l,supply).setItem(0,new ItemStack(Items.BOOK,1));bin(l,supply).setItem(1,new ItemStack(Items.RAW_IRON,17));
            for(int i=1;i<4;i++)l.setBlockAndUpdate(p.above(i),BUCKET_CHAIN_SECTION.get().defaultBlockState());
            l.setBlockAndUpdate(t4,BUCKET_ELEVATOR_HEAD.get().defaultBlockState().setValue(PalletFrameBlock.FACE,EAST));
            power(h,t4);
        }).thenWaitUntil(()->{
            var f=base(l,p);h.assertTrue(f.carried()>=8,"two distinct buckets in flight");
        }).thenExecute(()->{l.setBlockAndUpdate(t4.west(),Blocks.AIR.defaultBlockState());})
        .thenIdle(3).thenExecute(()->{marker[0]=base(l,p).saveWithFullMetadata(l.registryAccess()).getIntOr("travel",-1);})
        .thenIdle(10).thenExecute(()->{
            var f=base(l,p);var tag=f.saveWithFullMetadata(l.registryAccess());h.assertValueEqual(tag.getIntOr("travel",-2),(int)marker[0],"power loss holds chain");
            var copy=(BucketFlight)BlockEntity.loadStatic(p,f.getBlockState(),tag,l.registryAccess());h.assertTrue(copy!=null&&copy.carried()==f.carried(),"occupied cells survive serialization");
            power(h,t4);
        }).thenWaitUntil(()->h.assertTrue(base(l,p).status().getString().contains("discharge")||base(l,p).getUpdateTag(l.registryAccess()).getIntOr("state",-1)==4,"closed discharge holds the next full bucket"))
        .thenExecute(()->{
            l.setBlockAndUpdate(t4.west(),Blocks.AIR.defaultBlockState());
            l.setBlockAndUpdate(o4,Blocks.BARREL.defaultBlockState());
        }).thenIdle(12).thenExecute(()->{
            h.assertValueEqual(bin(l,o4).countItem(Items.RAW_IRON),0,"reopening an outlet cannot tip a bucket during a power cut");power(h,t4);
        })
        .thenWaitUntil(()->h.assertValueEqual(bin(l,o4).countItem(Items.RAW_IRON),17,"including last one-piece bucket"))
        .thenExecute(()->{
            h.assertValueEqual(bin(l,supply).countItem(Items.BOOK),1,"foreign item remains at source");l.setBlockAndUpdate(t4.west(),Blocks.AIR.defaultBlockState());
            for(int i=4;i<7;i++)l.setBlockAndUpdate(p.above(i),BUCKET_CHAIN_SECTION.get().defaultBlockState());
            l.setBlockAndUpdate(t7,BUCKET_ELEVATOR_HEAD.get().defaultBlockState().setValue(PalletFrameBlock.FACE,SOUTH));
            l.setBlockAndUpdate(chute,CHUTE.get().defaultBlockState());l.setBlockAndUpdate(dest,Blocks.BARREL.defaultBlockState());power(h,t7);
            bin(l,supply).setItem(1,new ItemStack(Items.RAW_COPPER,17));
        }).thenWaitUntil(()->h.assertValueEqual(bin(l,dest).countItem(Items.RAW_COPPER),17,"7-high circuit feeds a real redirected chute"))
        .thenExecute(()->{
            h.assertValueEqual(base(l,p).carried(),0,"both deliveries complete");
            System.out.println("BUCKET_ELEVATOR_NATIVE_PASS 4 to 7 levels, east to south, at least 2 loaded buckets, no power moved 0, blocked ore retained, 17 iron and 17 copper including tails, real chute; unsupported book remained.");
            for(var c:hold)l.setChunkForced(c.x(),c.z(),false);
        }).thenSucceed();
    }
}
