package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.IRON_PLATE;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.POWER_CABLE;
import io.github.tki_sor.veilmatics.simulation.PressRamTravel;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// Paid stroke timing on a proper two-bay press and a genuine steam generator.
@EventBusSubscriber(modid="veilmatics")
public final class PressRamReceiptTest {
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","press_ram_paid_travel_and_recovery");
    @SubscribeEvent static void fn(RegisterEvent e){
        e.register(Registries.TEST_FUNCTION,r->r.register(ID,PressRamReceiptTest::run));
    }
    @SubscribeEvent static void cases(RegisterGameTestsEvent e){
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
            new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),800,0,true)));
    }
    static void run(GameTestHelper h){
        var l=h.getLevel();
        var rig=PressHallShapeTest.install(l,PressHallShapeTest.draft(h.absolutePos(new BlockPos(5,5,5)),0),0);
        var p=rig.dies().getFirst();var obstacle=p.above(2);var cable=rig.control().west();
        var bed=(PressBayEntity)l.getBlockEntity(p);
        var source=rig.inputs().getFirst();var output=rig.outputs().getFirst();
        source.setItem(0,new ItemStack(Items.IRON_INGOT));source.setChanged();
        var route=l.getBlockState(cable);
        int[] freeze={0,0,0};
        long[] invoices={-1,-1,-1};
        h.onEachTick(()->{
            int due=bed.paid(),i=due==2400?0:due==3600?1:due==4200?2:-1;
            if(i>=0&&invoices[i]<0)invoices[i]=l.getGameTime();
        });
        h.startSequence().thenWaitUntil(()->h.assertTrue(bed.paid()==1200&&bed.travelledTicks()>=1&&bed.motionPending(),"The first funded stroke has actually begun"))
            .thenExecute(()->{
                freeze[0]=bed.travelledTicks();
                h.assertTrue(freeze[0]<PressRamTravel.TICKS&&output.isEmpty()&&source.isEmpty(),"No product before physical return");
                l.setBlockAndUpdate(cable,Blocks.AIR.defaultBlockState());
            }).thenWaitUntil(()->h.assertTrue(bed.phase()==PressBayEntity.Phase.STARVED,"A severed real conductor holds the shoe"))
            .thenExecuteAfter(12,()->{
                h.assertTrue(bed.travelledTicks()==freeze[0]&&bed.paid()==1200&&output.isEmpty(),"Disconnect keeps the actual paid coordinate and billet");
                h.assertValueEqual(EnergyBuffer.storedJ(l,rig.boiler(),l.getBlockState(rig.boiler())),30800,"No billing during disconnected wait");
                l.setBlockAndUpdate(obstacle,Blocks.GLASS.defaultBlockState());
                l.setBlockAndUpdate(cable,PowerCableBlock.connections(l,cable,route,Set.of()));
            }).thenWaitUntil(()->h.assertTrue(bed.phase()==PressBayEntity.Phase.OBSTRUCTION,"An actual glass block intersects the moving die"))
            .thenExecuteAfter(12,()->{
                h.assertTrue(bed.travelledTicks()==freeze[0]&&bed.paid()==1200&&output.isEmpty(),"A physical obstruction preserves the accepted interval");
                l.setBlockAndUpdate(obstacle,Blocks.AIR.defaultBlockState());
            }).thenWaitUntil(()->h.assertTrue(bed.paid()==PressDieWork.FLAT.workJ(3)&&bed.motionPending()&&output.isEmpty(),
                    "The final joules cannot mint a plate while the ram is still returning"))
            .thenExecute(()->{
                freeze[1]=bed.travelledTicks();
                h.assertTrue(!bed.finished()&&bed.stockKind()==1,"Real workpiece remains the billet until the motion receipt completes");
            }).thenWaitUntil(()->h.assertValueEqual(output.countItem(IRON_PLATE.get()),1,"Exactly one actual plate arrived after the whole stroke"))
            .thenExecuteAfter(12,()->{
                freeze[2]=EnergyBuffer.storedJ(l,rig.boiler(),l.getBlockState(rig.boiler()));
                h.assertTrue(source.isEmpty()&&rig.outputs().getLast().isEmpty()&&bed.paid()==0,"No duplication or silent work on the unused bay");
                h.assertValueEqual(freeze[2],32000-PressDieWork.FLAT.workJ(3),"Pause and restart require no second payment");
                h.assertTrue(invoices[0]>=0&&invoices[1]-invoices[0]==PressRamTravel.TICKS
                    &&invoices[2]-invoices[1]==PressRamTravel.TICKS,
                    "Normal movement still takes consecutive paid windows, never half-speed: "+java.util.Arrays.toString(invoices));
                System.out.println("PRESS_RAM_REAL_RECEIPT cut_after_ticks="+freeze[0]+" final_payment_ticks="+freeze[1]+" product=1 fed=1 actual_J="+(32000-freeze[2])+" physical_glass_pause=true adjacent_billing_ticks="+(invoices[2]-invoices[1]));
            }).thenSucceed();
    }
}
