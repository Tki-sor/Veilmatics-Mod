package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class MachiningSupplyTest {
    static final Identifier KEY=Identifier.fromNamespaceAndPath("veilmatics","signed_shop_pulls_only_its_own_parts");
    @SubscribeEvent public static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(KEY,MachiningSupplyTest::run));}
    @SubscribeEvent public static void plan(RegisterGameTestsEvent e){e.registerTest(KEY,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,KEY),new TestData<>(e.registerEnvironment(KEY),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),850,0,true)));}
    static Container line(ServerLevel l,BlockPos mouth){
        for(int d=1;d<=2;d++)l.setBlockAndUpdate(mouth.west(d),BELT.get().defaultBlockState().setValue(TransportBlock.FACING,EAST));
        var feeder=mouth.west(3);l.setBlockAndUpdate(feeder,DEMAND_FEEDER.get().defaultBlockState().setValue(DemandFeederBlock.FACING,EAST));
        var h=(DemandFeederEntity)l.getBlockEntity(feeder);h.installPitch(3);
        return TraverseGameTests.box(l,mouth.west(4));
    }
    static void run(GameTestHelper t){
        var l=t.getLevel();var core=t.absolutePos(new BlockPos(7,2,7));var head=core.east();var bed=head.south();var a=core.north();var b=core.south();
        TraverseGameTests.put(l,core,PRECISION_WORKS.get());TraverseGameTests.put(l,core.above(),PLANT_FRAME.get());
        TraverseGameTests.put(l,head,BORING_SLIDE.get());TraverseGameTests.put(l,bed,WORKHOLDING_BED.get());
        TraverseGameTests.put(l,a,MACHINING_PORT.get());TraverseGameTests.put(l,b,MACHINING_PORT.get());
        var out=TraverseGameTests.box(l,head.north());var source=core.west(2);
        l.setBlockAndUpdate(source,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,EAST).setValue(SteamGeneratorBlock.CHARGE,7));
        TraverseGameTests.wire(l,core.west());var A=line(l,a);var B=line(l,b);
        A.setItem(0,new ItemStack(IRON_BLANK.get(),4));A.setItem(1,new ItemStack(Items.DIAMOND,5));B.setItem(0,new ItemStack(IRON_BLANK.get(),4));B.setItem(1,new ItemStack(COPPER_STRIP.get(),4));B.setItem(2,new ItemStack(Items.DIAMOND,5));A.setChanged();B.setChanged();
        var form=VoxelPlant.refresh(l,core);t.assertTrue(FormedBoring.installed(l,core,form)==1,"One real cutting bay behind two open mouths");
        var hub=ProcessBuffer.get(l,core,false);var bill=new KitDocketItem.Bill(List.of(new KitOrder(PRECISION_BEARING.get(),2)));
        var clip=(OrderRackEntity)null;l.setBlockAndUpdate(core.above(2),ORDER_RACK.get().defaultBlockState().setValue(OrderRackBlock.FACING,DOWN));
        // This rack faces a frame rather than the core. It must not sign remotely.
        clip=(OrderRackEntity)l.getBlockEntity(core.above(2));clip.setItem(0,KitDocketItem.issue(bill));clip.step(l);
        t.assertTrue(hub.machiningOrder==null,"A rack cannot sign through a solid frame");
        l.setBlockAndUpdate(core.above(2),Blocks.AIR.defaultBlockState());
        MachiningOrder.mount(hub,bill,false);
        boolean[] carried={false};long[] ended={-1};
        t.succeedWhen(()->{
            for(var mouth:List.of(a,b))for(int d=1;d<=2;d++){
                var carrier=(TransportBlockEntity)l.getBlockEntity(mouth.west(d));
                if(carrier!=null&&carrier.hasCargo()) {
                    t.assertTrue(mouth.equals(carrier.assemblyTarget()),"Each issued parcel is addressed to its real physical mouth");
                    carried[0]=true;
                }
            }
            if(out.countItem(PRECISION_BEARING.get())==2&&ended[0]<0)ended[0]=l.getGameTime();
            t.assertTrue(ended[0]>=0&&l.getGameTime()-ended[0]>35,
                "Waiting for two commissioned bearings. Output="+out.countItem(PRECISION_BEARING.get())+", stored="+A.countItem(IRON_BLANK.get())+"/"+B.countItem(COPPER_STRIP.get())+", phases="+((DemandFeederEntity)l.getBlockEntity(a.west(3))).phase()+"/"+((DemandFeederEntity)l.getBlockEntity(b.west(3))).phase());
            t.assertTrue(carried[0]&&A.countItem(IRON_BLANK.get())+B.countItem(IRON_BLANK.get())==6&&B.countItem(COPPER_STRIP.get())==2,"Exactly two blanks and strips withdrawn across both feeders, no extras");
            t.assertTrue(A.countItem(Items.DIAMOND)+B.countItem(Items.DIAMOND)==10&&EnergyBuffer.storedJ(l,source,l.getBlockState(source))==4000,"Unordered stock untouched; real cuts cost 24000 J");
            t.assertTrue(AssemblyTransit.onOrder(l,a).isEmpty()&&AssemblyTransit.onOrder(l,b).isEmpty()&&hub.machiningOrder.complete(),"No phantom reservations after delivery");
            System.out.println("MILL_SUPPLY_PASS mouths=2 sources=2 real_conveyors=4 bearings=2 pulled_blanks=2 pulled_strips=2 unrequested_diamonds=10 measured_j=24000");
        });
    }
    private MachiningSupplyTest(){}
}
