package io.github.tki_sor.veilmatics.client;

import java.util.List;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.Direction;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/// Cut the same aperture out of both skins of a belt above a lift. The four
/// strips retain their original UVs and windings, including on an uphill bed.
/// The liner, unlike the moving slats, belongs to the stationary shaft.
record LiftCrown(TextureAtlasSprite steel, Direction right) {
    private static final float EDGE = 3F / 16;
    private static final float BORE = 3.5F / 16;

    void cut(BakedQuad q, List<BakedQuad> faces) {
        float end = q.direction() == Direction.UP ? EDGE : BORE;
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) & 3;
            faces.add(new BakedQuad(q.position(i), q.position(j), inset(q, j, end), inset(q, i, end),
                    q.packedUV(i), q.packedUV(j), crop(q, j, end), crop(q, i, end), q.direction(), q.materialInfo()));
        }
    }

    void lip(BakedQuad q, List<BakedQuad> faces) {
        var material = steel(q);
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) & 3;
            boolean guide = right.getAxis() == Direction.Axis.X
                    ? q.position(i).x() == q.position(j).x() : q.position(i).z() == q.position(j).z();
            float band = guide ? 4 : 0;
            faces.add(new BakedQuad(inset(q, i, EDGE), inset(q, j, EDGE), inset(q, j, BORE), inset(q, i, BORE),
                    uv(band + 3.9F, 3), uv(band + 1.15F, 3), uv(band + 1.15F, 4), uv(band + 3.9F, 4),
                    Direction.UP, material));
        }
    }

    /// Move the outward-facing skin to the opposite inside wall. Reflect on
    /// the fixed axis only so the normal and vertex winding stay unchanged.
    BakedQuad wall(BakedQuad q) {
        boolean x = q.direction().getAxis() == Direction.Axis.X;
        float offset = q.direction().getAxis() == right.getAxis() ? 8 : 0;
        return new BakedQuad(inner(q.position0(), x), inner(q.position1(), x),
                inner(q.position2(), x), inner(q.position3(), x),
                channel(q.position0(), x, offset), channel(q.position1(), x, offset),
                channel(q.position2(), x, offset), channel(q.position3(), x, offset),
                q.direction(), steel(q));
    }

    private BakedQuad.MaterialInfo steel(BakedQuad face) {
        var m = face.materialInfo();
        return new BakedQuad.MaterialInfo(steel, m.layer(), m.itemRenderType(), m.itemGlintRenderType(),
                m.itemGlintSpecialRenderType(), m.tintIndex(), m.shadeDirectionOverride(), m.lightEmission(), m.ambientOcclusion());
    }

    private long channel(Vector3fc p, boolean x, float band) {
        return uv(band + .02F + (x ? p.z() : p.x()) * 3.96F, 7.02F - p.y() * 16);
    }

    private long uv(float u, float v) {
        return UVPair.pack(steel.getU(u / 16), steel.getV(v / 16));
    }

    private static Vector3fc inner(Vector3fc p, boolean x) {
        float width = 1 - 2 * BORE;
        return new Vector3f(.5F + (p.x() - .5F) * (x ? -width : width), p.y(),
                .5F + (p.z() - .5F) * (x ? width : -width));
    }

    private static Vector3fc inset(BakedQuad q, int i, float t) {
        return new Vector3f(q.position(i)).lerp(q.position(i ^ 2), t);
    }

    private static long crop(BakedQuad q, int i, float t) {
        long a = q.packedUV(i), b = q.packedUV(i ^ 2);
        float u = UVPair.unpackU(a), v = UVPair.unpackV(a);
        return UVPair.pack(u + (UVPair.unpackU(b) - u) * t, v + (UVPair.unpackV(b) - v) * t);
    }
}
