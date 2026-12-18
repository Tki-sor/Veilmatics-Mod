package io.github.tki_sor.veilmatics.server;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;

/// The horizontal swept **load**, separate from the metal of a press dock.
/// Compile on a real route edit. A turn is the union of its two actual arms
/// through the center pin, not a square over all four faces or the whole frame.
public final class PressDockPath {
    public static final double SCALE=.53;
    public static final double CARGO_Y=.52;
    public static final double STOCK_Y=7/16d;
    private static final double HALF=9/32d, NEAR=.5-HALF, FAR=.5+HALF;
    private static final double TOP=13/16d;

    private PressDockPath() {}

    /// Incoming points from this seat back to the real preceding guide or
    /// roller; outgoing points toward the next roller or exposed machine port.
    /// Spans stop at the port face, so an adjoining public conveyor and every
    /// part of the neighboring aisle remain their own. Both elbow arms may use
    /// one work id with PlantEnvelope; both must be clear before a paid step.
    public static List<AABB> at(BlockPos pos,Direction incoming,Direction outgoing) {
        if(!incoming.getAxis().isHorizontal()||!outgoing.getAxis().isHorizontal()||incoming==outgoing)
            throw new IllegalArgumentException("A press dock needs two distinct horizontal contact faces");
        if(incoming.getOpposite()==outgoing){
            var prism=outgoing.getAxis()==Direction.Axis.X ? box(0,NEAR,1,FAR) : box(NEAR,0,FAR,1);
            return List.of(prism.move(pos));
        }
        return List.of(arm(incoming).move(pos),arm(outgoing).move(pos));
    }

    /// Only the shared lip of two adjacent route cells needs both supports.
    /// Use the same load profile here and in the two arms of a corner.
    static AABB seam(BlockPos a,BlockPos b) {
        boolean alongX=a.getX()!=b.getX();
        return box(Math.min(a.getX(),b.getX())+(alongX?FAR:NEAR),
                   Math.min(a.getZ(),b.getZ())+(alongX?NEAR:FAR),
                   Math.max(a.getX(),b.getX())+(alongX?NEAR:FAR),
                   Math.max(a.getZ(),b.getZ())+(alongX?FAR:NEAR)).move(0,a.getY(),0);
    }

    private static AABB arm(Direction side) {
        return switch(side) {
            case NORTH -> box(NEAR,0,FAR,FAR);
            case SOUTH -> box(NEAR,NEAR,FAR,1);
            case WEST -> box(0,NEAR,FAR,FAR);
            case EAST -> box(NEAR,NEAR,1,FAR);
            default -> throw new IllegalArgumentException("The press dock has no vertical transfer");
        };
    }

    private static AABB box(double x0,double z0,double x1,double z1) {
        return new AABB(x0,STOCK_Y+1/256d,z0,x1,TOP,z1);
    }
}
