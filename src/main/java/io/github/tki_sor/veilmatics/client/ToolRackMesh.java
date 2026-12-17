package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.server.ToolRackBlock;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

/// Both gang tools use a single submission per machine. Only follow children
/// still present on this client: an unloaded bend must not leave ghost metal.
final class ToolRackMesh {
    private ToolRackMesh() {}

    @FunctionalInterface
    interface Painter {
        void submit(VesselRenderer.State state, PoseStack.Pose frame, VertexConsumer out,
                    SolidView view, int slot, boolean near);
    }

    static void seats(VesselRenderer.State s, Level level, int rack, Class<? extends ToolRackBlock> type) {
        int present = 1;
        for (int i = 1; i < ToolRackBlock.size(rack); i++) {
            if ((present & 1 << ToolRackBlock.parent(rack, i)) == 0) continue;
            var at = s.blockPos.offset(ToolRackBlock.x(rack, i), 0, ToolRackBlock.z(rack, i));
            if (!ChunkView.loaded(level, at)) continue;
            var state = level.getBlockState(at);
            if (type.isInstance(state.getBlock())
                    && state.getValue(ToolRackBlock.FACING) == ToolRackBlock.offset(rack, i).getOpposite())
                present |= 1 << i;
        }
        s.band = present;
    }

    static void submit(VesselRenderer.State s, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera,
                       int rack, Painter painter) {
        double distance = s.blockPos.distToCenterSqr(camera.pos);
        if (distance > 56 * 56) return;
        boolean near = distance < 26 * 26;
        double dx = camera.pos.x - s.blockPos.getX() - .5;
        double dy = camera.pos.y - s.blockPos.getY() - .5;
        double dz = camera.pos.z - s.blockPos.getZ() - .5;
        poses.pushPose();
        poses.scale(.0625f, .0625f, .0625f);
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, v) -> {
            int slots = ToolRackBlock.size(rack);
            for (int i = 0; i < slots; ++i) {
                if ((s.band & 1 << i) == 0) continue;
                int x = ToolRackBlock.x(rack, i), z = ToolRackBlock.z(rack, i);
                Direction face = i == 0 ? s.facing : ToolRackBlock.offset(rack, i).getOpposite();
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
                painter.submit(s, frame, v, view, i, near);
            }
        });
        poses.popPose();
    }
}
