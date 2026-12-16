package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/// All three hydraulic instruments bolt to the same six planes. Keep the
/// visible faces in model pixels, including when the player reads a lid.
abstract class HydraulicDial extends BlockEntityRenderState {
    boolean visible, close;
    Direction facing = Direction.NORTH;
    SolidView eye = SolidView.RELATIVE;

    final boolean project(Direction face, Vec3 camera, int detail) {
        double x = camera.x - blockPos.getX() - .5;
        double y = camera.y - blockPos.getY() - .5;
        double z = camera.z - blockPos.getZ() - .5;
        double distance = x*x + y*y + z*z;
        visible = blockPos.getY() <= WorkshopCutaway.ceiling() && distance <= 30*30
                && face.getAxis().choose(x,y,z) * face.getAxisDirection().getStep() < .15;
        if (!visible) return false;
        facing = face;
        close = distance <= detail*detail;
        eye = local(face, x*16, y*16, z*16).relativeTo(-8,-8,-8);
        return true;
    }

    static void mount(PoseStack poses, Direction facing) {
        poses.translate(.5f, .5f, .5f);
        switch (facing) {
            case UP -> poses.last().rotateDegrees(Axis.XP, 90);
            case DOWN -> poses.last().rotateDegrees(Axis.XP, -90);
            case EAST -> poses.last().rotateDegrees(Axis.YP, -90);
            case WEST -> poses.last().rotateDegrees(Axis.YP, 90);
            case SOUTH -> poses.last().rotateDegrees(Axis.YP, 180);
            default -> {}
        }
        poses.scale(1f / 16, 1f / 16, 1f / 16);
        poses.translate(-8, -8, -8);
    }

    /// Project the eye and the selected throat through the same mount, including
    /// the reversed scale on an overhead dial.
    static SolidView local(Direction face, double x, double y, double z) {
        return switch (face) {
            case EAST -> new SolidView(z, y, -x);
            case WEST -> new SolidView(-z, y, x);
            case NORTH -> new SolidView(x, y, z);
            case SOUTH -> new SolidView(-x, y, -z);
            case UP -> new SolidView(x, z, -y);
            case DOWN -> new SolidView(x, -z, y);
        };
    }
}
