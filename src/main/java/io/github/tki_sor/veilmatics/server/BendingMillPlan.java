package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.world.level.block.state.BlockState;

/// Two buildable examples, not structure definitions. The solver accepts partial
/// overlap, unequal spans, arbitrary service tables and other frame outlines.
public final class BendingMillPlan{
    private BendingMillPlan(){}
    public static Map<BlockPos,BlockState> sample(int width,int span){
        if(width<1||width>12||span<1||span>8)throw new IllegalArgumentException();
        var blocks=new LinkedHashMap<BlockPos,BlockState>();
        for(int row=0;row<3;row++){int z=row*span,y=row==1?1:0;
            var lo=row==0?ROLL_BENDER.get().defaultBlockState():row==1?SCREWDOWN_CHOCK.get().defaultBlockState():ROLL_CHOCK.get().defaultBlockState();
            var hi=row==1?SCREWDOWN_CHOCK.get().defaultBlockState():ROLL_CHOCK.get().defaultBlockState();
            blocks.put(new BlockPos(-1,y,z),lo.setValue(PlateRollBlock.End.FACE,EAST));
            blocks.put(new BlockPos(width,y,z),hi.setValue(PlateRollBlock.End.FACE,WEST));
            for(int x=0;x<width;x++)blocks.put(new BlockPos(x,y,z),BENDING_ROLL.get().defaultBlockState().setValue(PlateRollBlock.Roll.AXIS,Direction.Axis.X));
        }
        for(int z=1;z<2*span;z++)for(int x:new int[]{-1,width})blocks.put(new BlockPos(x,0,z),PLANT_FRAME.get().defaultBlockState());
        blocks.put(new BlockPos(-1,1,0),SHEET_FEED_TABLE.get().defaultBlockState().setValue(PlateRollBlock.Table.FACE,UP));
        blocks.put(new BlockPos(-1,1,2*span),SHEET_TAKEOFF_TABLE.get().defaultBlockState().setValue(PlateRollBlock.Table.FACE,UP));
        return Collections.unmodifiableMap(blocks);
    }
    public record View(Map<BlockPos,BlockState> skin,int[] rails,PlateRollGeometry.Die die){}
    public static View exhibit(boolean broad){
        int w=broad?3:1,k=broad?2:1;var raw=sample(w,k);var skin=new LinkedHashMap<BlockPos,BlockState>();var parts=new LinkedHashMap<BlockPos,VoxelPlant.Part>();
        raw.forEach((p,s)->{int joints=0;for(var face:Direction.values())if(VoxelPlantBlock.structuralJoint(s,face,raw.get(p.relative(face))))joints|=1<<face.get3DDataValue();
            var b=(VoxelPlantBlock)s.getBlock();skin.put(p,b.formSurface(VoxelPlantBlock.shell(s,true,joints),p,raw::get));parts.put(p,new VoxelPlant.Part(p,s,b.role(),~joints&63));});
        var box=new VoxelPlant.Bounds(new BlockPos(-1,0,0),new BlockPos(w,1,2*k));
        var g=PlateRollGeometry.read(new VoxelPlant.Snapshot(VoxelPlant.Phase.FORMED,new BlockPos(-1,0,0),PlateRollBlock.FAMILY,Map.copyOf(parts),box,Set.of()));
        if(!g.ready())throw new IllegalStateException("Unworkable plate rolls in the manual");
        return new View(Map.copyOf(skin),PlateRollGeometry.motion(g,BlockPos.ZERO),g.die());
    }
}
