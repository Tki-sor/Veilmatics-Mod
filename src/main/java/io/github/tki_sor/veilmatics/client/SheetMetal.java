package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.platform.Transparency;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.client.event.ModelEvent;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/// Small press for the rainworks' static sheet metal. All positions are in
/// block pixels. The press lives only during atlas baking, not chunk drawing.
final class SheetMetal {
    static final int BLACK = 0, INK = 1, NAVY = 2, SLATE = 3,
            STEEL = 4, ZINC = 5, GREY = 6, EDGE = 7,
            OXIDE = 8, BRONZE = 9, COPPER = 10, BRASS = 11,
            DEEP = 12, JADE = 13, FROST = 14, WHITE = 15;

    record Part(List<BakedQuad> faces, Material.Baked particleMaterial, int materialFlags)
            implements BlockStateModelPart {
        @Override public boolean useAmbientOcclusion() { return false; }
        @Override public List<BakedQuad> getQuads(@Nullable Direction side) {
            return side == null ? faces : List.of();
        }
    }

    record Ink(Material.Baked atlas, BakedQuad.MaterialInfo material) {
        static @Nullable Ink find(ModelEvent.ModifyBakingResult event, String path, Transparency alpha) {
            var sprite = event.getBlockAtlasPreparations().getSprite(
                    Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "block/" + path));
            if (sprite == null) return null;
            var atlas = new Material.Baked(sprite, false);
            return new Ink(atlas, BakedQuad.MaterialInfo.of(atlas, alpha, -1, null, 0, false));
        }

        long uv(float x, float y) {
            return UVPair.pack(atlas.sprite().getU(x / 16), atlas.sprite().getV(y / 16));
        }
    }

    private final List<BakedQuad> faces = new ArrayList<>();
    private final Ink palette, sheet;
    private int turn;

    SheetMetal(Ink palette, Ink sheet) {
        this.palette = palette;
        this.sheet = sheet;
    }

    Part press(int orientation, Consumer<SheetMetal> draw) {
        turn = orientation;
        faces.clear();
        draw.accept(this);
        int flags = 0;
        for (var face : faces) flags |= face.materialInfo().flags();
        return new Part(List.copyOf(faces), sheet.atlas, flags);
    }

    Vector3f at(float x, float y, float z) {
        return (switch (turn & 3) {
            case 0 -> new Vector3f(x, y, z);
            case 1 -> new Vector3f(16 - z, y, x);
            case 2 -> new Vector3f(16 - x, y, 16 - z);
            default -> new Vector3f(z, y, 16 - x);
        }).mul(.0625f);
    }

    void quad(Ink ink, Vector3f a, Vector3f b, Vector3f c, Vector3f d,
              long ab, long bc, long cd, long da) {
        var normal = new Vector3f(b).sub(d).cross(new Vector3f(c).sub(a));
        var side = Direction.getApproximateNearest(normal.x, normal.y, normal.z);
        faces.add(new BakedQuad(a, b, c, d, ab, bc, cd, da, side, ink.material));
    }

    private long board(Vector3f pos) {
        // Shared world UVs across all four mitres. Inset just inside the atlas.
        return sheet.uv(.06f + 15.88f * pos.x(), .06f + 15.88f * pos.z());
    }

    void fold(Vector3f a, Vector3f b, Vector3f c, Vector3f d) {
        quad(sheet, a, b, c, d, board(a), board(b), board(c), board(d));
    }

    void enamel(int color, Vector3f a, Vector3f b, Vector3f c, Vector3f d) {
        float u = (color & 3) * 4 + 2, v = (color >> 2) * 4 + 2;
        quad(palette, a, b, c, d, palette.uv(u - .5f, v - .5f), palette.uv(u - .5f, v + .5f),
                palette.uv(u + .5f, v + .5f), palette.uv(u + .5f, v - .5f));
    }

    void face(int color, float y, float x0, float z0, float x1, float z1) {
        enamel(color, at(x0,y,z0), at(x0,y,z1), at(x1,y,z1), at(x1,y,z0));
    }

    /// The front is to the left as the seam is followed on a plan.
    void side(int color, float lo, float hi, float x0, float z0, float x1, float z1) {
        enamel(color, at(x0,lo,z0), at(x0,hi,z0), at(x1,hi,z1), at(x1,lo,z1));
    }

    void frame(int color, float lo, float hi, float x0, float z0, float x1, float z1) {
        side(color, lo,hi, x0,z0, x1,z0);
        side(color, lo,hi, x1,z0, x1,z1);
        side(color, lo,hi, x1,z1, x0,z1);
        side(color, lo,hi, x0,z1, x0,z0);
    }

    void raised(int color, int lid, float lo, float hi, float x0, float z0, float x1, float z1) {
        frame(color, lo,hi, x0,z0, x1,z1);
        face(lid, hi, x0,z0, x1,z1);
    }
}
