package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.simulation.FlywheelRule;
import net.minecraft.resources.Identifier;

import static io.github.tki_sor.veilmatics.client.KineticSkin.box;
import static io.github.tki_sor.veilmatics.client.KineticSkin.cut;

/// An open four-spoke wheel. A single white index passes the housing notch.
/// Centrifugal shoes spread from the hub as the server clutch fills.
final class FlywheelWorks {
    static final Identifier SHEET = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,
            "textures/block/flywheel_rim.png");
    private static final KineticSkin BRONZE = cut(0, 0, 9, 4);
    private static final KineticSkin TURN = cut(9, 0, 13, 4);
    private static final KineticSkin EDGE = cut(0, 4, 8, 7);
    private static final KineticSkin SHOE = cut(9, 4, 16, 7);
    private static final KineticSkin BEARING = cut(0, 7, 6, 11);
    private static final KineticSkin COOL = cut(7, 7, 13, 11);
    private static final KineticSkin LIVE = cut(13, 11, 16, 14);
    private static final KineticSkin INDEX = cut(0, 11, 8, 15);
    private static final KineticSkin STEM = cut(8, 11, 13, 15);
    private static final KineticSkin BOLT = cut(13, 7, 16, 11);

    private FlywheelWorks() {}

    static void draw(PoseStack.Pose pose, VertexConsumer sink, HydroKinetics.State s) {
        int light = s.lightCoords;
        if (!s.far) {
            // The paired trip dogs creep towards the drive socket. A light
            // final detent is visible even end-on with the motor in front.
            float z = 5.25f - s.lamp * 1.75f;
            var shoe = s.lamp == FlywheelRule.READY ? LIVE : s.lamp == 0 ? BOLT : COOL;
            box(pose, sink, light, s.eye, -7.5f, -.5f, z - .75f, -6.5f, 1.5f, z + .75f, shoe, shoe);
            box(pose, sink, light, s.eye, 6.5f, -.5f, z - .75f, 7.5f, 1.5f, z + .75f, shoe, shoe);
        }
        double angle = s.turns * Math.TAU;
        double sin = Math.sin(angle), cos = Math.cos(angle);
        var eye = new SolidView(s.eye.x() * cos - s.eye.z() * sin, s.eye.y(), s.eye.x() * sin + s.eye.z() * cos);
        pose = pose.copy();
        pose.rotateDegrees(Axis.YP, 360 * s.turns);
        box(pose, sink, light, eye, -1.75f, 1.25f, -1.75f, 1.75f, 4.75f, 1.75f, BEARING, STEM);
        var lens = (s.live ? RunLight.WORK : s.lamp > 0 ? RunLight.IDLE : RunLight.OFF).still();
        var signal = s.live || s.lamp == FlywheelRule.READY ? LIVE : s.lamp == 0 ? BOLT : COOL;
        box(pose, sink, lens.light(light), eye, -1.25f, 4.75f, -1.25f, 1.25f, 5.625f, 1.25f, signal, BEARING);
        float slide = 2 + s.lamp * (1.5f / FlywheelRule.READY);
        var arm = pose;
        for (int side = 0; side < 4; side++) {
            if (side != 0) {
                arm.rotateDegrees(Axis.YP, 90);
                eye = new SolidView(-eye.z(), eye.y(), eye.x());
            }
            var rim = side == 0 ? INDEX : BRONZE;
            box(arm, sink, light, eye, -2.5f, 2.25f, 5, 2.5f, 4.5f, 7, rim, EDGE);
            if (s.far) {
                box(arm, sink, light, eye, 2.5f, 2.25f, 2.5f, 5.5f, 4.5f, 5.5f, TURN, EDGE);
            } else {
                box(arm, sink, light, eye, 2.5f, 2.25f, 4, 4, 4.5f, 6.25f, TURN, EDGE);
                box(arm, sink, light, eye, 4, 2.25f, 4, 5.25f, 4.5f, 5.25f, TURN, EDGE);
                box(arm, sink, light, eye, 4, 2.25f, 2.5f, 6.25f, 4.5f, 4, TURN, EDGE);
            }
            box(arm, sink, light, eye, -.875f, 2.5f, 1.75f, .875f, 3.75f, 5, STEM, BEARING);
            if (!s.far) {
                box(arm, sink, light, eye, -1.375f, 3.75f, slide, 1.375f, 4.75f, slide + 1.375f,
                        s.lamp == FlywheelRule.READY ? LIVE : SHOE, EDGE);
            }
            if (s.close) box(arm, sink, light, eye, 3.625f, 4.5f, 4.25f, 4.375f, 4.75f, 5, BOLT, EDGE);
        }
    }
}
