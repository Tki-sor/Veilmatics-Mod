package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.server.CrystalPanBlock;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;

import static io.github.tki_sor.veilmatics.client.LiquidMesh.solid;

/// One shallow bath, stepped crystal tips and a gauge on the rim. Nothing
/// in the bath turns or flashes while waiting for power or a free outlet.
final class PanWorks {
    private PanWorks() {}

    static void extract(ProcessBuffer unit, VesselRenderer.State s) {
        s.recipe = unit.recipe();
        boolean sent = (s.recipe & CrystalPanBlock.LANDED) != 0;
        s.ejecting = s.active && sent;
        if (sent && !s.active) s.recipe = 0;
        float end = Math.clamp(unit.assemblyTicks() * .01f, 0, 1);
        float paid = (s.recipe >>> CrystalPanBlock.DRAW_SHIFT) / (float) CrystalPanBlock.COST;
        s.phase = !s.active || WorkshopMotion.reduced() ? end
                : Math.max(0, end - paid * (1 - s.time / PowerWindow.TICKS));
    }

    static void submit(VesselRenderer.State s, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        double distance = s.blockPos.distToCenterSqr(camera.pos);
        if (distance > 56 * 56) return;
        boolean near = distance < 26 * 26;
        double dx = camera.pos.x - s.blockPos.getX() - .5;
        double dy = camera.pos.y - s.blockPos.getY() - .5;
        double dz = camera.pos.z - s.blockPos.getZ() - .5;
        poses.pushPose();
        poses.scale(.0625f, .0625f, .0625f);
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, v) -> {
            var view = SolidView.facing(dx, dy, dz, s.facing.getStepX(), s.facing.getStepZ());
            var frame = pose.copy();
            frame.translate(8, 0, 8);
            frame.rotate(Axis.YP, (float) Math.toRadians(switch (s.facing) {
                case SOUTH -> 180;
                case EAST -> -90;
                case WEST -> 90;
                default -> 0;
            }));
            frame.translate(-8, 0, -8);
            lamp(s, frame, v, view);
            int stored = CrystalPanBlock.stored(s.recipe);
            if (stored > 0) bath(s, frame, v, view, stored, near);
        });
        poses.popPose();
    }

    private static void lamp(VesselRenderer.State s, PoseStack.Pose p, VertexConsumer v, SolidView view) {
        int light = s.lightCoords;
        solid(view, p, v, light, 13.4f, 8.625f, 5, 14.8f, 8.86f, 7.875f, s.pilot);
        if (s.mode != ProcessBuffer.JAMMED) return;
        var side = Port.blocked(s.outlets);
        float x = 8 + 7.6f * side.x, z = 8 + 7.6f * side.z;
        float w = side.x == 0 ? 2f : .38f, d = side.x == 0 ? .38f : 2f;
        solid(view, p, v, light, x - w, 3.25f, z - d, x + w, 5.75f, z + d, s.pilot);
    }

    private static void bath(VesselRenderer.State s, PoseStack.Pose p, VertexConsumer v, SolidView view,
                             int stored, boolean near) {
        int light = s.lightCoords;
        boolean violet = (s.recipe & 3) == CrystalPanBlock.COPPER;
        boolean move = near && s.active && !WorkshopMotion.reduced();
        float swept = s.ejecting && move ? Math.clamp(s.time / PowerWindow.TICKS * 1.7f - .7f, 0, 1) : 0;
        float surface = 6.085f + (stored - swept) * .129f;
        solid(view, p, v, light, 3.125f, 5.876f, 3.25f, 12.875f, surface, 12.75f,
                violet ? 0xff477991 : 0xff387c84, 0xff295d6c, 0xff1c4258);
        if (near) {
            float z = move ? 10.3f - 6.3f * ((s.phase * 3) % 1) : 9.5f;
            solid(view, p, v, light, 4, surface, z, 5.625f, surface + .045f, z + .45f, 0xff70b1b2, 0xff3e828b, 0xff306a6c);
            solid(view, p, v, light, 10.5f, surface, 14.75f - z, 11.9f, surface + .045f, 15.125f - z, 0xff70b1b2, 0xff3e828b, 0xff306a6c);
            if (move) solid(view, p, v, light, 7.23f, surface, 10.56f, 8.77f, 8.93f, 10.89f,
                    0xff82c8c7, 0xff5cadb0, 0xff397684);
        }
        if (s.phase == 0) return;
        var side = Port.product(s.outlets);
        int tips = CrystalPanBlock.yieldSize(s.recipe);
        int cap = violet ? 0xffefccfe : 0xfffff8e3;
        int cut = violet ? 0xffae8cd8 : 0xffdccfc0;
        int wall = violet ? 0xff775696 : 0xffb19e90;
        for (int i = 0; i < tips; i++) {
            float x = 8 + ((i & 1) == 0 ? -1.85f : 1.85f) + swept * 2.4f * side.x;
            float z = (violet ? (i < 2 ? 5.8f : 8.9f) : (i == 0 ? 6.4f : 8.7f)) + swept * 2.4f * side.z;
            float y = surface + swept * (2.7f + side.y * 2);
            float h = (.15f + .85f * s.phase) * ((i == 0 || i == 3) ? 4.1f : 2.9f);
            float w = (.42f + .58f * s.phase) * (violet ? .98f : 1.27f);
            solid(view, p, v, light, x - w, y, z - w, x + w, y + h, z + w, cut, wall, cut);
            if (near) solid(view, p, v, light, x - w * .73f, y + h, z - w * .59f,
                    x + w * .48f, y + h + .75f * s.phase, z + w * .62f, cap, cut, wall);
        }
    }
}
