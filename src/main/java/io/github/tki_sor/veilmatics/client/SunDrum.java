package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;

/// Small inboard turbine and a real water column on the service side.
/// The absorber can be hot while the electrical rotor is completely still.
final class SunDrum {
    private SunDrum() {}

    static void submit(VesselRenderer.State state, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        double d2 = state.blockPos.distToCenterSqr(camera.pos);
        if (d2 > 56 * 56) return;
        var eye = SolidView.facing(camera.pos.x - state.blockPos.getX() - .5,
                camera.pos.y - state.blockPos.getY() - .5, camera.pos.z - state.blockPos.getZ() - .5,
                state.facing.getStepX(), state.facing.getStepZ());
        poses.pushPose();
        poses.translate(.5f, 0, .5f);
        poses.rotateDegrees(Axis.YP, 180 - state.facing.toYRot());
        poses.scale(1f/16,1f/16,1f/16);
        poses.translate(-8, 0, -8);
        // Boiler gauge, delivery pilot and rotor share one submission.
        // Sunlight on the receiver alone may raise steam, never turn the shaft.
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose,sink) -> {
            int light = state.lightCoords;
            var lens = state.pilot;
            if (eye.y() > 13.31)
                LiquidMesh.cap(pose,sink,lens.light(light),6.21f,13.31f,1.46f,9.79f,2.17f,lens.top());
            if (d2 > 32 * 32) return;
            if (state.level > 0)
                LiquidMesh.solid(eye,pose,sink,light,.04f,4.58f,6.8f,.13f,4.65f+4.9f*state.level,9.2f,
                        0xFFB8E6DE,0xFF49AFD9,0xFF246496);

            // The outboard blades clear both ceramic guides at x=15.60.
            var rotor = pose.copy();
            rotor.translate(15.47f, 7.5f, 8);
            rotor.rotateDegrees(Axis.XP, state.shaftAngle);
            double a = Math.toRadians(state.shaftAngle);
            double c = Math.cos(a), t = Math.sin(a);
            double y = eye.y() - 7.5, z = eye.z() - 8;
            var local = new SolidView(eye.x() - 15.47, y*c + z*t, z*c - y*t);
            LiquidMesh.solid(local,rotor,sink,light,-.08f,-.48f,-.48f,.49f,.48f,.48f,
                    0xFFE7AE6E,0xFFC47D49,0xFF653720);
            for (int i = 0; i < 4; i++) {
                LiquidMesh.solid(local,rotor,sink,light,.17f,.48f,-.38f,.45f,2.18f,.24f,
                        0xFFE1CEAD,i == 0 ? 0xFFD49961 : 0xFF659087,0xFF3B525F);
                rotor.rotateDegrees(Axis.XP, 90);
                local = new SolidView(local.x(), local.z(), -local.y());
            }
        });
        poses.popPose();
    }
}
