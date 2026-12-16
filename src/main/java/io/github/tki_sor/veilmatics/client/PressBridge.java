package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.KineticSkin.box;
import static io.github.tki_sor.veilmatics.client.KineticSkin.cut;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.simulation.FittingMotion;
import net.minecraft.resources.Identifier;

/// The die and feeder share the picker arm's bearings, finishes and scale.
/// One material per pass, with the fine guides omitted at workshop distance.
final class PressBridge {
    static final Identifier ATLAS = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "textures/block/picker_joint.png");
    private static final KineticSkin PIN = cut(0, 0, 8, 8), RING = cut(8, 0, 16, 8);
    private static final KineticSkin NAVY = cut(0, 8, 8, 12), STEEL = cut(0, 12, 8, 16);
    private static final KineticSkin ENAMEL = cut(8, 8, 16, 11), BRASS = cut(8, 12, 16, 15);
    private PressBridge() {}

    static void jaws(PoseStack.Pose m, VertexConsumer out, int light, SolidView eye,
                     float gap, boolean near, int tint) {
        for (int side = -1; side <= 1; side += 2) {
            float x = side * gap;
            box(m, out, light, eye, x - .63F, 3.91F, -5.83F, x + .63F, 4.97F, 5.83F, BRASS, NAVY);
            if (near) for (int i = -1; i <= 1; ++i) {
                float z = i * 4;
                box(m, out, light, eye, x - .76F, 4.93F, z - .98F, x + .76F, 5.59F, z + .98F, BRASS, BRASS);
                box(m, out, light, eye, x - .31F, 5.57F, z - .32F, x + .31F, 5.74F, z + .32F, PIN, STEEL);
            }
        }
        LiquidMesh.volume(m, out, light, -2.9F, 3.98F, 6.73F, 2.9F, 4.18F, 7.38F, tint, tint, 0xFF203040);
    }

    static void gantry(PoseStack.Pose m, VertexConsumer out, int light, SolidView eye,
                       FittingMotion.Pose head, boolean near, int tint) {
        float x = head.x(), z = head.z();
        // The thin parallel ways leave the middle pocket visible from above.
        for (int side = -1; side <= 1; side += 2) {
            float runner = side * 7.07F;
            box(m, out, light, eye, runner - .81F, 3.98F, z - 1.32F, runner + .81F, 7.52F, z + 1.32F, BRASS, NAVY);
            box(m, out, light, eye, runner - .84F, 7.48F, z - 1.24F, runner + .84F, 8.15F, z + 1.24F, BRASS, BRASS);
            float rail = z + side * .71F;
            box(m, out, light, eye, -6.41F, 6.75F, rail - .24F, 6.41F, 7.33F, rail + .24F, STEEL, STEEL);
            if (near) {
                LiquidMesh.volume(m, out, light, runner - .4F, 8.12F, z - .21F,
                        runner + .4F, 8.26F, z + .21F, tint, tint, 0xFF303F4F);
                box(m, out, light, eye, x + side * 1.13F - .19F, 7.12F, z - 1.09F,
                        x + side * 1.13F + .19F, 7.88F, z + 1.09F, BRASS, BRASS);
            }
        }
        if (!near) {
            box(m, out, light, eye, x - 1.17F, 6.81F, z - 1.12F, x + 1.17F, 8.48F, z + 1.12F, ENAMEL, NAVY);
            return;
        }
        box(m, out, light, eye, x - 1.17F, 6.78F, z - 1.03F, x + 1.17F, 7.83F, z + 1.03F, NAVY, NAVY);
        float sink = .72F * head.depth();
        JointMetal.cut(m, out, light, eye, false, x, 8.01F, z, 1.08F, .38F, RING, BRASS);
        JointMetal.cut(m, out, light, eye, false, x, 8.65F - sink * .52F, z, .7F, .28F, PIN, STEEL);
        box(m, out, light, eye, x - .33F, 6.14F - sink, z - .31F,
                x + .33F, 6.92F, z + .31F, STEEL, STEEL);
        box(m, out, light, eye, x - .52F, 5.98F - sink, z - .52F,
                x + .52F, 6.31F - sink, z + .52F, BRASS, BRASS);
    }
}
