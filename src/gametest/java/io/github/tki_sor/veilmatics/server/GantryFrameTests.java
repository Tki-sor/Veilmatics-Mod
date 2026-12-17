package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.world.level.block.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class GantryFrameTests {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","joined_gantry");
    @SubscribeEvent public static void function(RegisterEvent e) {
        e.register(Registries.TEST_FUNCTION,r->r.register(ID,GantryFrameTests::shape));
    }
    @SubscribeEvent public static void discover(RegisterGameTestsEvent e) {
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
                new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),80,0,true)));
    }
    private static void shape(GameTestHelper t) {
        var l=t.getLevel();var origin=t.absolutePos(new BlockPos(5,3,5));var top=origin.above(2).east();
        l.setBlockAndUpdate(origin,PRECISION_WORKS.get().defaultBlockState());
        l.setBlockAndUpdate(origin.south(),BORING_SLIDE.get().defaultBlockState());
        l.setBlockAndUpdate(origin.east().south(),WORKHOLDING_BED.get().defaultBlockState());
        // Two free-standing columns, clear cutting bay, three-cell roof span and no filled bounding box.
        for(int x=0;x<3;x+=2) for(int y=x==0?1:0;y<=2;y++)
            l.setBlockAndUpdate(origin.offset(x,y,0),PLANT_FRAME.get().defaultBlockState());
        l.setBlockAndUpdate(top,PLANT_FRAME.get().defaultBlockState());
        t.assertTrue(VoxelPlant.refresh(l,origin).formed() && l.getBlockState(top.below()).isAir(),"Open assembled U-profile");
        var frame=l.getBlockState(top);var beam=frame.getCollisionShape(l,top).bounds();
        t.assertTrue(frame.getValue(MillGantryFrame.GIRDER)&&beam.minX==0&&beam.maxX==1
                &&Math.abs(beam.minY-3.8/16)<.00001&&Math.abs(beam.maxZ-11.75/16)<.00001,
                "The transparent sides of an actual east-west joist cannot collide as a solid block");
        var front=top.north();
        l.setBlockAndUpdate(front,PLANT_FRAME.get().defaultBlockState());VoxelPlant.refresh(l,origin);
        frame=l.getBlockState(top);
        t.assertTrue(VoxelPlantBlock.joined(frame,Direction.NORTH)&&frame.getShape(l,top).bounds().minZ==0,
                "A third horizontal joist grows only on the newly joined side");
        l.setBlockAndUpdate(front,Blocks.AIR.defaultBlockState());VoxelPlant.refresh(l,origin);
        frame=l.getBlockState(top);
        t.assertTrue(!VoxelPlantBlock.joined(frame,Direction.NORTH)&&frame.getShape(l,top).bounds().equals(beam),
                "Removing only the branch restores the original physical section");
        var bare=((VoxelPlantBlock)frame.getBlock()).planState(frame);
        t.assertTrue(!bare.getValue(MillGantryFrame.GIRDER)&&!MillGantryFrame.dressed(frame,"vessel").getValue(MillGantryFrame.GIRDER),
                "Plans do not carry baked metalwork; unrelated machines keep their own skin");
        l.setBlockAndUpdate(origin.south(),Blocks.AIR.defaultBlockState());
        t.assertTrue(!VoxelPlant.refresh(l,origin).formed()&&!l.getBlockState(top).getValue(MillGantryFrame.GIRDER),
                "Removing a required tool demounts the joined profile");
        System.out.println("GANTRY_FRAME_PASS open=true conditional_branch=true section="+beam+" teardown=true");
        t.succeed();
    }
    private GantryFrameTests() {}
}
