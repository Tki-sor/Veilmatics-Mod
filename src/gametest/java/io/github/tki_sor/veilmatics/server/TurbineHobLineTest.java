package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.SteamTrainProductionTest.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static net.minecraft.core.Direction.*;
import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// A finite coal boiler, the assembled three-stage turbine, its ordinary
/// two-span feeder, and a real branching hob share a single energy account.
@EventBusSubscriber(modid="veilmatics")
public final class TurbineHobLineTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","wet_turbine_to_gang_hob");
    @SubscribeEvent static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,TurbineHobLineTest::run));}
    @SubscribeEvent static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
            new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1000,0,true)));}
    private static void run(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(8,6,8)).above(9);
        var pins=new ArrayList<ChunkPos>(); for(int x=p.west(10).getX()>>4;x<=(p.east(10).getX()>>4);x++)for(int z=p.north(10).getZ()>>4;z<=(p.south(10).getZ()>>4);z++){
            if(l.setChunkForced(x,z,true))pins.add(new ChunkPos(x,z));l.getChunk(x,z);}
        Works[] line={null}; Container[] bins=new Container[2];
        long[] stopped={0};
        t.startSequence().thenWaitUntil(()->t.assertTrue(PowerCableBlock.activePosition(l,p.west(7))&&PowerCableBlock.activePosition(l,p.east(6)),"workshop chunks ready"))
        .thenExecute(()->{
            var w=build(l,p,SteamTrainDrawings.Arrangement.FLOOR,t::assertTrue);line[0]=w;
            var bed=w.cell();put(l,bed,GEAR_LATHE.get());var state=l.getBlockState(bed);
            t.assertTrue(MachinePorts.resolve(l,bed,state).with(FEED,SOUTH).with(PRODUCT,NORTH).with(POWER,EAST).write(l,bed,state),"the hob's feed and discharge do not share its generator cable");
            set(l,bed.west(),INDEXING_HEAD.get().defaultBlockState().setValue(ToolRackBlock.FACING,EAST));
            set(l,bed.west(2),INDEXING_HEAD.get().defaultBlockState().setValue(ToolRackBlock.FACING,EAST));
            set(l,bed.west(2).south(),INDEXING_HEAD.get().defaultBlockState().setValue(ToolRackBlock.FACING,NORTH));
            t.assertValueEqual(IndexingHeadBlock.size(IndexingHeadBlock.rack(l,bed)),4,"bent four-spindle bed");
            bins[0]=cargo(l,bed.south());bins[1]=cargo(l,bed.north());bins[0].clearContent();bins[1].clearContent();
            feed(w.coal(),Items.COAL,3);
            w.water().setItem(1,new ItemStack(Items.WATER_BUCKET));w.water().setItem(2,new ItemStack(Items.WATER_BUCKET));w.water().setChanged();
            feed(bins[0],STEEL_PLATE.get(),2);
        }).thenWaitUntil(()->t.assertTrue(bins[1].countItem(STEEL_GEAR.get())==4,"the steam train turns two loaded spindles into two actual gear pairs"))
        .thenExecute(()->{var r=line[0].wheel();stopped[0]=r.strokes();
            t.assertTrue(r.deliveredJ()==16000 && bins[0].isEmpty(),"two plates and exactly 16 kJ");
        }).thenExecuteAfter(45,()->{
            var r=line[0].wheel();t.assertTrue(r.strokes()==stopped[0] && r.deliveredJ()==16000,"removing the load stops fresh steam admissions and power billing");
            feed(bins[0],STEEL_PLATE.get(),1);
        }).thenWaitUntil(()->t.assertTrue(bins[1].countItem(STEEL_GEAR.get())==6,"refeeding one real plate restores the generation and cut"))
        .thenExecute(()->{
            var w=line[0];var r=w.wheel();t.assertTrue(r.deliveredJ()==24000 && r.admittedJ()>=r.deliveredJ()+r.joules() && r.strokes()>0,"single plant bill for six gears");
            t.assertTrue(w.coal().countItem(Items.COAL)<3 && w.water().countItem(Items.BUCKET)>0 && bins[0].isEmpty(),"ordinary fuel, water and steel plates were consumed");
            System.out.println("B_TURBINE_HOB_PASS plates=3 gears=6 electric_J="+r.deliveredJ()+" steam_J="+r.admittedJ()+" admissions="+r.strokes()+" idle_admissions=0");
            for(var q:pins)l.setChunkForced(q.x(),q.z(),false);
        }).thenSucceed();
    }
}
