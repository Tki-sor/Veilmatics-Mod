package io.github.tki_sor.veilmatics.server;

import java.util.Map;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// Collision for the press dock's steel, not its moving workpiece or the full
/// factory envelope. Model coordinates use the same 0..16 block grid. Rotation of an
/// elbow is selected by the resolved, physically reachable previous contact.
/// Keep this static and immutable; render or collision lookup must not resurvey the machine.
public final class PressDockFootprint {
    private PressDockFootprint() {}

    private static final VoxelShape LOOSE=body(
        Block.box(2.42, 0.7, 0, 3.75, 1.8, 16),
        Block.box(2.42, 1.8, 0, 3.75, 3.9, 16),
        Block.box(2.22, 3.9, 0, 3.95, 4.57, 16),
        Block.box(12.25, 0.7, 0, 13.58, 1.8, 16),
        Block.box(12.25, 1.8, 0, 13.58, 3.9, 16),
        Block.box(12.05, 3.9, 0, 13.78, 4.57, 16),
        Block.box(2.15, 1.18, 7.02, 13.85, 2.41, 8.97),
        Block.box(3.78, 2.41, 7.18, 12.22, 3.67, 8.82),
        Block.box(1.28, 0.4, 0.62, 4.72, 2.43, 2.95),
        Block.box(1.73, 2.43, 0.93, 4.27, 3.91, 2.64),
        Block.box(11.28, 0.4, 13.04, 14.72, 2.43, 15.37),
        Block.box(11.73, 2.43, 13.35, 14.27, 3.91, 15.06),
        Block.box(3.63, 4.28, 1.22, 12.37, 6.65, 3.09),
        Block.box(3.63, 4.71, 0.86, 12.37, 6.2, 3.45),
        Block.box(3.32, 5.79, 1.21, 12.68, 7, 3.1),
        Block.box(3.05, 4.08, 1.33, 3.99, 6.33, 2.98),
        Block.box(12.01, 4.08, 1.33, 12.95, 6.33, 2.98),
        Block.box(3.63, 4.28, 4.77, 12.37, 6.65, 6.64),
        Block.box(3.63, 4.71, 4.41, 12.37, 6.2, 7),
        Block.box(3.32, 5.79, 4.76, 12.68, 7, 6.65),
        Block.box(3.05, 4.08, 4.88, 3.99, 6.33, 6.53),
        Block.box(12.01, 4.08, 4.88, 12.95, 6.33, 6.53),
        Block.box(3.63, 4.28, 8.32, 12.37, 6.65, 10.19),
        Block.box(3.63, 4.71, 7.96, 12.37, 6.2, 10.55),
        Block.box(3.32, 5.79, 8.31, 12.68, 7, 10.2),
        Block.box(3.05, 4.08, 8.43, 3.99, 6.33, 10.08),
        Block.box(12.01, 4.08, 8.43, 12.95, 6.33, 10.08),
        Block.box(3.63, 4.28, 11.86, 12.37, 6.65, 13.73),
        Block.box(3.63, 4.71, 11.5, 12.37, 6.2, 14.09),
        Block.box(3.32, 5.79, 11.85, 12.68, 7, 13.74),
        Block.box(3.05, 4.08, 11.97, 3.99, 6.33, 13.62),
        Block.box(12.01, 4.08, 11.97, 12.95, 6.33, 13.62));
    private static final VoxelShape BASE=body(
        Block.box(2.15, 1.18, 7.02, 13.85, 2.41, 8.97),
        Block.box(3.78, 2.41, 7.18, 12.22, 3.67, 8.82),
        Block.box(3, 1.1, 4.35, 13, 2.45, 5.31),
        Block.box(3, 1.1, 10.85, 13, 2.45, 11.82));
    private static final VoxelShape STRAIGHT=body(
        Block.box(2.42, 0.7, 0, 3.75, 1.8, 16),
        Block.box(2.42, 1.8, 0, 3.75, 3.9, 16),
        Block.box(2.22, 3.9, 0, 3.95, 4.57, 16),
        Block.box(12.25, 0.7, 0, 13.58, 1.8, 16),
        Block.box(12.25, 1.8, 0, 13.58, 3.9, 16),
        Block.box(12.05, 3.9, 0, 13.78, 4.57, 16),
        Block.box(3.63, 4.28, 1.02, 12.37, 6.65, 3.23),
        Block.box(3.63, 4.71, 0.66, 12.37, 6.2, 3.59),
        Block.box(3.32, 5.79, 1.01, 12.68, 7, 3.24),
        Block.box(3.05, 4.08, 1.13, 3.99, 6.33, 3.12),
        Block.box(12.01, 4.08, 1.13, 12.95, 6.33, 3.12),
        Block.box(3.63, 4.28, 4.79, 12.37, 6.65, 7),
        Block.box(3.63, 4.71, 4.43, 12.37, 6.2, 7.36),
        Block.box(3.32, 5.79, 4.78, 12.68, 7, 7.01),
        Block.box(3.05, 4.08, 4.9, 3.99, 6.33, 6.89),
        Block.box(12.01, 4.08, 4.9, 12.95, 6.33, 6.89),
        Block.box(3.63, 4.28, 8.56, 12.37, 6.65, 10.77),
        Block.box(3.63, 4.71, 8.2, 12.37, 6.2, 11.13),
        Block.box(3.32, 5.79, 8.55, 12.68, 7, 10.78),
        Block.box(3.05, 4.08, 8.67, 3.99, 6.33, 10.66),
        Block.box(12.01, 4.08, 8.67, 12.95, 6.33, 10.66),
        Block.box(3.63, 4.28, 12.33, 12.37, 6.65, 14.54),
        Block.box(3.63, 4.71, 11.97, 12.37, 6.2, 14.9),
        Block.box(3.32, 5.79, 12.32, 12.68, 7, 14.55),
        Block.box(3.05, 4.08, 12.44, 3.99, 6.33, 14.43),
        Block.box(12.01, 4.08, 12.44, 12.95, 6.33, 14.43));
    private static final VoxelShape TURN_LEFT=body(
        Block.box(10.87, 0.7, 0, 12.21, 1.8, 7.25),
        Block.box(10.87, 1.8, 0, 12.21, 3.9, 7.25),
        Block.box(10.67, 3.9, 0, 12.41, 4.57, 7.25),
        Block.box(2.42, 0.7, 0, 3.75, 1.8, 2.48),
        Block.box(2.42, 1.8, 0, 3.75, 3.9, 2.48),
        Block.box(2.22, 3.9, 0, 3.95, 4.57, 2.48),
        Block.box(9.48, 0.4, 3.76, 12.92, 2.43, 6.09),
        Block.box(9.93, 2.43, 4.07, 12.47, 3.91, 5.78),
        Block.box(3.01, 0.4, 12, 6.45, 2.43, 14.33),
        Block.box(3.46, 2.43, 12.31, 6, 3.91, 14.02),
        Block.box(2.78, 3.08, 12.2, 3.5, 5.17, 14.12),
        Block.box(0, 0.7, 2.42, 3.3, 3.9, 3.75),
        Block.box(0, 0.7, 12.25, 4.92, 3.9, 13.58),
        Block.box(0, 3.9, 2.22, 3.3, 4.57, 3.95),
        Block.box(0, 3.9, 12.05, 4.92, 4.57, 13.78),
        Block.box(0.45, 4.54, 3.45, 2.19, 6.43, 12.64),
        Block.box(0.79, 6.27, 3.5, 1.84, 7, 12.58),
        Block.box(2.06, 4.54, 3.45, 3.8, 6.43, 12.64),
        Block.box(2.4, 6.27, 3.5, 3.45, 7, 12.58),
        Block.box(3.84, 4.54, 0.66, 12.53, 6.43, 2.84),
        Block.box(3.91, 6.27, 0.98, 12.46, 7, 2.51),
        Block.box(3.84, 4.54, 4, 12.53, 6.43, 6.18),
        Block.box(3.91, 6.27, 4.06, 12.46, 7, 5.46),
        Block.box(3.9465, 4.24, 5.2826, 6.2567, 6.67, 7.5928),
        Block.box(4.7081, 4.24, 6.0443, 7.0184, 6.67, 8.3545),
        Block.box(5.4698, 4.24, 6.8059, 7.78, 6.67, 9.1161),
        Block.box(6.2314, 4.24, 7.5676, 8.5417, 6.67, 9.8778),
        Block.box(6.9931, 4.24, 8.3292, 9.3033, 6.67, 10.6395),
        Block.box(7.7548, 4.24, 9.0909, 10.065, 6.67, 11.4011),
        Block.box(8.5164, 4.24, 9.8525, 10.8266, 6.67, 12.1628),
        Block.box(4.2293, 6.26, 5.5513, 6.0658, 7, 7.3878),
        Block.box(4.9698, 6.26, 6.2918, 6.8062, 7, 8.1282),
        Block.box(5.7102, 6.26, 7.0322, 7.5467, 7, 8.8687),
        Block.box(6.4506, 6.26, 7.7726, 8.2871, 7, 9.6091),
        Block.box(7.1911, 6.26, 8.5131, 9.0275, 7, 10.3495),
        Block.box(7.9315, 6.26, 9.2535, 9.768, 7, 11.09),
        Block.box(8.672, 6.26, 9.994, 10.5084, 7, 11.8304),
        Block.box(1.8322, 1.6, 8.6767, 3.4586, 4.55, 10.3031),
        Block.box(2.6383, 1.6, 9.4828, 4.2647, 4.55, 11.1092),
        Block.box(3.4444, 1.6, 10.2889, 5.0708, 4.55, 11.9153),
        Block.box(4.2505, 1.6, 11.095, 5.8769, 4.55, 12.7214),
        Block.box(5.0566, 1.6, 11.9011, 6.683, 4.55, 13.5275),
        Block.box(5.8627, 1.6, 12.7072, 7.4891, 4.55, 14.3336));
    private static final VoxelShape TURN_RIGHT=body(
        Block.box(3.79, 0.7, 0, 5.13, 1.8, 7.25),
        Block.box(3.79, 1.8, 0, 5.13, 3.9, 7.25),
        Block.box(3.59, 3.9, 0, 5.33, 4.57, 7.25),
        Block.box(12.25, 0.7, 0, 13.58, 1.8, 2.48),
        Block.box(12.25, 1.8, 0, 13.58, 3.9, 2.48),
        Block.box(12.05, 3.9, 0, 13.78, 4.57, 2.48),
        Block.box(3.08, 0.4, 3.76, 6.52, 2.43, 6.09),
        Block.box(3.53, 2.43, 4.07, 6.07, 3.91, 5.78),
        Block.box(9.55, 0.4, 12, 12.99, 2.43, 14.33),
        Block.box(10, 2.43, 12.31, 12.54, 3.91, 14.02),
        Block.box(12.5, 3.08, 12.2, 13.22, 5.17, 14.12),
        Block.box(12.7, 0.7, 2.42, 16, 3.9, 3.75),
        Block.box(11.08, 0.7, 12.25, 16, 3.9, 13.58),
        Block.box(12.7, 3.9, 2.22, 16, 4.57, 3.95),
        Block.box(11.08, 3.9, 12.05, 16, 4.57, 13.78),
        Block.box(13.81, 4.54, 3.45, 15.55, 6.43, 12.64),
        Block.box(14.16, 6.27, 3.5, 15.21, 7, 12.58),
        Block.box(12.2, 4.54, 3.45, 13.94, 6.43, 12.64),
        Block.box(12.55, 6.27, 3.5, 13.6, 7, 12.58),
        Block.box(3.47, 4.54, 0.66, 12.16, 6.43, 2.84),
        Block.box(3.54, 6.27, 0.98, 12.09, 7, 2.51),
        Block.box(3.47, 4.54, 4, 12.16, 6.43, 6.18),
        Block.box(3.54, 6.27, 4.06, 12.09, 7, 5.46),
        Block.box(5.1734, 4.24, 9.8525, 7.4836, 6.67, 12.1628),
        Block.box(5.935, 4.24, 9.0909, 8.2452, 6.67, 11.4011),
        Block.box(6.6967, 4.24, 8.3292, 9.0069, 6.67, 10.6395),
        Block.box(7.4583, 4.24, 7.5676, 9.7686, 6.67, 9.8778),
        Block.box(8.22, 4.24, 6.8059, 10.5302, 6.67, 9.1161),
        Block.box(8.9816, 4.24, 6.0443, 11.2919, 6.67, 8.3545),
        Block.box(9.7433, 4.24, 5.2826, 12.0535, 6.67, 7.5928),
        Block.box(5.4916, 6.26, 9.994, 7.328, 7, 11.8304),
        Block.box(6.232, 6.26, 9.2535, 8.0685, 7, 11.09),
        Block.box(6.9725, 6.26, 8.5131, 8.8089, 7, 10.3495),
        Block.box(7.7129, 6.26, 7.7726, 9.5494, 7, 9.6091),
        Block.box(8.4533, 6.26, 7.0322, 10.2898, 7, 8.8687),
        Block.box(9.1938, 6.26, 6.2918, 11.0302, 7, 8.1282),
        Block.box(9.9342, 6.26, 5.5513, 11.7707, 7, 7.3878),
        Block.box(8.5109, 1.6, 12.7072, 10.1373, 4.55, 14.3336),
        Block.box(9.317, 1.6, 11.9011, 10.9434, 4.55, 13.5275),
        Block.box(10.1231, 1.6, 11.095, 11.7495, 4.55, 12.7214),
        Block.box(10.9292, 1.6, 10.2889, 12.5556, 4.55, 11.9153),
        Block.box(11.7353, 1.6, 9.4828, 13.3617, 4.55, 11.1092),
        Block.box(12.5414, 1.6, 8.6767, 14.1678, 4.55, 10.3031));
    private static final VoxelShape SHOE=body(
        Block.box(2.1, 0.86, 0, 4.03, 2.64, 1.24),
        Block.box(11.97, 0.86, 0, 13.9, 2.64, 1.24),
        Block.box(3.37, 3.44, 0.76, 12.63, 4.14, 1.28));
    private static final VoxelShape FLANGE=body(
        Block.box(2.1, 1.9, 0, 4.03, 3.96, 1.24),
        Block.box(11.97, 1.9, 0, 13.9, 3.96, 1.24));

    private record Sides(Map<Direction,VoxelShape> shoe,Map<Direction,VoxelShape> flange){}
    private static final Map<Direction,VoxelShape> RAW = Shapes.rotateHorizontal(LOOSE);
    private static final Sides PARK = couple(BASE);
    private static final Sides LIVE_STRAIGHT = couple(body(BASE,STRAIGHT));
    private static final Sides LIVE_LEFT = couple(body(BASE,TURN_LEFT));
    private static final Sides LIVE_RIGHT = couple(body(BASE,TURN_RIGHT));

    public static VoxelShape loose(Direction outward) {
        return RAW.get(outward);
    }

    public static VoxelShape resting(Direction outward,boolean joinedForward) {
        return at(PARK,outward,joinedForward);
    }

    /// incoming points outward *from the dock* toward its preceding rail or
    /// roller. It is not the tangent of a moving piece.
    public static VoxelShape working(@Nullable Direction incoming,Direction outward,boolean joinedForward) {
        if(incoming==null||!incoming.getAxis().isHorizontal()||incoming==outward)
            return resting(outward,joinedForward);
        if(incoming==outward.getOpposite())return at(LIVE_STRAIGHT,outward,joinedForward);
        return at(incoming==outward.getCounterClockWise()?LIVE_LEFT:LIVE_RIGHT,outward,joinedForward);
    }

    private static VoxelShape at(Sides shape,Direction outward,boolean joinedForward) {
        return (joinedForward?shape.flange():shape.shoe()).get(outward);
    }

    private static Sides couple(VoxelShape base) {
        return new Sides(Shapes.rotateHorizontal(body(base,SHOE)),Shapes.rotateHorizontal(body(base,FLANGE)));
    }

    private static VoxelShape body(VoxelShape... pieces) {
        var combined=Shapes.empty();
        for(var piece:pieces) combined=Shapes.or(combined,piece);
        return combined.optimize();
    }
}
