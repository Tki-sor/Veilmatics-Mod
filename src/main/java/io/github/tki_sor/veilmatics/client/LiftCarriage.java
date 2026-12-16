package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.simulation.LiftKinematics;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/// The same travelling yoke follows an item from the inlet to the landing.
/// There is no free-running part or per-tick state when the shaft is empty.
record LiftCarriage(SolidView eye, Direction axis, float height, float offset, float pitch,
                    boolean landing, RunLight.Lens lamps) {
    static LiftCarriage shaft(Vec3 camera, BlockPos pos, float y, RunLight.Lens lamps) {
        return new LiftCarriage(new SolidView(camera.x - pos.getX() - .5, camera.y - pos.getY() - y,
                camera.z - pos.getZ() - .5), Direction.SOUTH, y, 0, 0, false, lamps);
    }

    static @Nullable LiftCarriage fork(Vec3 camera, BlockPos pos, Direction side, float offset, RunLight.Lens lamps) {
        float retract = LiftKinematics.returnStroke(offset);
        if (retract >= 1) return null;
        float y = LiftKinematics.forkHeight(offset) - retract * .094F;
        return oriented(camera, pos, side, y, Math.min(0, offset), 0, true, lamps);
    }

    /// A side-fed article travels over a stationary saddle; only the actual
    /// receipt from below can raise the table through the rollers.
    static LiftCarriage crown(Vec3 camera, BlockPos pos, Direction exit, boolean incline, float progress) {
        float y = LiftKinematics.receive(progress, incline);
        float pitch = incline ? LiftKinematics.inclination(progress) : 0;
        var lamps = progress < .5F ? RunLight.WORK.still() : RunLight.OFF.still();
        return oriented(camera, pos, exit, y, 0, pitch, false, lamps);
    }

    private static LiftCarriage oriented(Vec3 camera, BlockPos pos, Direction side, float y, float offset,
                                         float pitch, boolean landing, RunLight.Lens lamps) {
        double dx = camera.x - pos.getX() - .5, dz = camera.z - pos.getZ() - .5;
        double dy = camera.y - pos.getY() - y;
        double forward = dx * side.getStepX() + dz * side.getStepZ() - offset;
        double cos = pitch == 0 ? 1 : Math.cos(Math.toRadians(pitch));
        double sin = pitch == 0 ? 0 : Math.sin(Math.toRadians(pitch));
        var eye = new SolidView(dx * side.getStepZ() - dz * side.getStepX(),
                dy * cos - forward * sin, dy * sin + forward * cos);
        return new LiftCarriage(eye, side, y, offset, pitch, landing, lamps);
    }

    void submit(PoseStack poses, SubmitNodeCollector out, int light) {
        poses.pushPose();
        poses.translate(.5F, height, .5F);
        if (axis != Direction.SOUTH) poses.rotateDegrees(Axis.YP, -axis.toYRot());
        if (offset != 0) poses.translate(0, 0, offset);
        if (pitch != 0) poses.rotateDegrees(Axis.XP, -pitch);
        float span = landing ? .178F : .205F;
        float rail = landing ? .126F : .147F;
        float extension = landing ? Math.max(0, -offset - .38F) : 0;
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
