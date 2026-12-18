package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/// This cutaway is a buildable arrangement, projected by the same volume
/// survey as a live machine. The missing corner and diagonal fall are real.
public final class LathePlans{
    public record Plan(VoxelPlant.Snapshot shape, Map<BlockPos,BlockState> cells, List<BlockPos> feed,
            BlockPos chuck, BlockPos pivot, BlockPos slide, BlockPos clearance,
            Direction axis, boolean left, int bedLength){
        public int job(){return bedLength==6?CenterLathe.HEAVY:CenterLathe.LIGHT;}
        public int blanks(){return CenterLathe.pieces(job());}
    }
    public static Plan corner(boolean left,int bed){
        if(bed!=3&&bed!=6)throw new IllegalArgumentException("Unsupported exhibit center span");
        var core=BlockPos.ZERO;var head=core.above();var slide=head.west(4);var pivot=slide.above().west();
        var branch=left?NORTH:SOUTH;
        var raw=new LinkedHashMap<BlockPos,BlockState>();
        raw.put(core,PRECISION_WORKS.get().defaultBlockState());raw.put(core.north(),PROFILE_SPINDLE.get().defaultBlockState());
        raw.put(core.south(),MACHINING_PORT.get().defaultBlockState());
        raw.put(head,TURNING_HEADSTOCK.get().defaultBlockState().setValue(TurningHeadstock.FACING,EAST));
        for(int i=1;i<=bed;i++)raw.put(core.east(i),PLANT_FRAME.get().defaultBlockState());
        raw.put(head.east(bed),TURNING_TAILSTOCK.get().defaultBlockState().setValue(LiveCenterBlock.FACING,WEST));
        if(bed==6)raw.put(head.east(3),BEAM_STEADY.get().defaultBlockState().setValue(BeamSteadyBlock.FACING,WEST));
        for(int i=1;i<=3;i++)raw.put(head.west(i),rack(EAST));
        raw.put(slide,BAR_FEED_SLIDE.get().defaultBlockState().setValue(BarFeedCradle.FACING,EAST));
        raw.put(slide.above(),rack(EAST));raw.put(pivot,BAR_TURN_RACK.get().defaultBlockState().setValue(BarFeedCradle.FACING,EAST));
        raw.put(pivot.relative(branch),rack(branch.getOpposite()));
        raw.put(pivot.relative(branch,2),rack(branch.getOpposite()));
        var shape=VoxelPlant.preview(core,p->raw.getOrDefault(p,Blocks.AIR.defaultBlockState()));
        var fit=CenterLathe.fit(shape,head);
        if(!shape.formed()||fit==null||fit.length()!=bed||!fit.fits(bed==6?CenterLathe.HEAVY:CenterLathe.LIGHT))throw new IllegalStateException("Native lathe supports do not form");
        var skinned=new LinkedHashMap<BlockPos,BlockState>();
        for(var pair:raw.entrySet())skinned.put(pair.getKey(),VoxelPlant.projected(shape,shape.parts().get(pair.getKey()),pair.getValue()));
        return new Plan(shape,Map.copyOf(skinned),List.of(pivot.relative(branch,2),pivot.relative(branch),pivot,
                           slide.above(),slide,head.west(3),head.west(2),head.west()),head,pivot,slide,slide.east().above(),EAST,left,fit.length());
    }
    private static BlockState rack(Direction d){return BAR_FEED_CRADLE.get().defaultBlockState().setValue(BarFeedCradle.FACING,d);}
    private LathePlans(){}
}
