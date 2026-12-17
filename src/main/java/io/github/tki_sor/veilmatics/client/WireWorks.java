package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.server.CellEnvelope;
import io.github.tki_sor.veilmatics.server.WireMillBlock;
import io.github.tki_sor.veilmatics.server.WindingHeadBlock;
import io.github.tki_sor.veilmatics.server.StripPayoffBlock;
import io.github.tki_sor.veilmatics.server.PowerCableBlock;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.WireRun;
import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

import static io.github.tki_sor.veilmatics.client.LiquidMesh.solid;

/// All rotating parts of a bench and its paid take-up heads share one draw.
/// The static shoes, jaws, return reels and their bearings stay baked.
final class WireWorks {
    private static final Direction[] FACES = Direction.values();
    private static final RunLight.Lens COPPER = new RunLight.Lens(0xfff2a65e, 0xffc97442, 0xff835039, 1);
    private static final RunLight.Lens LIP = new RunLight.Lens(0xfff3c790, 0xffd4894d, 0xff9e5b38, 2);
    private static final RunLight.Lens SHOE = new RunLight.Lens(0xffa2babc, 0xff557481, 0xff314754, 0);

    private WireWorks() {}

    static void sample(ProcessBuffer unit, VesselRenderer.State s, Level level, boolean close) {
        s.recipe = unit.recipe();
        s.band = s.payoff = 0;
        s.vent = close;
        s.active &= unit.assemblyTicks() == 1;
        s.phase = s.active ? s.time / WireMillBlock.CYCLE : 0;
        if (!s.active || !close) return;
        for (int mask = WireRun.active(s.recipe); mask != 0; mask &= mask - 1) {
            var side = FACES[Integer.numberOfTrailingZeros(mask)];
            if (s.blockPos.getY() + side.getStepY() > WorkshopCutaway.ceiling()) continue;
            var head = PowerCableBlock.loaded(level, s.blockPos.relative(side));
            if (head != null && head.getBlock() instanceof WindingHeadBlock
                    && head.getValue(WindingHeadBlock.FACING) == side.getOpposite()) {
                s.band |= 1 << side.ordinal();
                if (WireRun.payingOff(s.recipe) && s.blockPos.getY() + 2 * side.getStepY() <= WorkshopCutaway.ceiling()
                        && StripPayoffBlock.fitted(level, s.blockPos, side)) s.payoff |= 1 << side.ordinal();
            }
        }
    }

    static void submit(VesselRenderer.State s, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        var eye = SolidView.facing(camera.pos.x - s.blockPos.getX() - .5,
                camera.pos.y - s.blockPos.getY() - .5, camera.pos.z - s.blockPos.getZ() - .5,
                s.facing.getStepX(), s.facing.getStepZ());
        poses.pushPose();
        poses.translate(.5f, 0, .5f);
        poses.rotateDegrees(Axis.YP, switch (s.facing) {
            case SOUTH -> 180f;
            case EAST -> -90f;
            case WEST -> 90f;
            default -> 0f;
        });
        poses.scale(.0625f, .0625f, .0625f);
        poses.translate(-8, 0, -8);
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, sink) ->
                draw(s, eye, pose, sink));
        poses.popPose();
    }

    private static void draw(VesselRenderer.State s, SolidView eye, PoseStack.Pose p, VertexConsumer v) {
        int light = s.lightCoords;
        solid(eye, p, v, light, 1.76f, 8.3f, 2.22f, 4.35f, 8.52f, 3.08f, s.pilot);
        if (s.mode == ProcessBuffer.JAMMED) {
            var port = Port.product(s.outlets);
            float x = 8 + port.x * 7.76f, z = 8 + port.z * 7.76f;
            float y = port.y == 0 ? 3.56f : port.y > 0 ? 9.36f : -.04f;
            float a = port.x != 0 ? .15f : 1.45f;
            float b = port.z != 0 ? .15f : .44f;
            solid(eye, p, v, light, x-a, y, z-b, x+a, y+.45f, z+b, s.pilot);
        }
        if (!s.active) return;
        float width = WireRun.strip(s.recipe) ? .72f : .34f;
        solid(eye, p, v, light, 8-width, 7.5f, 8.2f, 8+width, 7.91f, 15.28f, COPPER);
        solid(eye, p, v, light, 7.75f, 7.49f, .7f, 8.25f, 7.92f, 8.2f, LIP);
        if (!s.vent) return;
        float travel = 14.56f - s.phase * 12.92f;
        solid(eye, p, v, light, 7.57f, 7.94f, travel, 8.43f, 8.27f, travel + .65f, LIP);
        if (WireRun.strip(s.recipe))
            solid(eye, p, v, light, 8.56f, 7.52f, .7f, 8.89f, 7.88f, 6.87f, COPPER);
        float angle = (float) Math.PI * s.phase;
        float sn = (float) Math.sin(angle), c = (float) Math.cos(angle);
        var scratch = p.copy();
        if (eye.y() > 10) {
            reel(eye, p, scratch, v, light, 4.7f, 11.35f, angle, sn, c);
            reel(eye, p, scratch, v, light, 11.3f, 4.65f, -angle, -sn, c);
        }
        for (int mask = s.band; mask != 0; mask &= mask - 1) {
            var side = CellEnvelope.port(s.facing, FACES[Integer.numberOfTrailingZeros(mask)]);
            spindle(side, eye, p, scratch, v, light, s.pilot, angle, sn, c);
            if ((s.payoff & Integer.lowestOneBit(mask)) != 0)
                payoff(side, eye, p, scratch, v, light, angle, sn, c);
        }
    }

private static void payoff(Port f, SolidView eye, PoseStack.Pose base, PoseStack.Pose scratch,
                               VertexConsumer v, int light, float angle, float sn, float c) {
        int x = 8 + 32 * f.x, y = 8 + 32 * f.y, z = 8 + 32 * f.z;
        double a = eye.x() - x, b = eye.y() - y, d = eye.z() - z;
        double depth = f.x * a + f.y * b + f.z * d;
        double u = f.y != 0 ? a : a * f.z - d * f.x, height = f.y != 0 ? -d * f.y : b;
        scratch.set(base);
        scratch.translate(x, y, z);
        if (f.y != 0) scratch.rotateDegrees(Axis.XP, -90 * f.y);
        else if (f.x != 0) scratch.rotateDegrees(Axis.YP, 90 * f.x);
        else if (f.z < 0) scratch.rotateDegrees(Axis.YP, 180);
        var local = new SolidView(u, height, depth);
        solid(local, scratch, v, light, -1.46f, -2.2f, -6.8f, 1.46f, -1.96f, .66f, COPPER);
        scratch.translate(0, .70f, .70f);
        scratch.rotate(Axis.XP, angle);
        height -= .70; depth -= .70;
        var roll = new SolidView(u, c * height + sn * depth, -sn * height + c * depth);
        solid(roll, scratch, v, light, -2.70f, -2.90f, -1.40f, 2.70f, 2.90f, 1.40f, COPPER);
        solid(roll, scratch, v, light, -2.70f, -1.40f, -2.90f, 2.70f, 1.40f, 2.90f, COPPER);
        solid(roll, scratch, v, light, -2.69f, 2.9f, -.62f, 2.69f, 3.06f, .25f, LIP);
    }

    private static void reel(SolidView eye, PoseStack.Pose base, PoseStack.Pose scratch, VertexConsumer v,
                             int light, float x, float z, float angle, float sn, float c) {
        scratch.set(base);
        scratch.translate(x, 10.5f, z);
        scratch.rotate(Axis.YP, angle);
        double u = eye.x() - x, w = eye.z() - z;
        var local = new SolidView(c*u - sn*w, eye.y() - 10.5, sn*u + c*w);
        solid(local, scratch, v, light, -2.63f, .015f, -.46f, -.8f, .44f, .46f, SHOE);
        solid(local, scratch, v, light, .8f, .015f, -.46f, 2.63f, .44f, .46f, SHOE);
    }

    private static void spindle(Port f, SolidView eye, PoseStack.Pose base, PoseStack.Pose scratch,
                                VertexConsumer v, int light, RunLight.Lens pilot, float angle, float sn, float c) {
        int x = 8 + 16*f.x, y = 8 + 16*f.y, z = 8 + 16*f.z;
        double a = eye.x() - x, b = eye.y() - y, d = eye.z() - z;
        double depth = f.x*a + f.y*b + f.z*d;
        scratch.set(base);
        scratch.translate(x, y, z);
        if (f.y != 0) scratch.rotateDegrees(Axis.XP, -90 * f.y);
        else if (f.x != 0) scratch.rotateDegrees(Axis.YP, 90 * f.x);
        else if (f.z < 0) scratch.rotateDegrees(Axis.YP, 180);
        double u = f.y != 0 ? a : a*f.z - d*f.x, vertical = f.y != 0 ? -d*f.y : b;
        var local = new SolidView(u, vertical, depth);
        solid(local, scratch, v, light, -1.47f, 6.27f, 3.05f, 1.47f, 6.57f, 3.95f, pilot);
        if (depth < 4.83) return;
        scratch.rotate(Axis.ZP, angle);
        var turning = new SolidView(u*c + vertical*sn, -u*sn + vertical*c, depth);
        solid(turning, scratch, v, light, -3.79f, -.5f, 4.87f, -1.43f, .5f, 5.4f, LIP);
        solid(turning, scratch, v, light, 1.43f, -.5f, 4.87f, 3.79f, .5f, 5.4f, LIP);
        solid(turning, scratch, v, light, -.73f, -.73f, 6.25f, .73f, .73f, 6.39f, pilot);
    }
}
