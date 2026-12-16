package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.core.Direction;

import static io.github.tki_sor.veilmatics.client.LiquidMesh.solid;

/// The spindle stays in the baked model. Eight paddles, as on the item,
/// leave the channel visible between the two dark iron hoops.
final class MillWheel {
    private MillWheel() {}

    static SolidView eye(Direction.Axis axle, double dx, double dy, double dz, float turns) {
        double x = axle == Direction.Axis.X ? -dz : dx;
        double y = axle == Direction.Axis.Y ? -dz : dy;
        double z = axle.choose(dx, dy, dz);
        double angle = turns * Math.TAU;
        double c = Math.cos(angle), s = Math.sin(angle);
        return new SolidView(16 * (x*c+y*s), 16 * (y*c-x*s), 16*z);
    }

    static void draw(PoseStack.Pose pose, VertexConsumer out, HydroKinetics.State state) {
        int light = state.lightCoords;
        var blade = pose.copy();
        var eye = state.eye;
        for (int i = 0; i < 8; i++) {
            solid(eye, blade, out, light, -.61f, 2.6f, -.95f, .61f, 6.37f, .95f,
                    0xff769394, 0xff445e68, 0xff1a303c);
            // The pale tally passes once per revolution, even at the far LOD.
            solid(eye, blade, out, light, -1.26f, 6.19f, -3.06f, 1.26f, 7.69f, 3.06f,
                    i == 0 ? 0xffe2ad6e : (i & 1) == 0 ? 0xffad7749 : 0xffa26a46,
                    i == 0 ? 0xffac6941 : 0xff77432e, 0xff452e29);
            if (!state.far) {
                solid(eye, blade, out, light, -.56f, 4.94f, -2.9f, .56f, 6.24f, 2.9f,
                        0xffa56b42, 0xff76432b, 0xff472e24);
                if (state.close && eye.y() > 7.71) {
                    LiquidMesh.cap(blade, out, light, -.97f, 7.71f, -2.78f, .97f, -2.06f, 0xff4e686b);
                    LiquidMesh.cap(blade, out, light, -.97f, 7.71f, 2.06f, .97f, 2.78f, 0xff4e686b);
                    LiquidMesh.cap(blade, out, light, .43f, 7.71f, -1.65f, .81f, 1.11f,
                            i == 0 ? 0xfff6c982 : 0xffbf8856);
                }
                // Each segment ends inside the timber cleat, clear of the next
                // plank. The gaps reveal the stream rather than a solid drum.
                blade.rotateDegrees(Axis.ZP, 22.5f);
                eye = advance(eye, .9238795325, .3826834324);
                solid(eye, blade, out, light, -2.08f, 4.79f, -2.79f, 2.08f, 5.34f, -2.18f,
                        0xff6a8b90, 0xff38555d, 0xff1a303c);
                solid(eye, blade, out, light, -2.08f, 4.79f, 2.18f, 2.08f, 5.34f, 2.79f,
                        0xff6a8b90, 0xff38555d, 0xff1a303c);
            }
            if (i != 7) {
                blade.rotateDegrees(Axis.ZP, state.far ? 45 : 22.5f);
                eye = state.far ? advance(eye, .7071067812, .7071067812)
                        : advance(eye, .9238795325, .3826834324);
            }
        }
    }

    private static SolidView advance(SolidView eye, double c, double s) {
        return new SolidView(eye.x()*c + eye.y()*s, eye.y()*c - eye.x()*s, eye.z());
    }
}
