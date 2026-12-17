package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.KineticSkin.box;
import static io.github.tki_sor.veilmatics.client.KineticSkin.cut;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.TransferTrayEntity;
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

    /// Both decks end four pixels above the local origin. The thickest
    /// stock still passes under the gantry.
    static float seat(int pile) { return 4.18F + (pile - 1) * .34F; }

    static void pockets(PoseStack.Pose m, VertexConsumer out, int light, SolidView eye,
                        int heights, int hints, int issue, boolean near) {
        for (int i = 0; i < TransferTrayEntity.SLOTS; i++) {
            int pile = (heights >> (2 * i)) & 3;
            float x = (i % 3 - 1) * 4, z = (i / 3 - 1) * 4;
            if (pile == 0) {
                if (near && eye.y() > 4 && (hints & (1 << i)) != 0)
                    LiquidMesh.cap(m, out, light, x - 1, 4.035F, z + 1.13F, x + 1, z + 1.62F,
                            issue == i ? 0xFFC49B67 : 0xFF61777D);
                continue;
            }
            float h = seat(pile) - .02F;
            if (near || eye.y() <= h) {
                LiquidMesh.solid(eye, m, out, light, x - 1.76F, 3.91F, z - 1.76F, x + 1.76F, h, z + 1.76F,
                        0xFF364C5B, 0xFF254052, 0xFF132A37);
            } else {
                LiquidMesh.cap(m, out, light, x - 1.76F, h, z - 1.76F, x + 1.76F, z + 1.76F, 0xFF546C74);
            }
            int lip = issue == i ? 0xFFE2A562 : pile == 3 ? 0xFFC49B67 : 0xFF64878A;
            if (near || issue == i || pile == 3)
                LiquidMesh.solid(eye, m, out, light, x - 1.69F, h - .4F, z + 1.60F, x + 1.69F, h + .05F, z + 1.80F,
                        lip, lip, 0xFF182C36);
        }
    }

    static void quota(PoseStack.Pose m, VertexConsumer out, int light, SolidView eye, float fraction) {
        LiquidMesh.solid(eye, m, out, light, -4.92F, 1.13F, 7.96F, 4.92F, 2F, 8.03F,
                0xFF3C505C, 0xFF162431, 0xFF12202D);
        if (fraction <= 0) return;
        var lens = (fraction >= 1 ? RunLight.FULL : RunLight.IDLE).still();
        LiquidMesh.solid(eye, m, out, lens.light(light), -4.72F, 1.31F, 8.02F, -4.72F + 9.44F * fraction, 1.84F, 8.09F,
                lens.top(), lens.side(), lens.shade());
    }

    /// A paid pickup owns these pieces until the locator hands them off.
    /// The plungers return empty; the parts stay on the bed if power fails.
    static float stockLift(float age) {
        float t = Math.clamp((age - 1F) / 3.5F, 0F, 1F);
        return 4.4F * (1 - t * t * (3 - 2 * t));
    }

    static void comb(PoseStack.Pose m, VertexConsumer out, int light, SolidView eye,
                     float age, int heights, boolean near) {
        float lift = stockLift(age < 5 ? age : 9.5F - age);
        float reach = Math.clamp(Math.min(age, 10 - age) / 1.4F, 0F, 1F);
        float tip = -4 + 8 * reach;
        float contact = 5.36F + lift;
        float rail = contact + 1.52F;
        for (int side = -1; side <= 1; side += 2) {
            float edge = side * 5.62F;
            box(m, out, light, eye, edge - .29F, rail, -4.48F, edge + .29F, rail + .49F, tip + .48F, STEEL, NAVY);
            for (int end = -1; end <= 1; end += 2) {
                float z = end < 0 ? -4 : tip;
                box(m, out, light, eye, edge - .22F, rail + .45F, z - .35F,
                        edge + .22F, 12.52F, z + .35F, BRASS, STEEL);
            }
        }
        for (int row = 0; row < 3; ++row) {
            int fingers = (heights >> (row * 6)) & 63;
            if (fingers == 0) continue;
            float z = -4 + row * 4 * reach;
            box(m, out, light, eye, -5.46F, rail + .09F, z - .22F, 5.46F, rail + .42F, z + .22F, BRASS, NAVY);
            if (near) for (int i = 0; i < 3; ++i) {
                if ((fingers & (3 << (i * 2))) == 0) continue;
                float x = (i - 1) * 4;
                box(m, out, light, eye, x - .24F, contact + .25F, z - .24F, x + .24F, rail + .33F, z + .24F,
                        PIN, STEEL);
                box(m, out, light, eye, x - .7F, contact, z - .57F, x + .7F, contact + .38F, z + .57F, BRASS, NAVY);
            }
        }
    }

    static void jaws(PoseStack.Pose m, VertexConsumer out, int light, SolidView eye,
                     float gap, boolean near, RunLight.Lens drive) {
        for (int side = -1; side <= 1; side += 2) {
            float x = side * gap;
            box(m, out, light, eye, x - .63F, 3.91F, -5.83F, x + .63F, 4.97F, 5.83F, BRASS, NAVY);
            if (near) for (int i = -1; i <= 1; ++i) {
                float z = i * 4;
                box(m, out, light, eye, x - .76F, 4.93F, z - .98F, x + .76F, 5.59F, z + .98F, BRASS, BRASS);
                box(m, out, light, eye, x - .31F, 5.57F, z - .32F, x + .31F, 5.74F, z + .32F, PIN, STEEL);
            }
        }
        LiquidMesh.solid(eye, m, out, drive.light(light), -2.14F, 3.98F, 6.73F, 2.14F, 4.18F, 7.38F,
                drive.top(), drive.side(), drive.shade());
    }

    /// A narrow brass discharge shoe, visible from the normal building
    /// camera. A raised stop means the route is physically blocked. The
    /// two side shoes sit beyond (not inside) the travelling bearings.
    static void lip(PoseStack.Pose m, VertexConsumer out, int light, SolidView eye,
                    FittingMotion.Lip lip, boolean near, boolean blocked, float open, RunLight.Lens lens) {
        float x = lip.x(), y = lip.y(), z = lip.z();
        int dx = lip.dx(), dy = lip.dy(), dz = lip.dz();
        box(m, out, light, eye, x - 1.27F, 3.97F, z - 1.27F, x + 1.27F, y, z + 1.27F, STEEL, NAVY);
        if (!near) {
            LiquidMesh.solid(eye, m, out, lens.light(light), x - .97F, y, z - .97F,
                    x + .97F, y + (blocked ? 1.03F : .14F), z + .97F, lens.top(), lens.side(), lens.shade());
            return;
        }
        if (dy != 0) {
            // Raised lift or sunken chute. Two copper runners point up/down.
            for (int i = -1; i <= 1; i += 2) {
                float pin = x + i * 1.45F;
                box(m, out, light, eye, pin - .18F, 3.98F, z - 1.07F, pin + .18F,
                        y + .53F, z + 1.07F, BRASS, STEEL);
            }
            dz = 1;
        }
        float a = x + dx * 1.17F, b = z + dz * 1.17F;
        float w = dx == 0 ? 1.12F : .18F, h = dz == 0 ? 1.12F : .18F;
        float stop = y + (blocked ? 1.22F : .14F - .32F * open);
        box(m, out, light, eye, a - w, y - .33F, b - h, a + w, stop, b + h, BRASS, BRASS);
        LiquidMesh.solid(eye, m, out, lens.light(light), a - w, stop, b - h, a + w, stop + .14F, b + h,
                lens.top(), lens.side(), lens.shade());
    }

    static void gantry(PoseStack.Pose m, VertexConsumer out, int light, SolidView eye,
                       FittingMotion.Pose head, boolean near, RunLight.Lens drive, float surface) {
        float x = head.x(), z = head.z();
        // The thin parallel ways leave the middle pocket visible from above.
        for (int side = -1; side <= 1; side += 2) {
            float runner = side * 7.07F;
            box(m, out, light, eye, runner - .81F, 3.98F, z - 1.32F, runner + .81F, 7.52F, z + 1.32F, BRASS, NAVY);
            box(m, out, light, eye, runner - .84F, 7.48F, z - 1.24F, runner + .84F, 8.15F, z + 1.24F, BRASS, BRASS);
            float rail = z + side * .71F;
            box(m, out, light, eye, -6.41F, 6.75F, rail - .24F, 6.41F, 7.33F, rail + .24F, STEEL, STEEL);
            LiquidMesh.solid(eye, m, out, drive.light(light), runner - .49F, 8.12F, z - .71F,
                    runner + .49F, 8.25F, z + .71F, drive.top(), drive.side(), drive.shade());
            if (near) {
                box(m, out, light, eye, x + side * 1.13F - .19F, 7.12F, z - 1.09F,
                        x + side * 1.13F + .19F, 7.88F, z + 1.09F, BRASS, BRASS);
            }
        }
        if (!near) {
            box(m, out, light, eye, x - 1.17F, 6.81F, z - 1.12F, x + 1.17F, 8.48F, z + 1.12F, ENAMEL, NAVY);
            return;
        }
        box(m, out, light, eye, x - 1.17F, 6.78F, z - 1.03F, x + 1.17F, 7.83F, z + 1.03F, NAVY, NAVY);
        float tip = 6.74F + (surface - 6.74F) * head.depth();
        JointMetal.cut(m, out, light, eye, false, x, 8.01F, z, 1.08F, .38F, RING, BRASS);
        JointMetal.cut(m, out, light, eye, false, x, 8.65F - .37F * head.depth(), z, .7F, .28F, PIN, STEEL);
        box(m, out, light, eye, x - .33F, tip + .16F, z - .31F,
                x + .33F, 6.92F, z + .31F, STEEL, STEEL);
        box(m, out, light, eye, x - .52F, tip, z - .52F,
                x + .52F, tip + .33F, z + .52F, BRASS, BRASS);
    }
}
