package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class MachiningRackTest {
    static final Identifier KEY=Identifier.fromNamespaceAndPath("veilmatics","machine_rack_returns_its_originals");
    @SubscribeEvent public static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(KEY,MachiningRackTest::run));}
    @SubscribeEvent public static void plan(RegisterGameTestsEvent e){e.registerTest(KEY,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,KEY),
        new TestData<>(e.registerEnvironment(KEY),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),700,0,true)));}
    static void reload(ServerLevel l,BlockPos pos){
        var b=l.getBlockEntity(pos);var saved=b.saveWithFullMetadata(l.registryAccess());
        var restored=BlockEntity.loadStatic(pos,l.getBlockState(pos),saved,l.registryAccess());
        if(restored==null)throw new IllegalStateException("Lost component on reload");
        l.removeBlockEntity(pos);l.setBlockEntity(restored);l.scheduleTick(pos,l.getBlockState(pos).getBlock(),2);
    }
    static void run(GameTestHelper t){
        var l=t.getLevel();var core=t.absolutePos(new BlockPos(6,2,6));var head=core.east();var bed=head.south();
        TraverseGameTests.put(l,core,PRECISION_WORKS.get());TraverseGameTests.put(l,core.above(),PLANT_FRAME.get());
        TraverseGameTests.put(l,head,BORING_SLIDE.get());TraverseGameTests.put(l,bed,WORKHOLDING_BED.get());
        var stock=TraverseGameTests.box(l,bed.south());var out=TraverseGameTests.box(l,head.north());
        var source=core.west(2);l.setBlockAndUpdate(source,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,EAST).setValue(SteamGeneratorBlock.CHARGE,7));
        TraverseGameTests.wire(l,core.west());var shape=VoxelPlant.refresh(l,core);
        t.assertTrue(shape.formed()&&FormedBoring.installed(l,core,shape)==1,"Real mounted boring spindle");
        var rackPos=core.north();l.setBlockAndUpdate(rackPos,ORDER_RACK.get().defaultBlockState().setValue(OrderRackBlock.FACING,SOUTH));
        var rack=(OrderRackEntity)l.getBlockEntity(rackPos);
        var bill=new KitDocketItem.Bill(List.of(new KitOrder(PRECISION_BEARING.get(),1)));
        var a=KitDocketItem.issue(bill);var b=KitDocketItem.issue(bill);
        a.set(DataComponents.CUSTOM_NAME,Component.literal("North gantry A"));b.set(DataComponents.CUSTOM_NAME,Component.literal("South gantry B"));
        var notHere=KitDocketItem.issue(new KitDocketItem.Bill(List.of(new KitOrder(BELT_ITEM.get(),3))));
        rack.setItem(0,a);rack.setItem(1,b);rack.setItem(2,notHere);
        rack.step(l);t.assertTrue(rack.clipped()&&rack.waiting()==2,"Clip first named original before supplying materials");
        l.setBlockAndUpdate(rackPos.above(),Blocks.REDSTONE_BLOCK.defaultBlockState());MachiningDocketTest.stock(stock);
        long[] first={-1};boolean[] restored={false};
        t.succeedWhen(()->{
            var box=(OrderRackEntity)l.getBlockEntity(rackPos);var unit=ProcessBuffer.get(l,core,false);int made=out.countItem(PRECISION_BEARING.get());
            if(!restored[0]&&ProcessBuffer.get(l,bed,false).joules()>0&&made==0){
                reload(l,rackPos);reload(l,core);restored[0]=true;t.assertTrue(false,"Reloaded both physical readers, waiting for paid output");
            }
            if(box.returned()==1&&first[0]<0){
                t.assertTrue(made==1&&unit.machiningOrder.complete()&&box.waiting()==2,"Redstone holds next sheet, not the active spindle");first[0]=l.getGameTime();
            }
            if(first[0]>=0&&l.getGameTime()-first[0]>=35&&l.getBlockState(rackPos.above()).is(Blocks.REDSTONE_BLOCK)){
                t.assertTrue(made==1&&EnergyBuffer.storedJ(l,source,l.getBlockState(source))==16000,"Completed ticket holds for real input");
                l.setBlockAndUpdate(rackPos.above(),Blocks.AIR.defaultBlockState());
            }
            t.assertTrue(restored[0]&&made==2&&box.returned()==2&&!box.clipped(),"Waiting for the second physical order, made="+made+", returns="+box.returned());
            t.assertTrue(box.waiting()==1&&ItemStack.matches(box.getItem(0),notHere),"Unsupported order stays in upper tray");
            t.assertTrue(box.canTakeItemThroughFace(5,box.getItem(5),DOWN)&&ItemStack.matches(box.removeItem(5,1),a)&&ItemStack.matches(box.removeItem(6,1),b),"Only originals, FIFO, preserved name and contents");
            t.assertTrue(stock.countItem(IRON_BLANK.get())==1&&stock.countItem(COPPER_STRIP.get())==1&&EnergyBuffer.storedJ(l,source,l.getBlockState(source))==4000,"Exactly two paid real cuts");
            System.out.println("MILL_RACK_PASS real_sheets=2 identical_bills=true named_originals_returned=2 unsupported_left=1 reloaded_during_cut=true bearings=2 measured_j=24000");
        });
    }
    private MachiningRackTest(){}
}
