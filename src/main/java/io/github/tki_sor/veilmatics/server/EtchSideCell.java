package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/// A small wet line that grows sideways into a dry process. The second cell
/// only sends its own wafer into its own bridge dock; the owner's first outlet
/// remains where it was. All three examples are built from actual parts.
public final class EtchSideCell{
    public enum Stage{SINGLE,SIDE_PRESS,STAGGERED}
    public static final BlockPos FIRST=new BlockPos(0,0,1);
    public static BlockPos second(Stage s){return new BlockPos(s==Stage.STAGGERED?1:0,0,2);}
    public static BlockPos dock(Stage s){return second(s).west();}
    public static BlockPos platen(Stage s){return dock(s).west(2);}
    public static Map<BlockPos,BlockState> parts(Stage s){
        var map=new LinkedHashMap<BlockPos,BlockState>();
        var p=BlockPos.ZERO;var frame=PLANT_FRAME.get().defaultBlockState();
        map.put(p,ETCHING_HALL.get().defaultBlockState());
        map.put(p.west(),port(ETCHING_STOCK.get(),WEST));map.put(p.east(),port(ETCHING_CRYSTAL.get(),EAST));
        map.put(p.north(),port(ETCHING_RINSE.get(),NORTH));map.put(p.below(),port(ETCHING_GRAINS.get(),DOWN));
        map.put(FIRST,ETCHING_BATH.get().defaultBlockState());map.put(FIRST.east(),port(ETCHING_ELECTRODE.get(),EAST));
        map.put(p.above(),frame);map.put(p.above(2),frame);map.put(FIRST.above(2),frame);
        rail(map,p.west(),FIRST.west(),FIRST,FIRST.east(),p.east());
        if(s!=Stage.SINGLE){
            var wet=second(s);var dock=dock(s);var bed=platen(s);
            map.put(wet,ETCHING_BATH.get().defaultBlockState());map.put(wet.east(),port(ETCHING_ELECTRODE.get(),EAST));
            map.put(dock,EtchingLayouts.track(EAST,WEST));map.put(dock.west(),EtchingLayouts.track(EAST,WEST));
            map.put(bed,ETCHING_PLATEN.get().defaultBlockState());map.put(bed.south(),port(ETCHING_LAMINATOR.get(),SOUTH));
            map.put(bed.west(),port(ETCHING_BOARD_GATE.get(),WEST));rail(map,wet,dock);
        }
        return Collections.unmodifiableMap(map);
    }
    public static final BlockPos CIRCUIT_SELECTOR=dock(Stage.SIDE_PRESS);
    public static final BlockPos CIRCUIT_GATE=CIRCUIT_SELECTOR.south();
    public static final BlockPos CIRCUIT_RECEIVER=CIRCUIT_GATE.south();

    /// A held wafer from the second *same* bath goes to its side platen or
    /// straight out to another plant. Its overhead rail stays above the
    /// branch, so a genuine jaw still lowers the item into the selector.
    public static Map<BlockPos,BlockState> circuitLine(){
        var cells=new LinkedHashMap<>(parts(Stage.SIDE_PRESS));
        cells.put(CIRCUIT_SELECTOR,ETCHING_DIVERTER.get().defaultBlockState().setValue(EtchDiverter.FORK,EtchDiverter.Fork.WEST_SOUTH));
        cells.put(CIRCUIT_GATE,port(ETCHING_CRYSTAL.get(),SOUTH));
        return Collections.unmodifiableMap(cells);
    }
    private static BlockState port(Block b,Direction face){return b.defaultBlockState().setValue(EtchingPart.Port.FACING,face);}
    private static void rail(Map<BlockPos,BlockState> m,BlockPos... sites){for(var b:sites)m.put(b.above(),ETCHING_GANTRY_RAIL.get().defaultBlockState());}
    private EtchSideCell(){}
}
