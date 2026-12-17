package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.PLANT_FRAME;
import static net.minecraft.core.Direction.*;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class VoxelPlantTest {
    private static final Identifier SCENE = name("voxel_plant_formation");
    private static final ResourceKey<Block> CORE_KEY = ResourceKey.create(Registries.BLOCK,name("proof_plant_core"));
    private static final ResourceKey<Block> BED_KEY = ResourceKey.create(Registries.BLOCK,name("proof_plant_bed"));
    private static VoxelPlantBlock core;
    private static VoxelPlantBlock bed;

    private static Identifier name(String name) { return Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,name); }

    @SubscribeEvent public static void functions(RegisterEvent event) {
        event.register(Registries.BLOCK,r -> {
            core=new VoxelPlantBlock(BlockBehaviour.Properties.of().setId(CORE_KEY),"proof","test_core",true) {
                @Override protected boolean accepts(VoxelPlant.Snapshot shape) { return shape.count("bed")==1; }
            };
            bed=new VoxelPlantBlock(BlockBehaviour.Properties.of().setId(BED_KEY),"proof","bed",false);
            r.register(CORE_KEY,core);
            r.register(BED_KEY,bed);
        });
        event.register(Registries.TEST_FUNCTION,r -> r.register(SCENE,VoxelPlantTest::works));
    }

    @SubscribeEvent public static void tests(RegisterGameTestsEvent event) {
        var env=event.registerEnvironment(SCENE);
        event.registerTest(SCENE,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,SCENE),
                new TestData<>(env,name("workshop_test"),100,0,true)));
    }

    private static void build(GameTestHelper t, BlockPos root, int width) {
        for (int x=0;x<width;x++) for (int y=0;y<width;y++) for (int z=0;z<width;z++) {
            if (width==5 && (x==2 && z==2 || z==4 && x>=2 && y>=2 || x==3 && y==0 && z==1)) continue;
            var block=x==0 && y==0 && z==0 ? core : x==width-1 && y==width-1 && z==0 ? bed : PLANT_FRAME.get();
            t.setBlock(root.offset(x,y,z),block);
        }
    }

    private static void works(GameTestHelper t) {
        var small = new BlockPos(2,2,5);
        var large = new BlockPos(7,2,5);
        var level = t.getLevel();
        build(t,small,3);
        build(t,large,5);
        t.startSequence().thenExecuteAfter(4,() -> {
            var aw=t.absolutePos(small);
            var bw=t.absolutePos(large);
            var a=VoxelPlant.refresh(level,aw);
            var b=VoxelPlant.refresh(level,bw);
            t.assertTrue(a.formed() && b.formed(),"two simultaneous independent assembled machines");
            t.assertTrue(a.bounds().x()==3 && a.bounds().y()==3 && a.bounds().z()==3 && a.parts().size()==27,
                    "full three dimensional machine");
            t.assertTrue(b.bounds().x()==5 && b.bounds().y()==5 && b.bounds().z()==5 && b.parts().size()==110,
                    "true missing corner and through-channel cells are not counted");
            var niche=b.parts().get(bw.offset(1,2,2));
            var inside=b.parts().get(bw.offset(1,2,1));
            t.assertTrue(niche != null && niche.exposed(EAST) && inside != null && !inside.exposed(EAST),
                    "the skin wraps the real hole instead of the rectangular bounding box");
            t.assertTrue(level.isEmptyBlock(bw.offset(2,2,2))
                    && !VoxelPlantBlock.joined(level.getBlockState(niche.pos()),EAST)
                    && VoxelPlantBlock.joined(level.getBlockState(inside.pos()),EAST),
                    "real world block states match the missing-cell and internal surfaces");
            var collarTop=large.offset(4,4,0);
            t.setBlock(collarTop,PLANT_FRAME.get());
            t.assertValueEqual(VoxelPlant.refresh(level,bw).phase(),VoxelPlant.Phase.INCOMPLETE,
                    "same size but replacing a real work bed cannot fake a functional machine");
            t.setBlock(collarTop,bed);
            t.assertTrue(VoxelPlant.refresh(level,bw).formed(),"refitting exact component restores it");
            var spacer=small.east(3);
            t.setBlock(spacer,PLANT_FRAME.get());
            t.setBlock(spacer.east(),PLANT_FRAME.get());
            t.assertValueEqual(VoxelPlant.refresh(level,aw).phase(),VoxelPlant.Phase.CONFLICT,
                    "joining two cores can't turn one work bed into free pooled capacity");
            t.setBlock(spacer,Blocks.AIR);
            t.assertTrue(VoxelPlant.refresh(level,aw).formed() && VoxelPlant.refresh(level,bw).formed(),
                    "cutting the bridge restores both formed skins independently");
            System.out.println("VOXEL_FORMATION_PASS 3x3x3=27 cells; 5x5x5=110 cells with alcove/throughway; exact skin; paid role requirements; two-core conflict/recovery");
        }).thenSucceed();
    }
}
