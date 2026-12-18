package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class KilnDryingTest {
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","real_kiln_drying_racks");
    @SubscribeEvent public static void funcs(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,KilnDryingTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1400,0,true)));}
    static void run(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(7,6,7));var y=new FiringTowerTest.Yard(l,p);y.build();
        var first=y.a().above(2).east().north();var turn=first.north();var high=turn.above();var cold=p.south().west();
        var racks=List.of(first,turn,high,cold);for(var q:racks){
            y.port(q,KILN_DRYING_RACK.get(),q.equals(cold)?SOUTH:EAST);
            var front=q.equals(cold)?SOUTH:EAST;var feed=q.relative(front.getOpposite());
            y.set(feed,Blocks.BARREL);y.feed(feed,Items.KELP,4);
            if(q.equals(high)){
                var out=q.relative(front);y.l().setBlockAndUpdate(out,BELT.get().defaultBlockState().setValue(TransportBlock.FACING,front));y.set(out.relative(front),Blocks.BARREL);
            }else y.set(q.relative(front),Blocks.BARREL);
        }
        var ends=List.of(first.east(),turn.east(),high.east(2));var shape=VoxelPlant.refresh(l,p);
        t.assertTrue(shape.formed()&&shape.bounds().y()>=4,"two real staggered firing shafts and three unequal tray heights form around an open service aisle");
        var layout=FiringTower.geometry(shape);
        t.assertTrue(layout.banks().size()==2&&layout.banks().stream().allMatch(b->b.headers().stream().anyMatch(h->layout.trays().getOrDefault(h,List.of()).contains(high))),"upper flue really reaches the raised tray");
        t.assertTrue(layout.banks().stream().noneMatch(b->b.headers().stream().anyMatch(h->layout.trays().getOrDefault(h,List.of()).contains(cold))),"the firebox duct cannot impersonate exhaust");
        java.util.function.IntSupplier dried=()->ends.stream().mapToInt(q->y.count(q,Items.DRIED_KELP)).sum(), wet=()->racks.stream().mapToInt(q->y.count(q.relative(q.equals(cold)?NORTH:WEST),Items.KELP)).sum();
        y.feed(y.a().above(3),Items.CLAY_BALL,4);y.feed(y.b().above(3),Items.COBBLESTONE,4);
        t.startSequence().thenExecuteAfter(60,()->{
            t.assertTrue(dried.getAsInt()==0&&wet.getAsInt()==16,"a built hot-gas gallery cannot dry food with no firing");
            y.feed(p.north(),Items.COAL,1);
        }).thenWaitUntil(()->{
            var a=ProcessBuffer.get(l,y.a(),false).firingLoad;var b=ProcessBuffer.get(l,y.b(),false).firingLoad;
            t.assertTrue(a!=null&&a.elapsed==-1||b!=null&&b.elapsed==-1,"one real second charge took the primary exhaust");
        }).thenExecute(()->{
            t.assertTrue(dried.getAsInt()==0&&wet.getAsInt()==16,"when the waiting kiln took both units of heat, no rack also spends them");
        }).thenWaitUntil(()->{
            t.assertTrue(y.bricks()==4&&y.count(y.b().east(),Items.STONE)+y.count(y.a().north(),Items.STONE)==4&&dried.getAsInt()==2,"only the second firing gives two spare units to drying");
        }).thenExecute(()->{
            t.assertValueEqual(wet.getAsInt(),14,"only two real kelp debited");
            y.feed(y.a().above(3),Items.CLAY_BALL,2);
        }).thenWaitUntil(()->{
            t.assertTrue(y.bricks()==6&&dried.getAsInt()==3,"last two fuel units fire clay and free one more real drying slot");
        }).thenExecute(()->{
            t.assertTrue(ends.stream().allMatch(q->y.count(q,Items.DRIED_KELP)==1),"three bays take turns; the stacked bay crosses a real output belt");
            t.assertTrue(wet.getAsInt()==13&&y.count(cold.north(),Items.KELP)==4,"no wet kelp taken by the firebox-side rack");
            y.set(y.a().above(2).east(),Blocks.AIR);VoxelPlant.refresh(l,p);
            y.feed(y.a().above(3),Items.CLAY_BALL,4);y.feed(p.north(),Items.CHARCOAL,1);
        }).thenWaitUntil(()->{t.assertTrue(y.bricks()==10,"kiln itself continues after the upper duct is taken out");}).thenExecuteAfter(55,()->{
            t.assertTrue(dried.getAsInt()==3&&wet.getAsInt()==13&&y.count(cold.south(),Items.DRIED_KELP)==0,"no heat arrives after disconnection and none remains banked");
            System.out.println("KILN_RACK_PASS upperPreheated=2 heatToDryers=3 initialKelp=16 wetRemaining=13 driedInBins=3 beltDelivered=1 bricks=10 stone=4 lowerDuctDry=0 cutUpperDry=0");t.succeed();
        });
    }
}
