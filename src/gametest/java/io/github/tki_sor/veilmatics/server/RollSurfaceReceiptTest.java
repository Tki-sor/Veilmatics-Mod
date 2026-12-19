package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import io.github.tki_sor.veilmatics.simulation.RolledSection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class RollSurfaceReceiptTest{
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","cold_mill_paid_surface");
    @SubscribeEvent public static void fn(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,RollSurfaceReceiptTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(
            ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),
            Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),600,0,true)));}
    private static Container box(ServerLevel l,BlockPos p){
        l.setBlockAndUpdate(p,Blocks.BARREL.defaultBlockState());return (Container)l.getBlockEntity(p);
    }
    public static void run(GameTestHelper t){
        var l=t.getLevel();var b=t.absolutePos(new BlockPos(7,3,6));var h=b.above();
        var belt=BELT.get().defaultBlockState().setValue(TransportBlock.FACING,WEST);
        l.setBlockAndUpdate(b,belt);
        var in=box(l,b.east());var out=box(l,b.west());
        for(int i=0;i<out.getContainerSize();i++)out.setItem(i,new ItemStack(Items.DIRT,64));
        var head=ROLL_STAND.get().defaultBlockState().setValue(RollStandBlock.FACING,WEST);
        head=RollStandBlock.align(l,h,head); t.assertTrue(head!=null&&head.getValue(RollStandBlock.FITTED),"Freestanding roll stand fits its prepared casting recess"); l.setBlockAndUpdate(h,head);
        var cable=POWER_CABLE.get().defaultBlockState();l.setBlockAndUpdate(h.above(),cable);
        var power=h.above().east();
        l.setBlockAndUpdate(power,POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,WEST));
        var bed=(TransportBlockEntity)l.getBlockEntity(b);
        var spindle=(RollStandBlock.Spindle)l.getBlockEntity(h);
        EnergyBuffer.storeJ(l,power,l.getBlockState(power),500);
        in.setItem(0,new ItemStack(Items.IRON_INGOT));
        t.startSequence().thenWaitUntil(()->t.assertTrue(spindle.joules()==500,"half of the energy paid"))
            .thenExecuteAfter(24,()->{
                t.assertTrue(spindle.passProgress(l.getGameTime(),0)==.5F,"lost supply holds the paid position");
                t.assertTrue(!bed.millOutlet()&&bed.cargo().is(Items.IRON_INGOT),"no fictitious product on power failure");
                EnergyBuffer.storeJ(l,power,l.getBlockState(power),500);
            }).thenWaitUntil(()->t.assertTrue(bed.millOutlet()&&bed.cargo().is(IRON_BLANK.get()),"blocked receiver leaves formed stock on this carrier"))
            .thenExecuteAfter(20,()->{
                var at=l.getGameTime();t.assertTrue(spindle.shownPiece(at)==IRON_BLANK.get()&&spindle.onOutlet(at),"formed sheet stays at the outfeed");
                var tag=bed.saveWithFullMetadata(l.registryAccess());var restored=BlockEntity.loadStatic(b,bed.getBlockState(),tag,l.registryAccess());
                t.assertTrue(restored instanceof TransportBlockEntity saved && saved.millOutlet()&&saved.cargo().is(IRON_BLANK.get()),"held sheet survives a round trip");
                t.assertTrue(spindle.joules()==0 && EnergyBuffer.storedJ(l,power,l.getBlockState(power))==0,"stopped machine did not repeat the pass");
                out.setItem(0,ItemStack.EMPTY);
            }).thenWaitUntil(()->t.assertTrue(out.countItem(IRON_BLANK.get())==1&&bed.cargo().isEmpty(),"one paid sheet released"))
            .thenExecuteAfter(8,()->{
                t.assertTrue(spindle.shownPiece(l.getGameTime())==null&& !bed.millOutlet(),"former owner no longer displays the sheet");
                for(var sec:RolledSection.values()) t.assertTrue(Math.abs(sec.width*sec.height*sec.length-97.2F)<.001F,"section conserves the same billet");
                System.out.println("COLD_MILL_RECEIPT westward; 24-tick hold after 500J; restored 500J, one blocked blank, persisted and discharged, input1/output1, 1000J");
            }).thenSucceed();
    }
}
