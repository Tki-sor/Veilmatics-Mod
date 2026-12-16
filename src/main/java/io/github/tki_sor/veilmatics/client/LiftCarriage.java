package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.simulation.LiftKinematics;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/// The same travelling yoke follows an item from the inlet to the landing.
/// There is no free-running part or per-tick state when the shaft is empty.
final class LiftCarriage {
    private LiftCarriage() {}

    static SolidView view(TransportRenderer.State state, Vec3 camera, BlockPos pos) {
        double dx = camera.x - pos.getX() - .5, dz = camera.z - pos.getZ() - .5;
        double dy = camera.y - pos.getY() - state.y;
        var side = state.fork;
        if (side == null) return new SolidView(dx, dy, dz);
        return new SolidView(dx * side.getStepZ() - dz * side.getStepX(),
                dy + LiftKinematics.returnStroke(state.forkOffset) * .094F,
                dx * side.getStepX() + dz * side.getStepZ() - Math.min(0, state.forkOffset));
    }

    static void submit(TransportRenderer.State state, PoseStack poses, SubmitNodeCollector out) {
        boolean landing = state.fork != null;
        float retract = landing ? LiftKinematics.returnStroke(state.forkOffset) : 0F;
        if (retract >= 1) return;
        int light = state.lightCoords;
        var lamps = state.liftLenses;
        var eye = state.liftEye;
        poses.pushPose();
        if (landing) {
            poses.translate(.5F, state.y - retract*.094F, .5F);
            poses.rotateDegrees(Axis.YP, -state.fork.toYRot());
            poses.translate(0,0,Math.min(0,state.forkOffset));
        } else {
            // A side feed first glides onto the stationary platform.
            poses.translate(.5F, state.y, .5F);
        }
        float span = landing ? .178F : .205F;
        float rail = landing ? .126F : .147F;
        float extension = landing ? Math.max(0, -state.forkOffset - .38F) : 0;
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, mesh) -> {
            // Cut-out yoke. The central gap lets the descending carriage hand a parcel
            // to the stationary idlers rather than sliding an entire cube through them.
            LiquidMesh.solid(eye, pose, mesh, light, -span,-.101F,-.058F,span,-.052F,.058F,
                    0xFF8FADBA,0xFF395268,0xFF1A2F3D);
            for (int sign = -1; sign <= 1; sign += 2) {
                float x = rail * sign;
                LiquidMesh.solid(eye, pose, mesh, light, x-.051F,-.052F,-span,x+.051F,0,span,
                        0xFFDBB074,0xFFA66037,0xFF59392F);
                LiquidMesh.solid(eye, pose, mesh, light, x-.044F,-.026F,span,x+.044F,.016F,span+.032F,lamps);
                if (landing) {
                    if (extension > 0) LiquidMesh.solid(eye, pose, mesh, light, x-.023F,-.092F,.059F,
                            x+.023F,-.064F,.09F+extension,0xFFADC5CA,0xFF628497,0xFF304656);
                } else {
                    // Polished shoes slide along the teeth without obscuring the item.
                    LiquidMesh.solid(eye, pose, mesh, light, x-.047F,-.043F,-span-.041F,
                            x+.047F,.045F,-span,0xFFEAB26A,0xFFA15837,0xFF583728);
                }
            }
        });
        poses.popPose();
    }
}
