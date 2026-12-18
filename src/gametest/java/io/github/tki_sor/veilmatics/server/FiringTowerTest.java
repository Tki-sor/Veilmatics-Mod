package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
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
public final class FiringTowerTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"regenerative_kiln");
    @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,FiringTowerTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
        new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"workshop_test"),1300,0,true)));}
    record Yard(ServerLevel l,BlockPos p){
        BlockPos a(){return p.east();} BlockPos b(){return p.south(2).east(3);}
        void set(BlockPos q,Block k){l.setBlockAndUpdate(q,k.defaultBlockState());}
        void port(BlockPos q,Block k,Direction d){l.setBlockAndUpdate(q,k.defaultBlockState().setValue(FiringTower.FACE,d));}
        void shaft(BlockPos q,Direction exit){
            port(q,KILN_DRAW_ARCH.get(),exit);set(q.above(),FIRING_COURSE.get());port(q.above(2),KILN_CHARGE_BELL.get(),exit);
            set(q.above(3),Blocks.BARREL);set(q.relative(exit),Blocks.BARREL);
        }
        Container bin(BlockPos q){return (Container)l.getBlockEntity(q);}
        int count(BlockPos q,Item k){return bin(q).countItem(k);}
        int bricks(){return count(a().north(),Items.BRICK)+count(b().east(),Items.BRICK);}
        void feed(BlockPos q,Item k,int n){bin(q).setItem(0,new ItemStack(k,n));}
        void build(){
            port(p,CALCINING_FIREBOX.get(),NORTH);shaft(a(),NORTH);shaft(b(),EAST);set(p.north(),Blocks.BARREL);
            for(var q:List.of(p.south(),p.south(2),p.south(2).east(),p.south(2).east(2)))set(q,KILN_CROSSFLUE.get());
            // Offset upper return by a block to keep it away from the firebed.
            for(var q:List.of(a().above(2).east(),a().above(2).east(2),a().above(2).east(2).south()))set(q,KILN_CROSSFLUE.get());
        }
    }
    static void run(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(3,2,3));var y=new Yard(l,p);var x=y.a();var z=y.b();
        y.build();var graph=VoxelPlant.refresh(l,p);t.assertTrue(graph.formed(),"two offset shafts, one firebox");
        var lines=FiringTower.geometry(graph).banks();t.assertTrue(lines.size()==2&&lines.stream().allMatch(s->s.capacity()==4),"two genuine firing shafts");
        t.assertTrue(!Collections.disjoint(lines.getFirst().headers(),lines.getLast().headers()),"independent upper flue");
        y.feed(x.above(3),Items.CLAY_BALL,8);y.feed(z.above(3),Items.CLAY_BALL,8);
        y.feed(p.north(),Items.COAL,1);
        t.startSequence().thenWaitUntil(()->t.assertTrue(y.bricks()==12,"one coal fires twelve real bricks across three batches via recovered heat"))
        .thenExecuteAfter(65,()->{
            t.assertValueEqual(y.bricks(),12,"free operation must stop after fuel is exhausted");
            t.assertValueEqual(y.count(p.north(),Items.COAL),0,"one fuel paid");
            // A not-yet-fired, preheated fourth charge lives at an arch, not in the original barrel.
            int unburnt=y.count(x.above(3),Items.CLAY_BALL)+y.count(z.above(3),Items.CLAY_BALL);
            for(var q:List.of(x,z)){var load=ProcessBuffer.get(l,q,false).firingLoad;if(load!=null&&load.elapsed<load.duration)unburnt+=load.count;}
            t.assertValueEqual(unburnt,4,"all remaining raw clay recoverable");
            var old=ProcessBuffer.get(l,x,false).firingLoad!=null?x:z;
            var load=ProcessBuffer.get(l,old,false).firingLoad;t.assertTrue(load!=null&&load.count==4&&load.elapsed==-1,"preheat reserved against an actual waiting charge");
            // Owner reclaims that material by dismantling its physical arch.
            y.set(old,Blocks.AIR);y.port(old,KILN_DRAW_ARCH.get(),old.equals(x)?NORTH:EAST);
            y.set(x.above(2).east(),Blocks.AIR);VoxelPlant.refresh(l,p);
            var ll=FiringTower.geometry(VoxelPlant.read(l,p)).banks();
            t.assertTrue(ll.size()==2&&Collections.disjoint(ll.getFirst().headers(),ll.getLast().headers()),"lower fire line still works independently");
            y.feed(x.above(3),Items.COBBLESTONE,8);y.feed(z.above(3),Items.COBBLESTONE,8);y.feed(p.north(),Items.CHARCOAL,1);
        }).thenWaitUntil(()->t.assertTrue(y.count(x.north(),Items.STONE)+y.count(z.east(),Items.STONE)==8,"without upper flue one charcoal fires eight stone"))
        .thenExecuteAfter(80,()->{
            t.assertValueEqual(y.count(x.north(),Items.STONE)+y.count(z.east(),Items.STONE),8,"broken return grants no extra heat");
            t.assertValueEqual(y.count(x.above(3),Items.COBBLESTONE)+y.count(z.above(3),Items.COBBLESTONE),8,"unpaid input retained");
            // Expand the first shaft vertically; the controller and second branch remain intact.
            y.set(x.above(3),Blocks.AIR);y.set(x.above(2),FIRING_COURSE.get());y.set(x.above(3),FIRING_COURSE.get());
            y.port(x.above(4),KILN_CHARGE_BELL.get(),NORTH);y.set(x.above(5),Blocks.BARREL);var shape=VoxelPlant.refresh(l,p);
            var tall=FiringTower.geometry(shape).banks().stream().filter(s->s.arch().equals(x)).findFirst().orElseThrow();
            t.assertTrue(shape.formed()&&shape.bounds().y()==5&&tall.capacity()==8&&shape.parts().size()<35,"taller asymmetric shaft holds eight with same firebox");
            System.out.println("VEIL_SHAFT_KILN: 2 staggered shafts; 1 coal fired 12 real bricks, four clay still physically staged. Removed upper flue; 1 charcoal fired exactly 8 stone, eight raw cobblestone stayed in the feed. Extended first shaft to 5 high for an 8-place charge without moving core.");
        }).thenSucceed();
    }
}
