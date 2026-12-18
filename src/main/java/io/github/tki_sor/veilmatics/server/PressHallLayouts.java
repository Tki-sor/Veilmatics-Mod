package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/// Three *examples* built from normal construction states. They go through
/// the same bounded survey and load paths as a player layout, never a template check.
public final class PressHallLayouts {
    public record Draft(BlockPos root,BlockPos control,List<BlockPos> dies,Map<BlockPos,BlockState> body){}
    // All three use the same five structural roles and no machine-specific
    // constructor. The installed world is surveyed by production, not by this drawing.
    public static Draft build(BlockPos p,int shape){
        var b=new LinkedHashMap<BlockPos,BlockState>();var work=new ArrayList<BlockPos>();
        int length=shape==0?3:2;int floors=shape==1?2:1;
        for(int floor=0;floor<floors;floor++){
            var deck=p.above(floor*5);
            for(int x=-length;x<=length;x++){
                put(b,deck.offset(x,-1,0),HALL_PRESS_BEAM.get());put(b,deck.offset(x,4,0),HALL_PRESS_BEAM.get());
            }
            for(int y=0;y<4;y++){put(b,deck.offset(-length,y,0),HALL_PRESS_COLUMN.get());put(b,deck.offset(length,y,0),HALL_PRESS_COLUMN.get());}
            if(shape==0){bay(b,work,deck.west(),false);bay(b,work,deck.east(),false);}
            else bay(b,work,deck,false);
            if(shape==2){
                for(int z=1;z<=6;z++){put(b,deck.offset(length,-1,z),HALL_PRESS_BEAM.get());put(b,deck.offset(length,4,z),HALL_PRESS_BEAM.get());}
                for(int y=0;y<4;y++)put(b,deck.offset(length,y,6),HALL_PRESS_COLUMN.get());
                bay(b,work,deck.offset(length,0,3),true);
            }
        }
        var panel=p.south(3);put(b,p.south().below(),HALL_PRESS_BEAM.get());put(b,p.south(2).below(),HALL_PRESS_BEAM.get());
        put(b,panel.below(),HALL_PRESS_BEAM.get());put(b,panel,HALL_PRESS_CONTROL.get());
        return new Draft(p,panel,List.copyOf(work),Map.copyOf(b));
    }
    private static void bay(Map<BlockPos,BlockState> b,List<BlockPos> spots,BlockPos at,boolean sideways){
        var s=HALL_PRESS_BED.get().defaultBlockState();
        b.put(at,s.setValue(PressHallBed.FACING,sideways?EAST:NORTH));put(b,at.above(3),HALL_PRESS_RAM.get());spots.add(at);
    }
    private static void put(Map<BlockPos,BlockState> d,BlockPos p,Block b){d.put(p,b.defaultBlockState());}
    private PressHallLayouts(){}
}
