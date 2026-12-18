package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.GearboxWorksTests.*;
import static net.minecraft.core.Direction.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class PressureCompartmentTests{
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","built_up_air_compartments");
    @SubscribeEvent static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,PressureCompartmentTests::yard));}
    @SubscribeEvent static void register(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
        new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","press_test"),750,0,true)));}
    static void enclosure(ServerLevel l,Set<BlockPos> interior){
        var plates=new LinkedHashSet<BlockPos>();for(var cell:interior)for(int x=-1;x<=1;x++)for(int y=-1;y<=1;y++)for(int z=-1;z<=1;z++){
            var p=cell.offset(x,y,z);if(!interior.contains(p))plates.add(p);}
        for(var p:plates){var s=l.getBlockState(p);if(!s.is(PRESSURE_MANWAY.get())&&!s.is(PRESSURE_SHELL.get()))put(l,p,PRESSURE_SHELL.get());}
    }
    static void hatch(ServerLevel l,BlockPos p,Direction face){l.setBlockAndUpdate(p,PRESSURE_MANWAY.get().defaultBlockState().setValue(PressureVessel.Manway.FACING,face));}
    static void yard(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(4,5,5)).above(6);var c=p.offset(1,1,-2);var feed=c.west();var exp=c.east();
        var small=p.north();var big=p.offset(3,0,-1);var second=p.offset(4,0,1);
        var occupied=p.offset(3,1,1);var breach=occupied.above();var pins=new ArrayList<ChunkPos>();
        for(int x=(p.getX()-5)>>4;x<=(p.getX()+7)>>4;x++)for(int z=(p.getZ()-7)>>4;z<=(p.getZ()+5)>>4;z++){if(l.setChunkForced(x,z,true))pins.add(new ChunkPos(x,z));l.getChunk(x,z);}
        AirWorks[] header={null};Container[][] shop={null};Container[] returned={null};int[] surviving={0};
        t.startSequence().thenWaitUntil(()->t.assertTrue(MechanicalPressBlock.active(l,p),"machine yard is loaded")).thenExecute(()->{
            enclosure(l,Set.of(p));hatch(l,small,NORTH);put(l,c,AIR_MANIFOLD.get());
            l.setBlockAndUpdate(feed,AIR_BOTTLE_DOCK.get().defaultBlockState().setValue(PneumaticBlock.Dock.DECANT,true).setValue(PneumaticBlock.Dock.FACING,WEST));
            port(l,exp,AIR_EXPANDER.get(),NORTH);returned[0]=barrel(l,feed.west());var incoming=barrel(l,feed.above());shop[0]=shop(l,exp,NORTH);
            var shape=VoxelPlant.refresh(l,c);var h=header[0]=AirWorks.hub(l,shape);
            var compact=PressureRoomPlan.make(false);var section=PressureRoomPlan.make(true);
            t.assertTrue(compact.capacity()==12000&&section.capacity()==60000&&section.compartments()==2&&section.section().size()<section.shell().size(),"handbook cutaways depict real, buildable pressure volumes");
            t.assertTrue(h!=null&&h.capacity()==12000&&h.total(l)==0,"one empty voxel inside a real three-cubed shell, no receiver pods");
            incoming.setItem(0,new ItemStack(COMPRESSED_AIR_FLASK.get(),4));incoming.setChanged();
        }).thenWaitUntil(()->t.assertValueEqual(returned[0].countItem(EMPTY_CANISTER.get()),4,"four physical bottles discharged and gave their shells back")).thenExecute(()->{
            var h=header[0];t.assertValueEqual(h.total(l),8000,"four real fills with no starting charge");
            enclosure(l,Set.of(p.offset(2,0,0),p.offset(3,0,0),p.offset(3,0,1),occupied));hatch(l,big,NORTH);hatch(l,second,EAST);
            var g=VoxelPlant.refresh(l,c);t.assertTrue(g.formed()&&PressureVessel.plan(g).rooms().size()==2,"a stepped upper lobe and separate original compartment");
            t.assertValueEqual(h.capacity(),60000,"five real voids, not the surrounding box or the number of access hatches");
            t.assertValueEqual(h.total(l),8000,"the added empty compartment and second hatch printed no air");
        }).thenWaitUntil(()->t.assertValueEqual(AirWorks.at(l,small).gas(),1600,"manifold equalizes to the real 1:4 volume ratio")).thenExecute(()->{
            var h=header[0];t.assertValueEqual(AirWorks.at(l,big).gas()+AirWorks.at(l,second).gas(),6400,"two access hatches share one chamber");
            put(l,occupied,Blocks.STONE);
        }).thenWaitUntil(()->t.assertValueEqual(header[0].capacity(),48000,"an object inside displaces one air cell without opening the shell")).thenExecute(()->{
            t.assertValueEqual(header[0].total(l),8000,"compressing into the rest of the room does not add paid work");l.removeBlock(occupied,false);
        }).thenWaitUntil(()->t.assertValueEqual(header[0].capacity(),60000,"emptying the upper lobe restores space")).thenExecute(()->{
            var h=header[0];surviving[0]=AirWorks.at(l,small).gas();l.removeBlock(breach,false);VoxelPlant.refresh(l,c);
            t.assertValueEqual(h.capacity(),12000,"breaching the irregular compartment isolates it from the bank");t.assertValueEqual(h.total(l),surviving[0],"only the sealed small chamber retains pressure");
            t.assertValueEqual(AirWorks.at(l,big).gas()+AirWorks.at(l,second).gas(),0,"both hatches in the open compartment vent");
            put(l,breach,PRESSURE_SHELL.get());VoxelPlant.refresh(l,c);
            t.assertTrue(h.capacity()==60000&&h.total(l)==surviving[0],"closing the leak adds volume but does not refund lost air");
            shop[0][0].setItem(0,new ItemStack(COPPER_STRIP.get()));shop[0][0].setChanged();
        }).thenWaitUntil(()->t.assertValueEqual(shop[0][1].countItem(COPPER_WIRE.get()),2,"the bank turns the real shaft of a wire mill")).thenExecute(()->{
            int teeth=Math.ceilDiv(WireMillBlock.WORK_J,io.github.tki_sor.veilmatics.simulation.CrankTravel.TOOTH_J);
            t.assertValueEqual(header[0].total(l),surviving[0]-teeth*AirWorks.DELIVERY,"only the admitted mechanical strokes were paid");
            t.assertValueEqual(ProcessBuffer.get(l,exp.north(2),false).joules(),teeth*io.github.tki_sor.veilmatics.simulation.CrankTravel.TOOTH_J-WireMillBlock.WORK_J,"work left over from the last whole tooth remains in the mill");
            for(var chunk:pins)l.setChunkForced(chunk.x(),chunk.z(),false);
            System.out.println("BUILT_UP_AIR_PASS 3x3x3/1 cell + irregular 4-cell lobe, 3 hatches 2 chambers; 12→60→48→60 kJ; four real flasks 8 kJ, selective vent retained "+surviving[0]+" J; 750 J pneumatic work → 600 J shaft → 500 J wire + 100 J retained; 2 wire.");
        }).thenSucceed();
    }
}
