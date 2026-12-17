package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.server.GearLatheBlock;
import io.github.tki_sor.veilmatics.server.IndexingHeadBlock;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

import static io.github.tki_sor.veilmatics.client.LiquidMesh.solid;

/// Keep the casting baked. Only occupied slots carry blanks; a short row,
/// an elbow and a two-sided bed all use the same single geometry submission.
final class LatheWorks {
    private LatheWorks() {}
    private static final float[] U = { 0, .7071f, 1, .7071f, 0, -.7071f, -1, -.7071f };
    private static final float[] V = { -1, -.7071f, 0, .7071f, 1, .7071f, 0, -.7071f };

    static void extract(ProcessBuffer unit, VesselRenderer.State s, Level level) {
        s.recipe = unit.recipe();
        boolean sent = GearLatheBlock.delivered(s.recipe);
        s.ejecting = s.active && sent;
        if (sent && !s.active) s.recipe &= ~7;
        float end = Math.clamp(unit.assemblyTicks() * .01f, 0, 1);
        float start = Math.clamp(GearLatheBlock.start(s.recipe) * .01f, 0, end);
        s.phase = !s.active || WorkshopMotion.reduced() ? end
                : start + (end - start) * s.time / PowerWindow.TICKS;
        int rack = GearLatheBlock.rack(s.recipe);
        int present = 1;
        for (int i = 1; i < IndexingHeadBlock.size(rack); i++) {
            if ((present & 1 << IndexingHeadBlock.parent(rack, i)) == 0) continue;
            var at = s.blockPos.offset(IndexingHeadBlock.x(rack, i), 0, IndexingHeadBlock.z(rack, i));
            if (!ChunkView.loaded(level, at)) continue;
            var state = level.getBlockState(at);
            if (state.getBlock() instanceof IndexingHeadBlock
                    && state.getValue(IndexingHeadBlock.FACING) == IndexingHeadBlock.offset(rack, i).getOpposite())
                present |= 1 << i;
        }
        s.band = present;
    }

    static void submit(VesselRenderer.State s, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        double distance = s.blockPos.distToCenterSqr(camera.pos);
        if (distance > 56 * 56) return;
        int rack = GearLatheBlock.rack(s.recipe);
        boolean near = distance < 26 * 26;
        double dx = camera.pos.x - s.blockPos.getX() - .5;
        double dy = camera.pos.y - s.blockPos.getY() - .5;
        double dz = camera.pos.z - s.blockPos.getZ() - .5;
        poses.pushPose();
        poses.scale(.0625f, .0625f, .0625f);
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, v) -> {
            int slots = IndexingHeadBlock.size(rack);
            int loaded = GearLatheBlock.active(s.recipe);
            for (int i = 0; i < slots; ++i) {
                if ((s.band & 1 << i) == 0) continue;
                int x = IndexingHeadBlock.x(rack, i), z = IndexingHeadBlock.z(rack, i);
                Direction face = i == 0 ? s.facing : IndexingHeadBlock.offset(rack, i).getOpposite();
                var view = SolidView.facing(dx - x, dy, dz - z, face.getStepX(), face.getStepZ());
                var frame = pose.copy();
                frame.translate(8 + 16 * x, 0, 8 + 16 * z);
                frame.rotate(Axis.YP, (float) Math.toRadians(switch (face) {
                    case SOUTH -> 180;
                    case EAST -> -90;
                    case WEST -> 90;
                    default -> 0;
                }));
                frame.translate(-8, 0, -8);
                if (i == 0) lamp(s, frame, v, view);
                cutter(s, frame, v, view, i < loaded, near);
                if (i < loaded) cut(s, frame, v, view, near);
            }
        });
        poses.popPose();
    }

    private static void lamp(VesselRenderer.State s, PoseStack.Pose p, VertexConsumer v, SolidView view) {
        int light = s.lightCoords;
        solid(view, p, v, light, 13.8f, 7, 10, 15.5f, 7.45f, 12.75f, s.pilot);
        if (s.mode != ProcessBuffer.JAMMED) return;
        var side = Port.blocked(s.outlets);
        float x = 8 + 7.6f * side.x, z = 8 + 7.6f * side.z;
        float w = side.x == 0 ? 2f : .38f, d = side.x == 0 ? .38f : 2f;
        solid(view, p, v, light, x - w, 3.25f, z - d, x + w, 5.75f, z + d, s.pilot);
    }

    private static void cutter(VesselRenderer.State s, PoseStack.Pose p, VertexConsumer v, SolidView view,
                               boolean loaded, boolean near) {
        int light = s.lightCoords;
        float stroke = !loaded ? 0 : Math.clamp((s.phase - .08f) / .77f, 0, 1);
        float x = 8 - 1.35f * (float) Math.sin(Math.PI * 2 * stroke);
        if (!near) {
            solid(view, p, v, light, x - 2.5f, 7, 1, x + 2.5f, 11, 4.75f,
                    0xffdba56c, 0xff995837, 0xff65352a);
            return;
        }
        float degrees = -1440 * stroke;
        var tool = p.copy();
        tool.translate(x, 9, 2.5f);
        tool.rotate(Axis.XP, (float) Math.toRadians(degrees));
        var eye = view.relativeTo(x, 9, 2.5f).pitched(degrees);
        solid(eye, tool, v, light, -2.7f, -1.4f, -1.4f, 2.7f, 1.4f, 1.4f,
                0xffda925a, 0xffa15c37, 0xff733f2c);
        for (int i = -2; i <= 2; ++i) {
            float a = (i & 1) == 0 ? 2.35f : 1.1f, b = 3.45f - a;
            solid(eye, tool, v, light, i - .34f, -a, -b, i + .34f, a, b,
                    0xffebbb87, 0xffcb8151, 0xff8e4e31);
        }
    }

    private static void cut(VesselRenderer.State s, PoseStack.Pose p, VertexConsumer v, SolidView view, boolean near) {
        float t = s.phase;
        float turn = Math.clamp((t - .08f) / .77f, 0, 1);
        float remove = s.ejecting ? Math.clamp((t - .875f) * 8, 0, 1) : 0;
        int light = s.lightCoords;
        float z = 9 + Math.max(0, 1 - t * 12.5f) * 2.35f;
        float y = 6.3f + remove * 1.05f;
        var spindle = p.copy();
        spindle.translate(8, y, z);
        var eye = view.relativeTo(8, y, z);
        if (near) {
            double angle = 2 * Math.PI * turn;
            spindle.rotate(Axis.YP, (float) angle);
            double c = Math.cos(angle), d = Math.sin(angle);
            eye = new SolidView(eye.x() * c - eye.z() * d, eye.y(), eye.x() * d + eye.z() * c);
        }
        // A single sheet sits on the mandrel until the hob cuts to depth.
        // Only an accepted handoff separates the two matching wheels.
        int top = 0xffb8cbca, wall = 0xff6c8c97, shadow = 0xff39515d;
        float reach = 3.59f - 1.12f * Math.min(1, turn * 2);
        solid(eye, spindle, v, light, -reach, 0, -reach, reach, 1.01f, reach, top, wall, shadow);
        if (!near) return;
        int teeth = Math.min(8, 1 + (int) (turn * 8));
        for (int i = 0; i < teeth; ++i) {
            float x = 3.04f * U[i], zz = 3.04f * V[i];
            solid(eye, spindle, v, light, x - .76f, .03f, zz - .76f, x + .76f, .985f, zz + .76f, top, wall, shadow);
        }
        solid(eye, spindle, v, light, -1.45f, 1.01f, -1.45f, 1.45f, 1.39f, 1.45f,
                0xffecc394, 0xffaa6641, 0xff734129);
        solid(eye, spindle, v, light, -.82f, 1.39f, -.82f, .82f, 1.53f, .82f,
                0xff263942, 0xff314853, 0xff14232a);
        if (remove > 0) {
            float a = .2f + .73f * remove;
            solid(eye, spindle, v, light, -2.47f, -a, -2.47f, 2.47f, .12f - a, 2.47f, top, wall, shadow);
        }
    }
}
