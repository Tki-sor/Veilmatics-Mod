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
        if (state.blockPos.distToCenterSqr(camera.pos) > 32 * 32) return;
        poses.pushPose();
        poses.translate(.5f, 0, .5f);
        poses.rotateDegrees(Axis.YP, 180 - state.facing.toYRot());
        poses.scale(1f/16,1f/16,1f/16);
        int light = state.lightCoords;
        if (state.level > 0) out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                (pose, sink) -> LiquidMesh.volume(pose,sink,light,-7.96f,4.58f,-1.2f,-7.82f,4.65f+4.9f*state.level,1.2f,
                        0xFFD1FFF3,0xFF49AFD9,0xFF246496));
        poses.translate(7.47f, 7.5f, 0);
        poses.rotateDegrees(Axis.XP, state.shaftAngle);
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                (pose, sink) -> {
                    var rotor = pose.copy();
                    for (int i = 0; i < 4; i++) {
                        LiquidMesh.volume(rotor,sink,light,.04f,.24f,-.38f,.36f,2.18f,.24f,
                                0xFFFADEB7,i == 0 ? 0xFFE8B452 : 0xFF659087,0xFF3B525F);
                        rotor.rotateDegrees(Axis.XP, 90);
                    }
                    LiquidMesh.volume(pose,sink,light,-.15f,-.48f,-.48f,.47f,.48f,.48f,
                            0xFFF8C777,0xFFE49149,0xFF653720);
                });
        poses.popPose();
    }
}
