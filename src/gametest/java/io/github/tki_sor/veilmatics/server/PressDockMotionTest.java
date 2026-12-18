package io.github.tki_sor.veilmatics.server;

import static net.minecraft.core.Direction.NORTH;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// A real billet pauses between two of the moved upper rollers. An actual
/// head stop and a person-sized obstruction are separate from a full outlet.
@EventBusSubscriber(modid="veilmatics")
public final class PressDockMotionTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","press_dock_paid_roll_pause");
    @SubscribeEvent static void function(RegisterEvent e){
        e.register(Registries.TEST_FUNCTION,r->r.register(ID,PressDockMotionTest::run));
    }
    @SubscribeEvent static void cases(RegisterGameTestsEvent e){
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
            new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1600,0,true)));
    }
    private static void run(GameTestHelper h){
        var l=h.getLevel();
        var p=h.absolutePos(new BlockPos(6,6,5));
        var line=PressTowerProof.install(l,p);
        PressTowerProof.convertB(line);
        var driveStop=line.head().relative(NORTH);
        var from=p.offset(0,5,4);var to=p.offset(1,5,4);
        long[] heldWork={0,0};double[] positions={0,0};ArmorStand[] obstruction={null};
        h.startSequence().thenWaitUntil(()->{
            h.assertTrue(MechanicalPressBlock.active(l,p)&&MechanicalPressBlock.active(l,line.movingBoiler()),
                "Live press parts are ticking in the native world");
            h.assertTrue(line.plan().flights().size()==1&&!line.cabinet().lifts().isEmpty(),
                "B has one continuous lift and its two supported extra rollers");
        }).thenExecute(()->PressTowerProof.send(line))
          .thenWaitUntil(()->{
            var c=line.cabinet().lifts().getFirst();
            var f=line.plan().flights().getFirst();
            var view=c.picture(f);var q=view.slide().progress(l.getGameTime());
            h.assertTrue(c.phase()==PressLiftCarriage.Phase.UNLOAD&&from.equals(view.prior())&&to.equals(view.roller())&&q>=.2&&q<=.4,
                "Paid actual stock must be visibly between the first and second upper rollers: "+c.phase()+" "+q);
            h.assertTrue(c.cargo().is(Items.IRON_INGOT)&&c.dropCount()==0&&line.upperPressOutput().isEmpty(),
                "The real billet is in the machine, not ahead in the finishing bay");
        }).thenExecute(()->l.setBlockAndUpdate(driveStop,Blocks.REDSTONE_BLOCK.defaultBlockState()))
          .thenWaitUntil(()->{
            var c=line.cabinet().lifts().getFirst();
            var view=c.picture(line.plan().flights().getFirst());
            var q=view.slide().progress(l.getGameTime());
            h.assertTrue(c.phase()==PressLiftCarriage.Phase.STARVED&&view.slide().duration()==0&&q>.15&&q<.75,
                "The physical head cutoff must hold the earned part-motion, not land the item: "+c.phase()+" "+q);
            positions[0]=q;heldWork[0]=c.transferJ();heldWork[1]=c.liftJ();
        }).thenExecuteAfter(26,()->{
            var c=line.cabinet().lifts().getFirst();
            var view=c.picture(line.plan().flights().getFirst());
            h.assertTrue(view.slide().progress(l.getGameTime())==positions[0]&&c.transferJ()==heldWork[0]
                          &&c.liftJ()==heldWork[1]&&c.cargo().is(Items.IRON_INGOT)&&c.dropCount()==0,
                "Waiting longer than a whole window moves no stock and pays for nothing");
            l.setBlockAndUpdate(driveStop,Blocks.AIR.defaultBlockState());
        }).thenWaitUntil(()->{
            var c=line.cabinet().lifts().getFirst();var view=c.picture(line.plan().flights().getFirst());
            var q=view.slide().progress(l.getGameTime());
            h.assertTrue(c.phase()==PressLiftCarriage.Phase.UNLOAD&&q>positions[0]+.03&&q<.80&&c.transferJ()==heldWork[0],
                "Resume the same paid segment and same stock without buying a replacement pulse: "+q);
        }).thenExecute(()->{
            // The real figure occupies the joint between consecutive
            // installed metal parts, not the adjacent underpass.
            var pos=new ArmorStand(l,to.getX(),to.getY()+.48,to.getZ()+.5);
            pos.setNoGravity(true);l.addFreshEntity(pos);obstruction[0]=pos;
        }).thenWaitUntil(()->{
            var c=line.cabinet().lifts().getFirst();var f=line.plan().flights().getFirst();var view=c.picture(f);
            double q=view.slide().progress(l.getGameTime());
            h.assertTrue(c.phase()==PressLiftCarriage.Phase.OBSTRUCTED&&view.slide().duration()==0&&q>positions[0]&&q<1.0,
                "An actual actor in the seam stops this one segment after it has resumed: "+q);
            h.assertTrue(line.plan().clearance().checkActive(l,PressTowerLiftPlan.seamId(from,to))!=null,
                "There is a surveyed narrow safety seam, not merely unrelated endpoint tests");
            positions[1]=q;
        }).thenExecuteAfter(20,()->{
            var c=line.cabinet().lifts().getFirst();var f=line.plan().flights().getFirst();
            h.assertTrue(c.picture(f).slide().progress(l.getGameTime())==positions[1]&&c.transferJ()==heldWork[0]
                         &&c.dropCount()==0&&line.upperPressOutput().isEmpty(),
                "Physical jam retains the paid piece instead of handing it off through the actor");
            obstruction[0].discard();
        }).thenWaitUntil(()->{
            var c=line.cabinet().lifts().getFirst();
            h.assertTrue(c.dropCount()==1&&!c.occupied()&&line.upperPressOutput().countItem(
                io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.IRON_PLATE.get())==1,
                "Exactly one real part reaches the original upper punch and yields one plate");
            h.assertValueEqual(c.transferJ(),4L*PressLiftDrum.STEP_J,"Exactly one load and three real roller steps paid");
            h.assertTrue(line.feed().isEmpty(),"The original input is debited once");
            System.out.println("PRESS_DOCK_PAID_ROLL_PASS cut_fraction="+positions[0]+" seam_fraction="+positions[1]
                +" cut_ticks=26 seam_ticks=20 joules_at_both_holds="+heldWork[0]+" total_roll_J="+c.transferJ()+
                " upper_plates=1 actual_stock_once=true");
        }).thenSucceed();
    }
}
