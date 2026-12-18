package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/// Three placed layouts for the same wet operation and the same set of
/// functional parts. Only actual structural rails and support steel differ.
public final class EtchBuildExamples {
    public enum Style { LINE, STACK, BRIDGE }
    public record Bay(BlockPos bath, BlockPos electrode, Direction outward) {}
    public record Example(Map<BlockPos, BlockState> cells, List<Bay> bays, List<BlockPos> guide) {
        /// A separate real-placement map. Callers still need the normal paid
        /// placement transaction; guides are not snapped into empty space.
        public Map<BlockPos, BlockState> withGuide(BlockState rail) {
            var result = new LinkedHashMap<>(cells);
            for (var p : guide) {
                if (result.putIfAbsent(p, rail) != null) throw new IllegalArgumentException("Guide meets a body at " + p);
            }
            return Collections.unmodifiableMap(result);
        }
    }

    private EtchBuildExamples() {}

    public static Example example(Style style) {
        return switch (style) {
            case LINE -> with(
                List.of(new BlockPos(0,1,0), new BlockPos(0,2,0), new BlockPos(0,2,1), new BlockPos(0,2,2), new BlockPos(0,2,3)),
                guide(-1,1,0, -1,1,1, 0,1,1, 0,1,2, 0,1,3, 1,1,3, 1,1,2, 1,1,1, 1,1,0),
                bay(0,0,1,EAST), bay(0,0,2,EAST), bay(0,0,3,EAST));
            case STACK -> with(
                List.of(new BlockPos(0,1,0), new BlockPos(0,2,0), new BlockPos(0,3,0),
                    new BlockPos(0,4,0), new BlockPos(0,5,0), new BlockPos(0,5,1)),
                guide(-1,1,0, -1,1,1, 0,1,1, 0,1,2, -1,2,1, -1,3,1, -1,4,1, 0,4,1,
                      1,4,1, 1,4,2, 1,3,2, 1,2,2, 1,1,2, 1,1,1, 1,1,0),
                bay(0,0,1,EAST), bay(0,0,2,EAST), bay(0,3,1,EAST));
            case BRIDGE -> with(
                List.of(new BlockPos(0,1,0), new BlockPos(0,2,0),
                    new BlockPos(0,3,0), new BlockPos(1,3,0), new BlockPos(2,3,0),
                    new BlockPos(3,3,0), new BlockPos(4,3,0), new BlockPos(4,2,0),
                    new BlockPos(4,1,0), new BlockPos(4,0,0)),
                guide(-1,1,0, -1,1,1, 0,1,1, 1,1,1, 1,1,0,
                      0,2,1, 0,3,1, 1,3,1, 2,3,1, 3,3,1, 4,3,1, 4,2,1, 4,1,1, 4,1,2),
                bay(0,0,1,SOUTH), bay(4,0,1,WEST), bay(4,0,2,SOUTH));
        };
    }

    public static final BlockPos TAIL_INLET=new BlockPos(5,0,2);
    public static final BlockPos TAIL_OUTLET=new BlockPos(5,0,5);
    public static final BlockPos TAIL_PRESS=new BlockPos(5,0,4);
    public static final BlockPos TAIL_POWER=new BlockPos(6,0,4);

    /// Optional downstream dry operation. A real clip drops the etched board
    /// into the first transfer head; adjacent directed link cells pass the same
    /// item into the press. The ordinary finished-crystal outlet remains for
    /// the other baths.
    public static Example bridgeWithPress() {
        var bridge=example(Style.BRIDGE);
        var cells=new LinkedHashMap<>(bridge.cells());
        cells.put(TAIL_INLET,EtchingLayouts.track(WEST,SOUTH));
        cells.put(TAIL_INLET.south(),EtchingLayouts.track(NORTH,SOUTH));
        cells.put(TAIL_PRESS,ETCHING_PLATEN.get().defaultBlockState());
        cells.put(TAIL_POWER,port(ETCHING_LAMINATOR.get(),EAST));
        cells.put(TAIL_OUTLET,port(ETCHING_BOARD_GATE.get(),SOUTH));
        var rail=new java.util.ArrayList<>(bridge.guide());
        rail.add(TAIL_INLET.above());
        return new Example(Collections.unmodifiableMap(cells),bridge.bays(),List.copyOf(rail));
    }

    private static List<BlockPos> guide(int... xyz) {
        var cells = new java.util.ArrayList<BlockPos>();
        for (int i = 0; i < xyz.length; i += 3) cells.add(new BlockPos(xyz[i],xyz[i+1],xyz[i+2]));
        return List.copyOf(cells);
    }

    private static Example with(List<BlockPos> steel, List<BlockPos> guide, Bay... bays) {
        Map<BlockPos, BlockState> cells = new LinkedHashMap<>();
        BlockPos p = BlockPos.ZERO;
        cells.put(p, ETCHING_HALL.get().defaultBlockState());
        cells.put(p.west(), port(ETCHING_STOCK.get(), WEST));
        cells.put(p.east(), port(ETCHING_CRYSTAL.get(), EAST));
        cells.put(p.north(), port(ETCHING_RINSE.get(), NORTH));
        cells.put(p.below(), port(ETCHING_GRAINS.get(), DOWN));
        for (var pos : steel) cells.put(pos, PLANT_FRAME.get().defaultBlockState());
        for (var bay : bays) {
            cells.put(bay.bath(), ETCHING_BATH.get().defaultBlockState());
            cells.put(bay.electrode(), port(ETCHING_ELECTRODE.get(), bay.outward()));
        }
        return new Example(Collections.unmodifiableMap(cells), List.of(bays), guide);
    }

    private static Bay bay(int x, int y, int z, Direction side) {
        var p = new BlockPos(x,y,z);
        return new Bay(p, p.relative(side), side);
    }

    private static BlockState port(Block b, Direction face) {
        return b.defaultBlockState().setValue(EtchingPart.Port.FACING, face);
    }
}
