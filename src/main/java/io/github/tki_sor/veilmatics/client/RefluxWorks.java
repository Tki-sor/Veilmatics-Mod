package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.server.RefluxStillBlock;
import io.github.tki_sor.veilmatics.simulation.Reflux;

/// The vane makes one turn per half bucket actually returned. The two
/// recessed windows share the same sump, not the clean water in the pipe.
final class RefluxWorks {
    private RefluxWorks() {}

    static RunLight pilot(RefluxStillBlock.Phase phase) {
        return switch (phase) {
            case FLOW -> RunLight.WORK;
            case FULL, OUTLET, RANGE -> RunLight.BLOCKED;
            case IDLE -> RunLight.IDLE;
            default -> RunLight.OFF;
        };
    }

    static void draw(PoseStack.Pose frame, VertexConsumer out, HydroKinetics.State s) {
        var eye = s.eye;
        int light = s.lightCoords;
        // The inner rim is eight pixels wide. One short offset vane end
        // breaks half-turn symmetry even at a full pump stroke per sample.
        if (eye.y() > 4.5) {
            var rotor = frame.copy();
            rotor.rotateDegrees(Axis.YP, 360 * s.turns);
            double a = 2 * Math.PI * s.turns;
            double c = Math.cos(a), d = Math.sin(a);
            var view = new SolidView(c * eye.x() - d * eye.z(), eye.y(), d * eye.x() + c * eye.z());
            LiquidMesh.solid(view, rotor, out, light, -3.68f, 4.91f, -.51f, 3.68f, 5.72f, .51f,
                    0xff88a9af, 0xff426371, 0xff1c363d);
            if (!s.far) {
                LiquidMesh.solid(view, rotor, out, light, -3.68f, 4.71f, -1.31f, -2.52f, 5.91f, -.51f,
                        0xffd69d65, 0xff915531, 0xff472a1e);
                LiquidMesh.solid(view, rotor, out, light, 2.52f, 4.71f, .51f, 3.68f, 5.91f, 1.31f,
                        0xff617f8d, 0xff344f5b, 0xff192e37);
            }
            LiquidMesh.solid(view, rotor, out, light, -3.57f, 5.72f, -.45f, -2.11f, 5.90f, .45f, s.waterLens);
        }
        LiquidMesh.solid(eye, frame, out, light, -2.03f, 6.50f, -5.88f, 2.03f, 6.72f, -4.93f, s.waterLens);
        if (s.far || s.releaseMb <= 0 || eye.z() >= -7) return;
        float fill = -3.18f + 4.65f * s.releaseMb / Reflux.HOLD_MB;
        for (int side = -1; side <= 1; side += 2) {
            float x = 5.75f * side;
            LiquidMesh.solid(eye, frame, out, light, x-.49f, -3.21f, -7.26f, x+.49f, fill, -7.19f,
                    0xffd4c09c, 0xff8e7357, 0xff473a2e);
        }
    }
}
