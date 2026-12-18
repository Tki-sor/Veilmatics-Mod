package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class FlywheelPressHandoffTest {
 private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","press_connected_expansion_handoff");
 @SubscribeEvent static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,FlywheelPressHandoffTest::test));}
 @SubscribeEvent static void cases(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
   new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),5700,0,true)));}
 static final class Ledger {
   final FlywheelPressLineFixture.Rig r;final GameTestHelper t;final Object first,box,cab;
   int stock;long frame;long low,high;long token,heldJ;double phase;
   boolean exposed=false; BlockState axle; final Set<Integer> wet=new TreeSet<>(); final Map<String,Integer> pusherCycles=new TreeMap<>();
   Ledger(GameTestHelper h,FlywheelPressLineFixture.Rig s){r=s;t=h;first=r.l.getBlockEntity(r.p);box=r.box(r.out(0));cab=r.controller();axle=r.l.getBlockState(r.source.link());}
   void feed(int x,int n){r.feed(x,n);stock+=n;}
   String note="start";void stage(String s){note=s;System.out.println("PRESS_HANDOFF_STAGE "+s+" ticks="+r.l.getGameTime()+" total="+r.total()+" bills="+(r.run()==null?"none":r.run().actualJ()));}
   void tick(){
      int sum=r.total();for(int x:r.active){sum+=r.box(r.in(x)).countItem(Items.IRON_INGOT)+r.laneWip(x);}
      t.assertTrue(stock==sum,"Real-world possession; gate "+note+" born="+stock+" owned="+sum);
      var b=r.shape();var run=r.run();if(run==null||b==null)return;
      if(run.working()&&run.enrolled().size()>1)high=Math.max(high,run.enrolled().size());
      if(r.active.size()>1&&run.working()&&run.enrolled().size()==1)low++;
      for(var bay:b.stations()){
        var q=bay.die();if(r.l.getBlockEntity(q) instanceof PressBayEntity bed && bed.finished()&&bed.portalCohort()!=0)wet.add(q.getX()-r.p.getX());
      }
      var e=r.l.getBlockEntity(r.p.east());boolean old=exposed;
      exposed=e instanceof PressBedSeat s&&s.occupied();
      if(exposed&&!old)pusherCycles.merge(note,1,Integer::sum);
      frame++;
      if(frame%450==0)System.out.println("PRESS_HANDOFF_WAIT "+note+" total="+r.total()+" supply="+stock+" shape="+b.stations().size()+" active="+r.active+" run="+run.pose()+" wip="+r.laneWip(0));
   }
   void geom(int... xs){
      var b=r.shape();t.assertTrue(b!=null,"Bridge must form at "+note+"; "+PortalPressPlan.read(VoxelPlant.read(r.l,r.cabinet)).issues());
      t.assertTrue(b.crown().size()==r.reach+1&&b.span()==2,"Actual fixed original span and continuous crown");
      t.assertTrue(r.controller()==cab&&r.l.getBlockEntity(r.p)==first&&r.box(r.out(0))==box,"Identity maintained");
      t.assertTrue(r.run()!=null&&r.drive.equals(r.run().motion(b).input())&&r.run().motion(b).shaft()&&b.drives().size()==1,"Exactly original finite WEST mechanical source");
      var set=new TreeSet<Integer>();for(var s:b.stations())set.add(s.die().getX()-r.p.getX());var expected=new TreeSet<Integer>();for(var x:xs)expected.add(x);
      t.assertTrue(set.equals(expected),"Actual seats "+set+" expected "+expected);
      var shape=VoxelPlant.read(r.l,r.cabinet);var defs=b.stations().stream().map(bay->{var d=bay.die();var ports=MachinePorts.resolve(r.l,d,r.l.getBlockState(d));return new PressBedRoute.Die(d,ports.side(MachinePorts.Role.FEED),ports.side(MachinePorts.Role.PRODUCT));}).toList();
      var routes=PressBedRoute.read(shape,defs);var slides=b.stepSweeps(0,1,Map.of()).stream().filter(s->s.id().startsWith("portal_slide_")).toList();
      t.assertTrue(slides.size()==xs.length&&routes.feeds().size()==xs.length&&routes.ejects().size()==xs.length,"No ghost slides/feed/ejects");
      for(int x:xs){
         var d=r.die(x);t.assertTrue(slides.stream().anyMatch(v->v.id().equals(PortalPressPlan.slideId(d))&&v.box().minX>=d.getX()-.1&&v.box().maxX<=d.getX()+1.1),"Local sweep "+d);
         var route=routes.ejects().get(d);t.assertTrue(route!=null&&route.throat().at().equals(d.east())&&route.end().at().equals(d.east().north())&&route.outside().equals(d.east().north(2)),"Actual lateral turn "+d);
      }
      t.assertTrue(Math.abs(PortalPressArtSample.wheel(b).radius()-.812)<1e-8,"Same single A+ wheel diameter on all forms, not legacy wide frame");
   }
   void done(int num){t.assertTrue(r.total()==num&&stock==num&&!r.run().working()&&r.run().pieces()==num&&r.run().actualJ()==(long)num*3600,"Actual "+num+" plates/wip/cost at "+note+" result="+r.total()+" joules="+r.run().actualJ());}
 }
 static void test(GameTestHelper t){
    var l=t.getLevel();var r=FlywheelPressLineFixture.prepare(l,t.absolutePos(new BlockPos(8,8,8)));var w=new Ledger(t,r);
    t.onEachTick(w::tick);t.startSequence().thenWaitUntil(()->w.geom(0)).thenExecute(()->{w.stage("one-empty-bin");w.feed(0,1);})
      .thenWaitUntil(()->w.done(1)).thenExecute(()->{w.stage("continuous-two");w.feed(0,2);})
      .thenWaitUntil(()->w.done(3)).thenExecute(()->{
          t.assertTrue(w.pusherCycles.getOrDefault("one-empty-bin",0)==1&&w.pusherCycles.getOrDefault("continuous-two",0)==2,"One server pusher acceptance per finished part");
          w.stage("blocking");l.setBlockAndUpdate(r.die(0).east().north(2),Blocks.STONE.defaultBlockState());w.feed(0,1);
      }).thenWaitUntil(()->{var end=(PressBedSeat)l.getBlockEntity(r.die(0).east().north());t.assertTrue(r.total()==3&&end.shown(0).is(IRON_PLATE.get())&&!end.occupiedMoving(),"One settled plate waiting at the real refused output");})
      .thenExecuteAfter(30,()->{var end=(PressBedSeat)l.getBlockEntity(r.die(0).east().north());t.assertTrue(r.total()==3&&r.laneWip(0)==1&&end.shown(0).is(IRON_PLATE.get())&&!end.occupiedMoving()&&r.run().actualJ()==14400,"Refused plate did not disappear, retry lateral animation or rebill");w.stage("unblock");l.setBlockAndUpdate(r.die(0).east().north(2),BELT.get().defaultBlockState().setValue(TransportBlock.FACING,NORTH));})
      .thenWaitUntil(()->w.done(4)).thenExecute(()->{w.stage("empty-span");r.extend(2);}).thenWaitUntil(()->w.geom(0))
      .thenExecute(()->{w.feed(0,1);}).thenWaitUntil(()->w.done(5))
      .thenExecute(()->{w.stage("two");r.add(2);}).thenWaitUntil(()->w.geom(0,2))
      .thenExecute(()->{w.feed(0,1);w.feed(2,1);}).thenWaitUntil(()->w.done(7))
      .thenExecute(()->{w.stage("move");r.remove(2);r.extend(3);r.add(3);})
      .thenWaitUntil(()->{w.geom(0,3);t.assertTrue(l.isEmptyBlock(r.die(2))&&l.isEmptyBlock(r.ram(2)),"No old bed or ram remnant after moving");
         var b=r.shape();t.assertTrue(b.stations().stream().noneMatch(x->x.die().equals(r.die(2))),"No phantom old station");})
      .thenExecute(()->{w.feed(3,1);}).thenWaitUntil(()->w.done(8))
      .thenExecute(()->{w.stage("unequal-three");r.extend(7);r.add(7);}).thenWaitUntil(()->w.geom(0,3,7))
      .thenExecute(()->{w.feed(0,1);w.feed(3,1);w.feed(7,1);}).thenWaitUntil(()->w.done(11))
      .thenExecute(()->{w.stage("stop-axis");w.feed(7,1);})
      .thenWaitUntil(()->t.assertTrue(r.run().working()&&r.run().pose().progress(l.getGameTime())>.05&&r.run().pose().progress(l.getGameTime())<.45,"Paid live token ready for source cut"))
      .thenExecute(()->{l.setBlockAndUpdate(r.source.link(),Blocks.AIR.defaultBlockState());})
      .thenWaitUntil(()->{var run=r.run();t.assertTrue(run.working()&&run.pose().phase()==PortalPressCycle.Phase.STARVED,"Unpowered common axis must wait"); w.token=run.pose().token();w.phase=run.pose().progress(l.getGameTime());w.heldJ=run.actualJ();})
      .thenExecuteAfter(25,()->{t.assertTrue(r.run().pose().token()==w.token&&Math.abs(r.run().pose().progress(l.getGameTime())-w.phase)<1e-6&&r.run().actualJ()==w.heldJ&&r.total()==11,"Broken shaft preserves paid motion and real work");l.setBlockAndUpdate(r.source.link(),w.axle);})
      .thenWaitUntil(()->w.done(12))
      .thenExecute(()->{w.stage("remove-middle");r.remove(3);}).thenWaitUntil(()->{w.geom(0,7);t.assertTrue(l.isEmptyBlock(r.ram(3))&&l.isEmptyBlock(r.die(3)),"Removed middle remains clear");})
      .thenExecute(()->{w.feed(0,1);w.feed(7,1);}).thenWaitUntil(()->w.done(14))
      .thenExecute(()->{w.stage("die-clearance");w.feed(7,1);})
      .thenWaitUntil(()->{var run=r.run();var pos=run.pose();var bed=(PressBayEntity)l.getBlockEntity(r.die(7));
          t.assertTrue(run.working()&&pos.progress(l.getGameTime())>.5&&pos.progress(l.getGameTime())<.90&&bed.finished()&&bed.portalCohort()==pos.token(),"Real part is formed but still captured in the sweep");})
      .thenExecute(()->{var at=r.die(7).east();l.setBlockAndUpdate(at,l.getBlockState(at).setValue(PressBedTransferBlock.FACING,WEST));r.refresh();})
      .thenWaitUntil(()->{var bed=(PressBayEntity)l.getBlockEntity(r.die(7));t.assertTrue(!r.run().working()&&bed.finished()&&bed.portalCohort()==0&&bed.visibleCount()==1&&r.total()==14,"Turned discharge keeps one finished item on far die");})
      .thenExecute(()->w.feed(0,1))
      .thenExecuteAfter(40,()->{var bed=(PressBayEntity)l.getBlockEntity(r.die(7));
          t.assertTrue(!r.run().working()&&bed.finished()&&bed.visibleCount()==1&&r.total()==14&&r.laneWip(0)+r.box(r.in(0)).countItem(Items.IRON_INGOT)==1&&r.run().actualJ()==15*3600,"Retained part blocks all shared head travel without charging second blank");
          l.setBlockAndUpdate(r.cabinet.south(),Blocks.REDSTONE_BLOCK.defaultBlockState());
          var at=r.die(7).east();l.setBlockAndUpdate(at,l.getBlockState(at).setValue(PressBedTransferBlock.FACING,NORTH));r.refresh();})
      .thenWaitUntil(()->{var seat=(PressBedSeat)l.getBlockEntity(r.die(7).east());t.assertTrue(seat.occupiedMoving()&&seat.shown(0).is(IRON_PLATE.get())&&r.die(7).equals(seat.previous())&&seat.pose().duration()==0&&seat.authoritativeProgress()==0,"Cabinet STOP at actual transfer: pose is parked at zero, not predicting its destination");})
      .thenExecuteAfter(25,()->{var seat=(PressBedSeat)l.getBlockEntity(r.die(7).east());t.assertTrue(seat.occupiedMoving()&&seat.authoritativeProgress()==0&&seat.pose().duration()==0&&r.total()==14&&r.run().actualJ()==54000,"Disabled seat remained at origin for 25 ticks; retained material billed once");l.setBlockAndUpdate(r.cabinet.south(),Blocks.AIR.defaultBlockState());})
      .thenWaitUntil(()->w.done(16))
      .thenExecute(()->{
         t.assertTrue(w.wet.containsAll(Set.of(0,2,3,7))&&w.low>0&&w.high>=2,"Paid actual simultaneous group, underfed group, all local dies formed");
         t.assertTrue(r.box(r.p.offset(-1,0,4)).countItem(IRON_PLATE.get())==r.bank.values().stream().mapToInt(Integer::intValue).sum(),"Real connection/deconstruction retained all archived physical output");
         System.out.println("PRESS_HANDOFF_FINAL input=16 dieClearanceHold=40 redstoneHoldAtActualOrigin=25 totalBoxed="+r.total()+" acceptedBillJ="+r.run().actualJ()+" strokes="+r.run().strokes()+" maxEnrolled="+w.high+" soloTicks="+w.low+" xOffsetAtBottom="+w.wet+" firstPusherEntriesByPhase="+w.pusherCycles+" verifiedTicks="+w.frame+" lowHoldJ="+w.heldJ+" oldCentersCleared=2,3 operatingCenters=0,7");
      }).thenSucceed();
 }
}
