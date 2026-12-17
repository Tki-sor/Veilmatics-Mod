package io.github.tki_sor.veilmatics.server;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/// A wall bracket or ceiling hanger telescopes to the first transverse service directly
/// under its shoe. It is not a socket and never changes the route of a line.
public record LoomBrace(AABB shank, AABB pad) {
    private static final Vec3 CENTER = new Vec3(8,8,8);

    public static boolean exposed(BlockState state, Direction face) {
        return (state.getBlock() instanceof ConduitBlock || state.getValueOrElse(TransportBlock.UNDER,false))
                && LoomGauge.exposed(state,face);
    }

    public static boolean deckTop(BlockState state, Direction face) {
        return state.getBlock() instanceof ConduitBlock && Conduits.deck(state) && face == Direction.UP;
    }

    public static boolean grips(BlockGetter level, BlockPos pos, BlockState state, Direction face) {
        return exposed(state,face) && level.getBlockEntity(pos) instanceof ConduitHost host
                && reach(host.conduits().parts(),host.conduits().geometry().forms(),face) > 0;
    }

    static boolean faces(BlockState bracket, Direction face) {
        return bracket != null && bracket.getBlock() instanceof PipeStandBlock
                && bracket.getValue(PipeStandBlock.FACING) == face.getOpposite();
    }

    static List<LoomBrace> shoes(BlockState state, List<LoomPart> parts, List<LoomGeometry.Form> forms,
                                 BlockState[] neighbors) {
        List<LoomBrace> result = null;
        for (var face : Conduits.FACES) {
            if (!faces(neighbors[face.ordinal()],face) || !exposed(state,face)) continue;
            double length = reach(parts,forms,face);
            if (length <= 0) continue;
            if (result == null) result = new ArrayList<>(2);
            double joint = Math.max(0,length-.65);
            result.add(new LoomBrace(rod(face,0,joint,.65),rod(face,joint,length+.03,1.13)));
        }
        return result == null ? List.of() : List.copyOf(result);
    }

    private static AABB rod(Direction face, double start, double stop, double width) {
        var axis = face.getAxis();
        boolean positive = face.getAxisDirection() == Direction.AxisDirection.POSITIVE;
        var a = LoomGeometry.on(CENTER,axis,positive ? 16-start : start);
        var b = LoomGeometry.on(CENTER,axis,positive ? 16-stop : stop);
        return new AABB(a,b).inflate(axis == Direction.Axis.X ? 0 : width,axis == Direction.Axis.Y ? 0 : width,
                axis == Direction.Axis.Z ? 0 : width);
    }

    private static double reach(List<LoomPart> parts, List<LoomGeometry.Form> forms, Direction face) {
        var axis = face.getAxis();
        boolean positive = face.getAxisDirection() == Direction.AxisDirection.POSITIVE;
        double nearest = Double.POSITIVE_INFINITY;
        boolean transverse = false;
        for (int i=0;i<parts.size();i++) {
            for (var leg : forms.get(i).legs()) {
                var body = leg.tube(parts.get(i).kind().radius());
                if (axis != Direction.Axis.X && (body.minX > 8 || body.maxX < 8)
                        || axis != Direction.Axis.Y && (body.minY > 8 || body.maxY < 8)
                        || axis != Direction.Axis.Z && (body.minZ > 8 || body.maxZ < 8)) continue;
                double distance = positive ? 16-body.max(axis) : body.min(axis);
                if (distance < nearest) {
                    nearest = distance;
                    transverse = leg.axis() != axis;
                }
            }
        }
        return transverse ? nearest : -1;
    }
}
