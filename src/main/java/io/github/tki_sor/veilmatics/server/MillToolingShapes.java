package io.github.tki_sor.veilmatics.server;

import static net.minecraft.world.level.block.Block.box;
import io.github.tki_sor.veilmatics.simulation.MillTooling;
import java.util.Map;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/// Cached solids, not a reservation of every empty voxel between the cheeks.
/// The continuous roll passline lives in the actual conveyor block below.
final class MillToolingShapes {
    private MillToolingShapes(){}
    static final Map<Direction,VoxelShape> PASS_DECK=Shapes.rotateHorizontal(
            Shapes.or(box(0,0,0,16,7,3.2),box(0,0,12.8,16,7,16)));
    static final Map<Direction,VoxelShape> MILL=roll(false), LIFTED=roll(true);
    static final Map<Direction,VoxelShape> REEL=spool(false), SHORT=spool(true);
    private static Map<Direction,VoxelShape> roll(boolean raised){
        double lift=raised?MillTooling.YOKE_LIFT:0;
        return Shapes.rotateHorizontal(Shapes.or(
                box(.5,0,2.05,2.8,5.58,4.98),box(.5,0,11.02,2.8,5.58,13.95),
                box(13.2,0,2.05,15.5,5.58,4.98),box(13.2,0,11.02,15.5,5.58,13.95),
                box(.2,4.57,2.43,3.1,7,13.57),box(12.9,4.57,2.43,15.8,7,13.57),
                box(2.7,5.04,9.58,13.3,7.99,11.6),
                box(1.09,Math.max(0,lift-.95),7.42,2.21,10.35+lift,8.58),
                box(13.79,Math.max(0,lift-.95),7.42,14.91,10.35+lift,8.58),
                box(.49,10.28+lift,6.58,2.81,12.22+lift,9.42),
                box(13.19,10.28+lift,6.58,15.51,12.22+lift,9.42),
                box(2.7,10.89+lift,7.62,13.3,11.53+lift,8.38),box(7.57,10.11+lift,6.68,10.24,12.52+lift,9.38)));
    }
    private static Map<Direction,VoxelShape> spool(boolean shortRail){
        double stop=8+16*(MillTooling.farStop(shortRail)+.035);
        // This is the fixed support and arbor, not the entire spinning or
        // ejection envelope. An empty reel doesn't fill its nominal diameter.
        return Shapes.rotateAll(Shapes.or(
                box(1.29,.45,0,14.71,2.41,15.99),box(3,3,0,13,13,1.65),
                box(4.68,4.68,1.65,11.32,11.32,3.2),
                box(3.8,2.78,3.2,12.2,13.22,4.85),box(2.78,3.8,3.2,13.22,12.2,4.85),
                box(6.5,6.5,4.85,9.5,9.5,12.2),box(7.24,7.24,12.2,8.76,8.76,12.86),
                box(12.45,10.22,3.88,13.48,11.24,stop),box(13,2.41,8.78,14.84,4.81,11.11)));
    }
}
