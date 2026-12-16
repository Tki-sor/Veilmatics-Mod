package io.github.tki_sor.veilmatics.client;

import java.util.List;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.Direction;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/// Clip only the unused corner of a single-inlet casting. Keep the full
/// 16-pixel seams at both ends and the complete curve on the rolling sheet.
record BeltElbow(Direction outside, Direction rear) {
    private static final float CUT = 6F / 16F;

    void append(BakedQuad face, List<BakedQuad> faces) {
        for (int i = 0; i < 4; i++) {
            if (corner(face.position(i))) {
                if (face.direction().getAxis().isVertical()) lid(face, i, faces);
                else skirt(face, faces);
                return;
            }
        }
        faces.add(face);
    }

    private boolean corner(Vector3fc p) {
        return (p.x() - .5F) * (outside.getStepX() + rear.getStepX())
                + (p.z() - .5F) * (outside.getStepZ() + rear.getStepZ()) > .999F;
    }

    /// Split the pentagon from its opposite corner to the middle of the
    /// mitre. Both halves share one UV seam, even on mirrored belts.
    private void lid(BakedQuad q, int i, List<BakedQuad> faces) {
        var a = vertex(q, i);
        var b = vertex(q, (i + 1) & 3);
        var c = vertex(q, (i + 2) & 3);
        var d = vertex(q, (i + 3) & 3);
        var first = a.to(b, CUT);
        var last = a.to(d, CUT);
        var mid = first.to(last, .5F);
        faces.add(quad(q, first, b, c, mid));
        faces.add(quad(q, mid, c, d, last));
    }

    /// Fold the scrap of the outer rail around the back of the casting.
    /// Its six plain columns end just short of the bearing on the rail.
    private void skirt(BakedQuad q, List<BakedQuad> faces) {
        var edge = new Vertex[4];
        var bevel = q.direction() == outside ? new Vertex[4] : null;
        for (int i = 0; i < 4; i++) {
            int other = (i + 1) & 3;
            if (q.position(other).y() != q.position(i).y()) other = (i + 3) & 3;
            boolean far = corner(q.position(i));
            var end = vertex(q, far ? i : other);
            var start = vertex(q, far ? other : i);
            var trim = end.to(start, CUT);
            edge[i] = far ? trim : start;
            if (bevel != null) {
                bevel[i] = far ? new Vertex(new Vector3f(end.pos).add(
                        -CUT * outside.getStepX(), 0, -CUT * outside.getStepZ()), end.uv) : trim;
            }
        }
        faces.add(quad(q, edge[0], edge[1], edge[2], edge[3]));
        if (bevel != null) faces.add(quad(q, bevel[0], bevel[1], bevel[2], bevel[3]));
    }

    private static Vertex vertex(BakedQuad face, int i) {
        return new Vertex(face.position(i), face.packedUV(i));
    }

    private static BakedQuad quad(BakedQuad q, Vertex a, Vertex b, Vertex c, Vertex d) {
        return new BakedQuad(a.pos, b.pos, c.pos, d.pos, a.uv, b.uv, c.uv, d.uv, q.direction(), q.materialInfo());
    }

    private record Vertex(Vector3fc pos, long uv) {
        Vertex to(Vertex other, float t) {
            float u = UVPair.unpackU(uv), v = UVPair.unpackV(uv);
            return new Vertex(new Vector3f(pos).lerp(other.pos, t), UVPair.pack(
                    u + t * (UVPair.unpackU(other.uv) - u), v + t * (UVPair.unpackV(other.uv) - v)));
        }
    }
}
