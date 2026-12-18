package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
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

/// An earlier parcel is held on the actual dock while the pump is cut in a different bay.
@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class PortalDockRunTest {
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","machining_dock_conveyor");
    @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,PortalDockRunTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),950,0,true)));}
    static void run(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(4,4,3));var drive=p.below(2);
        var table=drive.east(3).south(2);var landing=p.west().south(2).below();var belt=landing.west();
        TraverseGameTests.put(l,drive,PRECISION_WORKS.get());TraverseGameTests.put(l,p.above(),PROFILE_SPINDLE.get());
        TravellingPortalTest.fit(l,p,true);for(int x=1;x<=4;x++)TravellingPortalTest.fit(l,p.east(x),false);
        for(int z=0;z<=2;z++){TravellingPortalTest.row(l,p,0,z);TravellingPortalTest.row(l,p,4,z);}
        TraverseGameTests.put(l,drive.east(4).south(2),PLANT_FRAME.get());TraverseGameTests.put(l,table,ROTARY_FIXTURE.get());
        var supply=TraverseGameTests.box(l,table.below());var reserve=TraverseGameTests.box(l,p.above().north());
        SpindleTurnoutTest.fill(supply,new ItemStack(Items.COPPER_INGOT,2),new ItemStack(SHAFT_ITEM.get()),new ItemStack(FLUID_PIPE_ITEM.get()),new ItemStack(CONTROL_CIRCUIT.get()));
        var store=TraverseGameTests.box(l,belt.west());l.setBlockAndUpdate(belt,BELT.get().defaultBlockState().setValue(TransportBlock.FACING,WEST));
        l.setBlockAndUpdate(landing,PORTAL_LANDING.get().defaultBlockState().setValue(PortalLandingBlock.FACING,WEST));
        l.setBlockAndUpdate(landing.south(),Blocks.REDSTONE_BLOCK.defaultBlockState());
        var a=drive.west(2);var b=drive.west().north(2);
        l.setBlockAndUpdate(a,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,EAST).setValue(SteamGeneratorBlock.CHARGE,7));
        l.setBlockAndUpdate(b,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,SOUTH).setValue(SteamGeneratorBlock.CHARGE,7));
        TraverseGameTests.wire(l,drive.west());TraverseGameTests.wire(l,drive.west().north());TraverseGameTests.wire(l,drive.west());
        var shape=VoxelPlant.refresh(l,drive);
        t.assertTrue(shape.formed() && shape.count("portal_landing")==1 && FormedBoring.installed(l,drive,shape)==1,"A real rotary table and an exposed dock must belong to the same machine");
        var dock=(PortalLandingEntity)l.getBlockEntity(landing);
        var earlier=new ItemStack(Items.COPPER_INGOT);t.assertTrue(PortalLandingEntity.offer(l,landing,earlier,false)&&!dock.hasParcel(),"An offer cannot put a free ghost item in the dock");
        t.assertTrue(PortalLandingEntity.offer(l,landing,earlier,true)&&dock.hasParcel()&&!PortalLandingEntity.offer(l,landing,earlier,true),"One previous real parcel fills the dock");
        long[] since={-1};boolean[] released={false},dispatched={false};
        t.succeedWhen(()->{
            var carriage=ProcessBuffer.get(l,p,false);var pos=carriage.portal();var held=carriage.portalProduct();
            int spent=56000-TraverseGameTests.remaining(l,a,b);
            if(held==VESSEL_IMPELLER_ITEM.get()&&!released[0]){
                if(since[0]<0)since[0]=l.getGameTime();
                t.assertTrue(dock.hasParcel()&&store.isEmpty()&&reserve.isEmpty()&&pos.x()==3&&pos.z()==2&&spent==21120,
                    "A full selected dock must hold the real pump at its machining bay without extra power; spent="+spent+" at "+pos);
                if(l.getGameTime()-since[0]>=36){released[0]=true;l.removeBlock(landing.south(),false);}
            }
            if(released[0]&&held==null&&pos!=null&&pos.x()==0&&pos.z()==2)dispatched[0]=true;
            if(store.countItem(VESSEL_IMPELLER_ITEM.get())==1){
                t.assertTrue(dispatched[0] && supply.isEmpty() && reserve.isEmpty() && !dock.hasParcel() && store.countItem(Items.COPPER_INGOT)==1 && spent==22080,
                    "The carried pump must reach the selected lateral dock, then travel down the actual belt exactly once. spent="+spent);
                System.out.println("PORTAL_DOCK_PASS width=4 rows=3 blocked_hold_ticks=36 original_copper=1 manufactured_impeller=1 loaded_steps=3 travel_j=2080 total_j="+spent);return;
            }
            t.assertTrue(false,"Waiting for real dock and conveyor, paid="+spent+" position="+pos+" dockOccupied="+dock.hasParcel()+" released="+released[0]);
        });
    }
}
