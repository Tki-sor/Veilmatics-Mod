package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import io.github.tki_sor.veilmatics.simulation.CrankTravel;
import java.util.ArrayList;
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
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class PressHallShaftTest{
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","press_hall_two_sources_on_real_shaft");
    @SubscribeEvent static void fn(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,PressHallShaftTest::run));}
    @SubscribeEvent static void tests(RegisterGameTestsEvent e){
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
            new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1100,0,true)));
    }
    static void run(GameTestHelper h){
        var l=h.getLevel();var p=h.absolutePos(new BlockPos(5,12,6));
        var rig=PressHallShapeTest.install(l,PressHallShapeTest.draft(p,0),0);
        var die=rig.dies().getFirst();var bed=(PressBayEntity)l.getBlockEntity(die);
        var at=die.above(3).north();var mill=at.north(3);
        var src=mill.north(2).above();var tail=mill.north(2).below();
        var pins=new ArrayList<ChunkPos>();
        for(int x=(p.getX()-5)>>4;x<=(p.getX()+6)>>4;x++)for(int z=(mill.getZ()-6)>>4;z<=(p.getZ()+6)>>4;z++){
            if(l.setChunkForced(x,z,true))pins.add(new ChunkPos(x,z));l.getChunk(x,z);
        }
        var shaft=SHAFT.get().defaultBlockState().setValue(BlockStateProperties.AXIS,Axis.Z);
        var how=Rotation.COUNTERCLOCKWISE_90;
        var cable=rig.control().west();l.setBlockAndUpdate(cable,Blocks.AIR.defaultBlockState());
        var wrong=HALL_PRESS_ECCENTRIC.get().defaultBlockState().setValue(PressHallEccentricBlock.FACING,SOUTH);
        var correct=wrong.setValue(PressHallEccentricBlock.FACING,NORTH);
        var boxes=rig.inputs();boxes.getFirst().setItem(0,new ItemStack(Items.IRON_INGOT));boxes.getFirst().setChanged();
        long[] generated={0};
        h.startSequence().thenWaitUntil(()->h.assertTrue(MechanicalPressBlock.active(l,p)&&MechanicalPressBlock.active(l,mill),"Both structural groups must be loaded"))
         .thenExecute(()->{
            MillwheelPlan.sample(false).raw().forEach((q,s)->l.setBlockAndUpdate(mill.offset(q.rotate(how)),s.rotate(how)));
            VoxelPlant.refresh(l,mill);l.setBlockAndUpdate(at.north(),shaft);l.setBlockAndUpdate(at,wrong);
            h.assertTrue(VoxelPlant.refresh(l,rig.control()).formed(),"The unused fitting itself does not break the shell");
            MillwheelGameTests.tank(h,src,SOUTH,4000);MillwheelGameTests.tank(h,tail,SOUTH,0);
        }).thenWaitUntil(()->{
            var m=MillwheelDrive.core(l,VoxelPlant.read(l,mill));
            h.assertTrue(m!=null&&m.water()==4000&&m.stored()>0,"The real 4-bucket fall stores shaft work");
        }).thenExecute(()->{
            var m=MillwheelDrive.core(l,VoxelPlant.read(l,mill));generated[0]=m.stored();
            h.assertTrue(generated[0]<PressDieWork.FLAT.workJ(3)&&m.delivered()==0&&bed.paid()==0,
                "The wrong-facing eccentric must not draw from the real waterwheel");
            l.setBlockAndUpdate(at,correct);VoxelPlant.refresh(l,rig.control());
        }).thenWaitUntil(()->{
            var m=MillwheelDrive.core(l,VoxelPlant.read(l,mill));
            h.assertTrue(bed.paid()>0&&bed.paid()==m.delivered()&&bed.shaftMotion()!=0,
                    "One mounted source accrues only the joules and angle it truly receives");
        }).thenExecute(()->{
            h.assertValueEqual(EnergyBuffer.storedJ(l,rig.boiler(),l.getBlockState(rig.boiler())),0,"Disconnected grid spent nothing");
            l.setBlockAndUpdate(cable,PowerCableBlock.connections(l,cable,POWER_CABLE.get().defaultBlockState(),Set.of()));
        }).thenWaitUntil(()->h.assertValueEqual(rig.outputs().getFirst().countItem(IRON_PLATE.get()),1,"Grid supplies a real remaining balance, never a second billet"))
          .thenExecute(()->{
            var m=MillwheelDrive.core(l,VoxelPlant.read(l,mill));long buy=32000-EnergyBuffer.storedJ(l,rig.boiler(),l.getBlockState(rig.boiler()));
            h.assertTrue(m.delivered()>=CrankTravel.TOOTH_J&&buy>0&&rig.outputs().getLast().isEmpty(),"Only one paid load ran");
            h.assertValueEqual(m.delivered()+buy,(long)PressDieWork.FLAT.workJ(3),"Shaft and cable cover the identical batch once");
            h.assertValueEqual(m.stored()+m.delivered(),generated[0],"Rotary source never overcharged");
            h.assertValueEqual(ProcessBuffer.water(l,tail),4000,"Consistent tail water remains");
            System.out.println("PRESS_MIXED_DRIVE_PASS shaft_J="+m.delivered()+" grid_J="+buy+" formed_bays=2 fourth_bucket_in_tail=true");
            for(var q:pins)l.setChunkForced(q.x(),q.z(),false);
        }).thenSucceed();
    }
}
