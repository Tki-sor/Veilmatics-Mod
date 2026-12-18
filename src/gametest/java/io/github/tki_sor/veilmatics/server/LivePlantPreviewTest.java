package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class LivePlantPreviewTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","preview_actual_plant_joins");
    @SubscribeEvent static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,LivePlantPreviewTest::tryAssembly));}
    @SubscribeEvent static void register(RegisterGameTestsEvent e){
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
                new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),700,0,true)));
    }
    private static void tryAssembly(GameTestHelper t){
        var l=t.getLevel();var hint=t.absolutePos(new BlockPos(6,6,6));
        var core=new BlockPos((hint.getX()>>4)*16+6,hint.getY(),(hint.getZ()>>4)*16+6);
        for(int x=-1;x<5;++x)for(int y=0;y<4;++y)for(int z=-1;z<4;++z)
            l.setBlockAndUpdate(core.offset(x,y,z),Blocks.AIR.defaultBlockState());
        var berth=new BlockPos(2,1,0);
        PavilionLayouts.cells(false).forEach((relative,state)->{
            if(!relative.equals(berth))l.setBlockAndUpdate(core.offset(relative),state);
        });
        var p=core.offset(berth);var proposed=SPECIMEN_BAY.get().defaultBlockState();
        t.assertValueEqual(VoxelPlant.refresh(l,core).phase(),VoxelPlant.Phase.INCOMPLETE,"existing frame really lacks a terminal bay");
        var preview=VoxelPlant.preview(p,proposed,l::getBlockState);
        t.assertTrue(preview.formed()&&preview.parts().size()==7&&preview.bounds().x()==3
                &&preview.bounds().y()==3&&preview.bounds().z()==3,"only the proposed physical terminal completes the open body");
        t.assertTrue(l.isEmptyBlock(p),"advisory view has not actually set the candidate position");
        var state=VoxelPlant.projected(preview,preview.parts().get(p),proposed);
        t.assertTrue(state.getValue(VoxelPlantBlock.FORMED)&&VoxelPlantBlock.joined(state,Direction.WEST),
                "actual touching rail forms its model connection before placing");
        l.setBlockAndUpdate(p,proposed);
        var after=VoxelPlant.refresh(l,p);
        t.assertValueEqual(after.phase(),preview.phase(),"committed machine and preview phases match");
        t.assertValueEqual(after.bounds(),preview.bounds(),"both describe the same open envelope");
        t.assertValueEqual(l.getBlockState(p),state,"preview skin is identical to the actual settled block state");
        var support=core.offset(1,2,0);
        var strut=l.getBlockState(support);
        t.assertTrue(strut.getValue(MillGantryFrame.GIRDER), "the same frame becomes a visible support rather than a cube");
        t.assertTrue(strut.getCollisionShape(l,support).bounds().minX>=.23,
                "the exposed I-section leaves its modeled neighboring floor space open");
        var neighbor=core.offset(1,1,1);
        var two=VoxelPlant.preview(neighbor,RESEARCH_PAVILION.get().defaultBlockState(),l::getBlockState);
        t.assertValueEqual(two.phase(),VoxelPlant.Phase.CONFLICT,"don't advertise a second controller as a successful upgrade");
        var incompatible=VoxelPlant.preview(neighbor,ETCHING_BATH.get().defaultBlockState(),l::getBlockState);
        t.assertValueEqual(incompatible.phase(),VoxelPlant.Phase.WRONG_PART,"cross-family join is not a legal variant");
        var unknown=VoxelPlant.preview(p,proposed,at->at.equals(p.east())?null:l.getBlockState(at));
        t.assertValueEqual(unknown.phase(),VoxelPlant.Phase.OFFLINE,"not all adjacent boundaries are known");
        t.assertTrue(l.isEmptyBlock(neighbor)&&VoxelPlant.read(l,p).formed(),"conflicting hypothetical pieces never alter the live body");
        System.out.println("PLANT_PREVIEW_PASS real formation and anticipated model hull agree; contradictory or unloaded neighbors rejected without placing anything.");
        t.succeed();
    }
}
