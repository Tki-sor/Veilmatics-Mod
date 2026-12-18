package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/// Both examples are physical assemblies, including their open walkway.
/// The preview rotates the same selected models the player can place.
public final class PavilionLayouts {
    private PavilionLayouts(){}
    public static Map<BlockPos,BlockState> cells(boolean wide){
        var shape=new LinkedHashMap<BlockPos,BlockState>();
        shape.put(BlockPos.ZERO,RESEARCH_PAVILION.get().defaultBlockState().setValue(PavilionBlock.Head.FACING,Direction.WEST));
        var rail=ANALYSIS_BUS.get().defaultBlockState();var bay=SPECIMEN_BAY.get().defaultBlockState();var frame=PLANT_FRAME.get().defaultBlockState();
        shape.put(new BlockPos(1,0,0),rail);shape.put(new BlockPos(1,1,0),rail);
        shape.put(new BlockPos(2,1,0),bay);shape.put(new BlockPos(1,2,0),frame);
        shape.put(new BlockPos(1,0,1),frame);shape.put(new BlockPos(1,0,2),frame);
        if(wide){
            for(var point:new BlockPos[]{new BlockPos(1,1,1),new BlockPos(1,1,2),
                    new BlockPos(1,2,2),new BlockPos(1,3,2),new BlockPos(1,3,3),
                    new BlockPos(2,3,3),new BlockPos(3,3,3)})shape.put(point,rail);
            shape.put(new BlockPos(4,3,3),bay);shape.put(new BlockPos(1,4,2),frame);shape.put(new BlockPos(2,3,4),frame);
        }
        return shape;
    }
    /// Side-by-side rail paths, physically joined only through rear bracing.
    /// Adding a link between the rails creates a shared single-dispatch route.
    public static Map<BlockPos,BlockState> parallel(boolean shared){
        var map=new LinkedHashMap<BlockPos,BlockState>();
        var rail=ANALYSIS_BUS.get().defaultBlockState();var frame=PLANT_FRAME.get().defaultBlockState();
        map.put(BlockPos.ZERO,RESEARCH_PAVILION.get().defaultBlockState().setValue(PavilionBlock.Head.FACING,Direction.WEST));
        map.put(new BlockPos(0,0,4),SPECIMEN_FEED.get().defaultBlockState().setValue(PavilionBlock.Head.FACING,Direction.WEST));
        for(int aisle:new int[]{0,4}){
            map.put(new BlockPos(1,0,aisle),rail);map.put(new BlockPos(1,1,aisle),rail);
            map.put(new BlockPos(2,1,aisle),SPECIMEN_BAY.get().defaultBlockState());
        }
        for(int z=0;z<=4;z++)map.put(new BlockPos(0,1,z),frame);
        for(int y=2;y<=4;y++)map.put(new BlockPos(0,y,2),frame);
        for(int x=1;x<=4;x++)map.put(new BlockPos(x,4,2),frame);
        if(shared)for(int z=1;z<=3;z++)map.put(new BlockPos(1,1,z),rail);
        return map;
    }

    public static Map<BlockPos,BlockState> formed(boolean wide){return dress(cells(wide));}
    public static Map<BlockPos,BlockState> dressedParallel(){return dress(parallel(false));}
    public static Map<BlockPos,BlockState> dressedSections(){
        var body=parallel(true);
        var annex=new BlockPos(0,0,4);
        body.computeIfPresent(annex,(p,s)->s.setValue(PavilionBlock.Head.SECTIONED,true));
        return dress(body);
    }
    private static Map<BlockPos,BlockState> dress(Map<BlockPos,BlockState> cells){
        var result=new LinkedHashMap<BlockPos,BlockState>();
        cells.forEach((p,s)->{
            int mask=0;
            for(var face:Direction.values())if(VoxelPlantBlock.structuralJoint(s,face,cells.get(p.relative(face))))mask|=1<<face.get3DDataValue();
            result.put(p,((VoxelPlantBlock)s.getBlock()).formSurface(MillGantryFrame.dressed(VoxelPlantBlock.shell(s,true,mask),PavilionBlock.FAMILY),p,cells::get));
        });
        return result;
    }
}
