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
    private static final RunLight.Lens SHOE = new RunLight.Lens(0xffa2babc, 0xff557481, 0xff314754, 0);

    private WireWorks() {}

    static void sample(ProcessBuffer unit, VesselRenderer.State s, Level level, boolean close) {
        s.recipe = unit.recipe();
        s.band = s.payoff = 0;
        s.vent = close;
        s.active &= unit.assemblyTicks() == 1;
        s.phase = s.active ? s.time / WireMillBlock.CYCLE : 0;
        if (!s.active) return;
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
        if(s.active){
            poses.pushPose();poses.translate(-.5,0,-.5);
            WireDiePath.show(s,poses,out);poses.popPose();
        }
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
        if (!s.vent) return;
        float angle = (float) Math.PI * s.phase;
        float sn = (float) Math.sin(angle), c = (float) Math.cos(angle);
        var scratch = p.copy();
        if (eye.y() > 10) {
            reel(eye, p, scratch, v, light, 4.7f, 11.35f, angle, sn, c);
            reel(eye, p, scratch, v, light, 11.3f, 4.65f, -angle, -sn, c);
        }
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

}
