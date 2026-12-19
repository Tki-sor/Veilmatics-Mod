package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/// Three workshop drawings use the same active stages; the boiler and both
/// nozzles appear wherever players put their real ports. None is a shape rule.
public final class SteamTrainDrawings {
    public enum Arrangement { FLOOR, TOWER, OFFSET, STARTER }
    public record Drawing(Map<BlockPos,BlockState> raw,Map<BlockPos,BlockState> fitted,SteamTrainLayout.Plan plan) {}
    private SteamTrainDrawings(){}

    public static Drawing build(Arrangement a) { return build(a,false); }
    public static Drawing build(Arrangement a,boolean sideVanes) {return build(a,sideVanes,false);}
    public static Drawing build(Arrangement a,boolean sideVanes,boolean castFeet) {
        return switch(a){
            case FLOOR -> furnished(EAST,5,2,false,false);
            case TOWER -> furnished(SOUTH,5,2,false,false);
            case STARTER -> furnished(EAST,4,1,true,false);
            case OFFSET -> furnished(EAST,8,3,false,true);
        };
    }

    /// Placement example, not a template check: nine active axial cells.
    /// Directions, construction blocks and terminal faces are all ordinary
    /// player-placeable states. The boiler and return are separate machinery.
    public static Drawing foundry(Direction toInlet){return furnished(toInlet,5,2,false,false);}
    public static Drawing expanded(Direction toInlet){return furnished(toInlet,8,3,false,true);}

    private static Drawing furnished(Direction toInlet,int sections,int fields,boolean single,boolean reversePorts){
        if(!toInlet.getAxis().isHorizontal())throw new IllegalArgumentException("Horizontal axis required");
        var c=new LinkedHashMap<BlockPos,BlockState>();
        var core=BlockPos.ZERO;
        var side=SteamTrainFootprint.side(toInlet);
        face(c,core,TRAIN_ALTERNATOR.get(),toInlet.getOpposite());
        for(int pos=-fields;pos<0;pos++)axial(c,core.relative(toInlet.getOpposite(),-pos),TRAIN_FIELD_END.get(),toInlet);
        for(int pos=1;pos<=sections;pos++){
            var j=core.relative(toInlet,pos);
            axial(c,j,pos==sections?TRAIN_IMPULSE_WHEEL.get():single?TRAIN_THRUST_BEARING.get():TRAIN_EXPANSION_WHEEL.get(),toInlet);
            axial(c,j.below(),TRAIN_THRUST_BEARING.get(),DOWN);
            axial(c,j.above(),TRAIN_THRUST_BEARING.get(),UP);
            for(var flank:List.of(side,side.getOpposite())){
                if(pos==sections&&flank==(reversePorts?side.getOpposite():side)||pos==1&&flank==(reversePorts?side:side.getOpposite()))continue;
                axial(c,j.relative(flank),TRAIN_THRUST_BEARING.get(),flank);
                axial(c,j.relative(flank).below(),TRAIN_THRUST_BEARING.get(),DOWN);
                if(!single&&pos>=2&&pos<=sections-Math.max(1,sections/2))axial(c,j.relative(flank,2),TRAIN_THRUST_BEARING.get(),flank);
            }
            if(!single&&pos>=2&&pos<=sections-Math.max(1,sections/2))
                axial(c,j.above(2),TRAIN_THRUST_BEARING.get(),UP);
            if(sections>=8&&pos>=3&&pos<=4)
                axial(c,j.above(3),TRAIN_THRUST_BEARING.get(),UP);
        }
        axial(c,core.relative(toInlet,sections+1),TRAIN_THRUST_BEARING.get(),toInlet);
        var entry=reversePorts?side.getOpposite():side;var exit=entry.getOpposite();
        face(c,core.relative(toInlet,sections).relative(entry),TRAIN_INLET.get(),entry);
        face(c,core.relative(toInlet).relative(exit),TRAIN_EXHAUST.get(),exit);
        var shape=VoxelPlant.preview(core,c.get(core),p->c.getOrDefault(p,Blocks.AIR.defaultBlockState()));
        var fitted=new LinkedHashMap<BlockPos,BlockState>();var plan=SteamTrainLayout.read(shape);
        if(!shape.formed()||plan==null)throw new IllegalStateException("Foundry dimensions could not form");
        shape.parts().values().forEach(p->fitted.put(p.pos(),VoxelPlant.projected(shape,p,c.get(p.pos()))));
        return new Drawing(Collections.unmodifiableMap(c),Collections.unmodifiableMap(fitted),plan);
    }

    private static void face(Map<BlockPos,BlockState> cells,BlockPos pos,Block b,Direction side) {
        cells.put(pos,b.defaultBlockState().setValue(SteamTrainBlock.Port.FACE,side));
    }
    private static void axial(Map<BlockPos,BlockState> cells,BlockPos pos,Block b,Direction side) {
        cells.put(pos,b.defaultBlockState().setValue(SteamTrainBlock.Axial.AXIS,side.getAxis()));
    }
}
