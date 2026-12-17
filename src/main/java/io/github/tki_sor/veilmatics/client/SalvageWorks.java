package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.server.SalvageBenchBlock;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.level.Level;
import net.minecraft.world.item.Item;
import org.jspecify.annotations.Nullable;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.CellMotion;
import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;

import static io.github.tki_sor.veilmatics.client.LiquidMesh.solid;

/// The bed and chute walls are baked. Only the travelling clamp and the
/// actual retired machine move; recovered hardware appears on a paid cut.
final class SalvageWorks {
    private SalvageWorks() {}

    static void extract(ProcessBuffer unit, VesselRenderer.State s, DeckIcons icons, Level level, boolean near) {
        s.recipe = unit.recipe();
        s.ejecting = s.active && (s.recipe & SalvageBenchBlock.PAID) != 0;
        if (!s.active && (s.recipe & SalvageBenchBlock.PAID) != 0) s.recipe = 0;
        float end = Math.clamp(unit.assemblyTicks() * .01f, 0, 1);
        float start = Math.clamp((s.recipe >>> 8 & 127) * .01f, 0, end);
        s.phase = !s.active ? Math.clamp((float) unit.joules() / SalvageBenchBlock.WORK_J, 0, 1)
                : WorkshopMotion.reduced() ? end : start + (end - start) * s.time / PowerWindow.TICKS;
        load(s, icons, level, near);
    }

    static void load(VesselRenderer.State s, DeckIcons icons, Level level, boolean near) {
        var job = near ? SalvageBenchBlock.Job.read(s.recipe) : null;
        s.retired = job == null || s.ejecting ? null : icons.icon(job.machine(), level);
        s.reclaimed = job != null && s.ejecting ? icons.icon(job.main(), level) : null;
        s.spare = job != null && s.ejecting ? icons.icon(job.spare(), level) : null;
    }

    static void submit(VesselRenderer.State s, PoseStack stack, SubmitNodeCollector out, CameraRenderState camera) {
        var eye = SolidView.facing(camera.pos.x - s.blockPos.getX() - .5,
                camera.pos.y - s.blockPos.getY() - .5, camera.pos.z - s.blockPos.getZ() - .5,
                s.facing.getStepX(), s.facing.getStepZ());
        boolean near = s.blockPos.distToCenterSqr(camera.pos) < 25 * 25;
        float stroke = s.recipe == 0 ? 0 : s.phase;
        float grip = CellMotion.eased(stroke, .22f, .44f) - CellMotion.eased(stroke, .79f, .98f);
        float pull = CellMotion.eased(stroke, .56f, .8f) - CellMotion.eased(stroke, .83f, .98f);
        float gap = 3.75f - 1.6f * grip + .43f * pull;
        // Raise the platen only after the infeed has put the machine over both shoes.
        // Keep this phase tied to paid work, including a partially powered stop.
        float platen = 1.55f * (CellMotion.eased(stroke, .23f, .4f) - CellMotion.eased(stroke, .67f, .81f));
        int light = s.lightCoords;
        stack.pushPose();
        stack.translate(.5f, 0, .5f);
        stack.rotateDegrees(Axis.YP, switch (s.facing) {
            case SOUTH -> 180f;
            case EAST -> -90f;
            case WEST -> 90f;
            default -> 0f;
        });
        stack.scale(.0625f, .0625f, .0625f);
        stack.translate(-8, 3.5f, -8);
        out.submitCustomGeometry(stack, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, sink) -> {
            solid(eye, pose, sink, light, 1.49f, 7.01f, 2.03f, 3.01f, 7.25f, 4.35f, s.pilot);
            if (s.mode == ProcessBuffer.JAMMED) {
                Port blocked = Port.blocked(s.outlets);
                float x = blocked.x > 0 ? 14.65f : blocked.x < 0 ? 1.35f : 8;
                float z = blocked.z > 0 ? 14.65f : blocked.z < 0 ? 1.35f : 3;
                float y = blocked.x < 0 ? 7.25f : blocked.z > 0 ? 6.05f : 5.8f;
                solid(eye, pose, sink, light, x - 1, y, z - .7f, x + 1, y + .39f, z + .7f, s.pilot);
            }
            if (platen > .035f) {
                solid(eye, pose, sink, light, 6, 6, 5.75f, 10, 6 + platen, 10.25f,
                        0xff617e87, 0xff335360, 0xff152a31);
                solid(eye, pose, sink, light, 6.05f, Math.max(6.01f, 5.77f + platen), 5.7f, 9.95f, 6 + platen, 10.3f,
                        0xffe1a667, 0xffa66844, 0xff593929);
            }
            for (int sign = -1; sign <= 1; sign += 2) {
                float x = 8 + sign * (gap + .5f);
                float outer = 8 + sign * 4.5f;
                if (gap < 3.5f)
                    solid(eye, pose, sink, light, Math.min(x, outer), 8, 7.25f,
                            Math.max(x, outer), 9.5f, 8.75f, 0xff8fa7a9, 0xff52727a, 0xff1b3440);
                solid(eye, pose, sink, light, x - .5f, 6.51f, 5.75f, x + .5f, 11.5f, 10.25f,
                        0xffd6985c, 0xff335360, 0xff172e39);
                if (near) {
                    float z = 8 + sign * pull * .73f;
                    solid(eye, pose, sink, light, x - .53f, 11.5f, z - 1.5f, x + .53f, 12.2f, z + 1.5f,
                            0xfff2ad66, 0xffb87145, 0xff653e33);
                }
            }
        });
        var job = SalvageBenchBlock.Job.read(s.recipe);
        if (job != null && s.retired != null) {
            float feed = CellMotion.eased(stroke, .02f, .24f);
            part(job.machine(), s.retired, stack, out, light, 8, 6.02f + platen, 12.6f - feed * 4.6f, 4.2f);
        } else if (job != null && s.ejecting) {
            float slide = CellMotion.eased(stroke, .83f, 1);
            release(job.main(), s.reclaimed, stack, out, light, Port.product(s.outlets), slide, -.9f);
            release(job.spare(), s.spare, stack, out, light, Port.residue(s.outlets), slide, .9f);
        }
        stack.popPose();
    }

    private static void release(Item item, @Nullable ItemStackRenderState icon, PoseStack stack, SubmitNodeCollector out,
                                int light, Port exit, float motion, float off) {
        if (icon == null) return;
        float x = 8 + off * (1 - motion), z = 8;
        float y = 6.08f + 1.4f * 4 * motion * (1 - motion);
        // Only the default front and right chutes are open through the bed.
        // Other faces pick up internally rather than clipping through a jaw.
        if (exit == Port.FRONT) z -= motion * 6.3f;
        else if (exit == Port.RIGHT) {
            z -= CellMotion.eased(motion, 0, .44f) * 4.52f;
            x += CellMotion.eased(motion, .24f, 1) * 6.2f;
        } else if (exit == Port.REAR) z += motion * 6.3f;
        else if (exit == Port.UP) y += motion * 3.8f;
        else y -= motion * 3;
        part(item, icon, stack, out, light, x, y, z, 2.4f);
    }

    private static void part(Item item, ItemStackRenderState icon, PoseStack stack, SubmitNodeCollector out,
                             int light, float x, float y, float z, float span) {
        stack.pushPose();
        stack.translate(x, y, z);
        CarriedPart.bed(icon, stack, out, light, span, span, CarriedPart.upright(item, icon));
        stack.popPose();
    }
}
