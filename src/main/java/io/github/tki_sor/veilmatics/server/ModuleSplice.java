package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.ModuleDrawing.Part;
import io.github.tki_sor.veilmatics.server.ModuleDrawing.Refused;
import io.github.tki_sor.veilmatics.simulation.ModuleRow;
import java.util.HashMap;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/// Zero aisle is an explicit splice, not permission to abut arbitrary machines.
/// Check the two cut faces once, in source coordinates. Replicas must line up
/// lane-for-lane without creating a branch, crossing an elbow or losing a valve.
final class ModuleSplice {
    private ModuleSplice() {}

    static void check(ModuleDrawing drawing, ModuleRow row, BlockPos pin) {
        int dx = row.stepX(drawing.span), dz = row.stepZ(drawing.span);
        Direction forward = row.alongX() ? dx > 0 ? Direction.EAST : Direction.WEST
                : dz > 0 ? Direction.SOUTH : Direction.NORTH;
        var step = new BlockPos(dx,0,dz);
        var byPos = new HashMap<BlockPos,Part>();
        for (var p : drawing.parts) {
            if (!(p.rule() instanceof ConduitModules)) throw new Refused(ModuleIssue.SPLICE,pin);
            byPos.put(p.offset(),p);
        }
        int contacts = 0;
        for (var p : drawing.parts) {
            var next = byPos.get(p.offset().relative(forward).subtract(step));
            if (next == null) continue;
            if (!tracks(p,next,forward)) throw new Refused(ModuleIssue.SPLICE,pin);
            var end = LoomDrawing.read(p.note()).parts();
            var start = LoomDrawing.read(next.note()).parts();
            int a = matches(end,start,forward);
            if (a < 0 || a != matches(start,end,forward.getOpposite()))
                throw new Refused(ModuleIssue.SPLICE,pin);
            contacts += a;
        }
        if (contacts == 0) throw new Refused(ModuleIssue.SPLICE,pin);
    }

    private static boolean tracks(Part p, Part q, Direction side) {
        boolean a = p.shape().getBlock() instanceof TransportBlock.Belt;
        boolean b = q.shape().getBlock() instanceof TransportBlock.Belt;
        if (a != b) return false;
        if (!a) return true;
        var along = TransportBlock.output(p.shape());
        return along.getAxis() == side.getAxis() && along == TransportBlock.output(q.shape());
    }

    private static int matches(List<LoomPart> end, List<LoomPart> start, Direction face) {
        int joined = 0;
        for (var p : end) {
            if (!p.open(face)) continue;
            int id = LoomLinks.mate(end,start,p,face);
            var q = Conduits.find(start,id);
            var back = face.getOpposite();
            if (q == null || LoomDrawing.pin(p,face) != LoomDrawing.pin(q,back)
                    || p.sends(face) != q.accepts(back) || p.accepts(face) != q.sends(back)
                    || !(p.sends(face) || p.accepts(face))) return -1;
            joined++;
        }
        return joined;
    }
}
