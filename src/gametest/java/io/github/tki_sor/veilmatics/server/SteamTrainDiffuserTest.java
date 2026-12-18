package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import io.github.tki_sor.veilmatics.simulation.Expansion;
import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class SteamTrainDiffuserTest {
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","compound_turbine_expand_stators");
    @SubscribeEvent static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,SteamTrainDiffuserTest::check));}
    @SubscribeEvent static void tests(RegisterGameTestsEvent e){
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
                new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),950,0,true)));
    }

    static void check(GameTestHelper t) {
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(7,5,8)).above(9);var q=p.south(13);
        var worlds=new SteamTrainProductionTest.Works[2];
        var pins=new ArrayList<ChunkPos>();
        for(int x=(p.getX()-8)>>4;x<=(p.getX()+12)>>4;x++)for(int z=(p.getZ()-9)>>4;z<=(p.getZ()+22)>>4;z++){
            if(l.setChunkForced(x,z,true))pins.add(new ChunkPos(x,z));l.getChunk(x,z);
        }
        t.startSequence().thenWaitUntil(()->t.assertTrue(PowerCableBlock.activePosition(l,p)&&PowerCableBlock.activePosition(l,q),"live test districts"))
        .thenExecute(()->{
            var a=SteamTrainDrawings.Arrangement.OFFSET;
            worlds[0]=SteamTrainProductionTest.build(l,p,a,t::assertTrue);worlds[1]=SteamTrainProductionTest.build(l,q,a,t::assertTrue);
            var middle=q.east(2);
            var stator=TRAIN_DIFFUSER.get().defaultBlockState().setValue(SteamTrainBlock.Axial.AXIS,Direction.Axis.X);
            SteamTrainProductionTest.set(l,middle.above(),stator);
            var before=SteamTrainLayout.read(VoxelPlant.refresh(l,q));
            t.assertTrue(before!=null&&before.stators()==0&&!l.getBlockState(middle.above()).getValue(SteamTrainBlock.IN_MODEL),
                         "one diffuser half remains a recognizable loose part and adds no power");
            SteamTrainProductionTest.set(l,middle.below(),stator.setValue(SteamTrainBlock.Axial.AXIS,Direction.Axis.Z));
            t.assertValueEqual(SteamTrainLayout.read(VoxelPlant.refresh(l,q)).stators(),0,"wrong stator axis does no work");
            SteamTrainProductionTest.set(l,middle.below(),stator);
            var after=SteamTrainLayout.read(VoxelPlant.refresh(l,q));
            t.assertTrue(after!=null&&after.stators()!=0&&after.watts()==before.watts()
                    &&l.getBlockState(middle.above()).getValue(SteamTrainBlock.IN_MODEL)
                    &&l.getBlockState(middle.below()).getValue(SteamTrainBlock.IN_MODEL)
                    &&!after.assembled().contains(middle.above().east()),"equal shaft, real opposite shrouds, no filled bounding box");
            var upper=l.getBlockState(middle.above()).getCollisionShape(l,middle.above());
            var lower=l.getBlockState(middle.below()).getCollisionShape(l,middle.below());
            t.assertTrue(!upper.isEmpty()&&!lower.isEmpty()&&upper.max(Direction.Axis.Y)<.36&&lower.min(Direction.Axis.Y)>.64,
                    "only the actual outside shroud occupies either service cell");
            for(var w:worlds)SteamTrainProductionTest.feed(w.copper(),Items.COPPER_INGOT,1);
        }).thenWaitUntil(()->{
            for(var w:worlds)t.assertValueEqual(w.product().countItem(ETCHED_CRYSTAL.get()),1,"same actual delivered crystal from each turbine");
        }).thenExecute(()->{
            var plain=worlds[0].wheel();var staged=worlds[1].wheel();
            t.assertTrue(plain.admittedJ()==Expansion.EXPANDED_J&&staged.admittedJ()==plain.admittedJ()
                    &&plain.deliveredJ()==staged.deliveredJ()&&staged.joules()>plain.joules()
                    &&staged.joules()+staged.deliveredJ()<=staged.admittedJ()
                    &&staged.recoveredMb()==plain.recoveredMb(),
                    "paired static vanes recover more real shaft energy from equal paid wet steam without duplicating water");
            int regular=plain.joules(),expanded=staged.joules();
            SteamTrainProductionTest.put(l,q.east(2).above(),Blocks.AIR);
            t.assertTrue(VoxelPlant.refresh(l,q).formed()&&SteamTrainLayout.read(VoxelPlant.read(l,q)).stators()==0
                    &&staged.joules()==expanded,"removing a side rebuilds the casing without deleting paid reserve");
            System.out.println("STATOR_GALLERY_PASS: same 5000 J real admission and 4000 J paid crystal: bare leaves "+
                    regular+" J, opposed stator assembly leaves "+expanded+" J; each returns "+staged.recoveredMb()+" mB, no bounding fill.");
            for(var pin:pins)l.setChunkForced(pin.x(),pin.z(),false);
        }).thenSucceed();
    }
}
