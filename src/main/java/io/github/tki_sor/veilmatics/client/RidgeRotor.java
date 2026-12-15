package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

/// Three swept vanes with a single amber tip. From the ridge the same tip
/// doubles as a tachometer; close up the teeth on the spindle become visible.
final class RidgeRotor {
    private RidgeRotor() {}

    static void draw(PoseStack.Pose pose, VertexConsumer sink, HydroKinetics.State s) {
        int light = s.lightCoords;
        var blade = pose.copy();
        for (int i = 0; i < 3; i++) {
            boolean index = i == 0;
            int tip = index ? 0xfff9b463 : 0xff8ad0c4;
            int edge = index ? 0xffa95032 : 0xff348f8a;
            if (s.far) {
                LiquidMesh.volume(blade, sink, light, -1.18f, .9f, 4f, 1.16f, 7.25f, 6f,
                        index ? 0xffffd885 : 0xffdef0df, index ? tip : 0xff9dbdbc, edge);
            } else {
                // Dovetailed bronze shoe, folded leading edge and a stepped cream sail.
                LiquidMesh.volume(blade, sink, light, -.78f, 1f, 4.1f, .82f, 3.85f, 5.8f,
                        0xffffc475, 0xffbd6740, 0xff532f31);
                LiquidMesh.volume(blade, sink, light, -1.28f, 2.84f, 4.22f, .88f, 6.1f, 5.64f,
                        0xffe1e7d7, 0xff9eb9ba, 0xff466074);
                LiquidMesh.volume(blade, sink, light, -.7f, 5.66f, 4.04f, 1.34f, 7.44f, 5.92f,
                        index ? 0xffffe9ac : 0xffbcf0d4, tip, edge);
                LiquidMesh.volume(blade, sink, light, -1.37f, 2.83f, 5.64f, -.65f, 6.05f, 6.11f,
                        0xffffefd3, 0xfff4e7c6, 0xffaf9674);
                if (s.close) {
                    LiquidMesh.volume(blade, sink, light, -.82f, 1.91f, 5.8f, .81f, 2.77f, 6.18f,
                            0xffc4ddd2, 0xff4b7479, 0xff233441);
                    LiquidMesh.volume(blade, sink, light, -.36f, 2.05f, 6.18f, .36f, 2.63f, 6.44f,
                            0xfff9c788, 0xffab633f, 0xff563633);
                    LiquidMesh.volume(blade, sink, light, .3f, 3.6f, 3.84f, 1.12f, 5.66f, 5.5f,
                            0xffc7e0da, 0xff64898c, 0xff40536c);
                    LiquidMesh.volume(blade, sink, light, -.57f, 6.4f, 5.92f, 1.35f, 6.93f, 6.07f,
                            0xfff9ecd2, 0xffd6dfc6, 0xff939591);
                }
            }
            blade.rotateDegrees(Axis.ZP, 120);
        }
        LiquidMesh.volume(pose, sink, light, -1.65f, -1.65f, 3.3f, 1.65f, 1.65f, 6.2f,
                0xffe7a666, 0xffb5603d, 0xff532f31);
        LiquidMesh.volume(pose, sink, light, -1.26f, -1.26f, 6.2f, 1.26f, 1.26f, 7.51f,
                0xff98b9be, 0xff51647b, 0xff253141);
        if (!s.far) {
            int lamp = s.live ? 0xff75ffd7 : 0xff2a4b51;
            LiquidMesh.volume(pose, sink, s.live ? 0x00f000f0 : light, -.77f, -.77f, 7.51f, .77f, .77f, 7.83f,
                    s.live ? 0xfff2ffda : 0xff617d81, lamp, s.live ? 0xff4eafa3 : 0xff18323e);
        }
    }
}
