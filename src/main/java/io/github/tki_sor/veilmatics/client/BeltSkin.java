package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.sprite.SpriteId;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/// Pre-cut rubber and bearing apertures for one oriented, connected bed.
/// The world mesh is entirely stationary. This thin overlay is never
/// submitted for an empty belt or for a parcel parked at the outfeed.
final class BeltSkin {
    private final BakedQuad[] faces;
    private final float[] coordinates;
    private final SpriteId slats, wheel;

    final boolean lift;
    private final BeltSkin @Nullable [] inlets;

    /// A junction has independent drive aprons. Only the accepted inlet
    /// and the common outfeed move. Crop their single overlay at bake time;
    /// a waiting neighbor keeps its static tread and bearing.
    static BeltSkin bake(List<BakedQuad> sheets, SpriteId slats, SpriteId wheel, boolean lift,
                         Direction right, int mask) {
        if (lift || Integer.bitCount(mask) < 2) return new BeltSkin(sheets, slats, wheel, lift, null);
        var inlets = new BeltSkin[Direction.values().length];
        if ((mask & 1) != 0) inlets[right.getOpposite().ordinal()] =
                new BeltSkin(apron(sheets, right, mask, 1), slats, wheel, false, null);
        if ((mask & 2) != 0) inlets[right.ordinal()] =
                new BeltSkin(apron(sheets, right, mask, 2), slats, wheel, false, null);
        return new BeltSkin(apron(sheets, right, mask, 4), slats, wheel, false, inlets);
    }

    BeltSkin from(Direction entry) {
        if (inlets == null) return this;
        var lane = inlets[entry.ordinal()];
        return lane == null ? this : lane;
    }

    /// On the 16-pixel die the outer four columns are side drives; the
    /// last four rows are the tail. Keep corners of the original atlas UV.
    private static List<BakedQuad> apron(List<BakedQuad> sheets, Direction right, int mask, int inlet) {
        var result = new ArrayList<BakedQuad>(sheets.size());
        for (var q : sheets) {
            if (q.direction() != Direction.UP) {
                int side = q.direction() == right ? 2 : 1;
                if ((mask & side) == 0 || inlet == side) result.add(q);
                continue;
            }
            var p = new Vector3f[4];
            var uv = new long[4];
            for (int i = 0; i < 4; i++) {
                var corner = q.position(i);
                float x = corner.x() - .5F, z = corner.z() - .5F;
                int dx = right.getStepX(), dz = right.getStepZ();
                boolean left = x * dx + z * dz < 0;
                float u = inlet == (left ? 1 : 2) ? 0 : .25F;
                float v = inlet != 4 && z * dx - x * dz > 0 ? .25F : 0;
                float shift = left ? u : -u;
                p[i] = new Vector3f(corner).add(shift * dx + v * dz, 0, shift * dz - v * dx);
                long a = q.packedUV(i), b = q.packedUV(i ^ 2);
                float s = UVPair.unpackU(a), t = UVPair.unpackV(a);
                uv[i] = UVPair.pack(s + (UVPair.unpackU(b) - s) * u, t + (UVPair.unpackV(b) - t) * v);
            }
            result.add(new BakedQuad(p[0], p[1], p[2], p[3], uv[0], uv[1], uv[2], uv[3],
                    q.direction(), q.materialInfo()));
        }
        return result;
    }

    private BeltSkin(List<BakedQuad> sheets, SpriteId slats, SpriteId wheel, boolean lift,
                     BeltSkin @Nullable [] inlets) {
        this.inlets = inlets;
        this.lift = lift;
        this.slats = slats;
        this.wheel = wheel;
        faces = sheets.toArray(BakedQuad[]::new);
        // Reuse the bed vertices and UVs, including handedness and sheared
        // sides. Store normalized coordinates so a replacement pack can move
        // the two films anywhere on the sheet.
        coordinates = new float[8 * faces.length];
        for (int i=0; i<faces.length; i++) {
            var face = faces[i];
            var base = face.materialInfo().sprite();
            for (int k=0; k<4; k++) {
                long uv = face.packedUV(k);
                coordinates[8*i+2*k] = (UVPair.unpackU(uv) - base.getU0()) / (base.getU1() - base.getU0());
                coordinates[8*i+2*k+1] = (UVPair.unpackV(uv) - base.getV0()) / (base.getV1() - base.getV0());
            }
        }
    }

    static @Nullable BeltSkin moving(BlockGetter world, BlockPos pos, BlockState state) {
        var model = Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(state);
        return model instanceof ConnectedBeltModel belt ? belt.moving(world, pos, state) : null;
    }

    void roll(PoseStack poses, SubmitNodeCollector collector, int light, boolean near) {
        if (faces.length == 0) return;
        // Resolve only the moving surfaces through the live atlas. Renderers
        // with visible-sprite tracking must be able to see these animations.
        var atlas = Minecraft.getInstance().getAtlasManager();
        var top = atlas.get(slats);
        var rims = near ? atlas.get(wheel) : null;
        collector.submitCustomGeometry(poses, RenderTypes.entityCutoutCull(top.atlasLocation()), (pose, out) -> {
            for (int k=0; k<faces.length; k++) {
                var face = faces[k];
                var normal = face.direction();
                var skin = normal == Direction.UP ? top : rims;
                if (skin == null) continue;
                int dx = normal.getStepX(), dy = normal.getStepY(), dz = normal.getStepZ();
                // A small offset along the original face normal keeps the
                // precise sheared lip at both ends without any coplanar seam.
                float inset = near ? .0014F : .0026F;
                for (int i = 0; i < 4; i++) {
                    var p = face.position(i);
                    int offset = k * 8 + i * 2;
                    out.addVertex(pose, p.x()+dx*inset, p.y()+dy*inset, p.z()+dz*inset)
                            .setColor(0xffffffff).setUv(skin.getU(coordinates[offset]), skin.getV(coordinates[offset + 1]))
                            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                            .setNormal(pose, dx, dy, dz);
                }
            }
        });
    }
}
