package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.resources.Identifier;

import static io.github.tki_sor.veilmatics.client.KineticSkin.box;
import static io.github.tki_sor.veilmatics.client.KineticSkin.cut;

/// Ceramic tips ride on two independent copper leaves. A paid feed drops
/// its leaf onto the front shoe. The selector and lock are baked into the base.
final class ContactWorks {
    static final Identifier SHEET = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,
            "textures/block/yoke_blades.png");
    static final float RISE = 2.75f;
    static final float AXLE = 3.25f;
    private static final KineticSkin STRIP = cut(0, 0, 4, 8);
    private static final KineticSkin EDGE = cut(4, 0, 12, 3);
    private static final KineticSkin PIN = cut(12, 0, 16, 3);
    private static final KineticSkin FIRST = cut(4, 3, 10, 8);
    private static final KineticSkin SECOND = cut(10, 3, 16, 8);
    private static final KineticSkin OPEN = cut(0, 8, 6, 12);
    private static final KineticSkin SEALED = cut(6, 8, 12, 12);
    private static final KineticSkin CAP = cut(12, 8, 16, 12);
    private static final KineticSkin DARK = cut(5, 12, 10, 16);

    private ContactWorks() {}

    static void draw(PoseStack.Pose pose, VertexConsumer sink, HydroKinetics.State s) {
        var eye = new SolidView(s.eye.x(), s.eye.y() - RISE, s.eye.z() - AXLE);
        if (s.contactA == s.contactB) {
            swing(pose, sink, s, eye, s.contactA, 3);
        } else {
            swing(pose, sink, s, eye, s.contactA, 1);
            swing(pose, sink, s, eye, s.contactB, 2);
        }
    }

    private static void swing(PoseStack.Pose pose, VertexConsumer sink, HydroKinetics.State s,
                              SolidView eye, float closed, int lanes) {
        float degrees = 28 * (1 - closed);
        if (degrees > 0) {
            double angle = Math.toRadians(degrees);
            double cos = Math.cos(angle), sin = Math.sin(angle);
            eye = new SolidView(eye.x(), eye.y() * cos + eye.z() * sin, eye.z() * cos - eye.y() * sin);
            pose = pose.copy();
            pose.rotateDegrees(Axis.XP, degrees);
        }
        if ((lanes & 1) != 0) contact(pose, sink, s, eye, -3.375f, closed, FIRST);
        if ((lanes & 2) != 0) contact(pose, sink, s, eye, 3.375f, closed, SECOND);
    }

    private static void contact(PoseStack.Pose pose, VertexConsumer sink, HydroKinetics.State s,
                                SolidView eye, float x, float closed, KineticSkin label) {
        int light = s.lightCoords;
        box(pose, sink, light, eye, x - 1, -.5f, -6, x + 1, .5f, .375f, STRIP, EDGE);
        boolean conducting = closed >= .95f && (s.lamp & (x < 0 ? 1 : 2)) != 0;
        var lens = (conducting ? RunLight.WORK : RunLight.OFF).still();
        box(pose, sink, lens.light(light), eye, x - 1.5f, -.875f, -8, x + 1.5f, 1, -5.625f,
                conducting ? SEALED : OPEN, CAP);
        if (s.far) return;
        box(pose, sink, light, eye, x - 1.25f, .5f, -4.625f, x + 1.25f, 1.125f, -2.5f, label, DARK);
        if (s.close) box(pose, sink, light, eye, x - .625f, .5f, -1.625f, x + .625f, .875f, -.5f, PIN, EDGE);
    }
}
