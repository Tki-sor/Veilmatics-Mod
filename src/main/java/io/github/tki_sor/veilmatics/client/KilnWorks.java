package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.server.CellEnvelope;
import io.github.tki_sor.veilmatics.server.CharcoalKilnBlock;
import io.github.tki_sor.veilmatics.server.KilnChamberBlock;
import io.github.tki_sor.veilmatics.server.PowerCableBlock;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.KilnCycle;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

import static io.github.tki_sor.veilmatics.client.LiquidMesh.solid;

/// The center owns one paid firing. Its jacket and the lamps on the occupied
/// retorts share one draw, even when a player fits drums to several faces.
final class KilnWorks {
    private static final Direction[] FACES = Direction.values();
    private static final RunLight.Lens SMOLDER = new RunLight.Lens(0xffd97b3f, 0xffbc5e35, 0xff783c32, 7);
    private static final RunLight.Lens EMBER = new RunLight.Lens(0xffffc471, 0xfff9a04f, 0xffb5683d, 11);
    private static final RunLight.Lens YOKE = new RunLight.Lens(0xffdf9b5d, 0xff935136, 0xff633b31, 0);

    private KilnWorks() {}

    static void sample(ProcessBuffer unit, VesselRenderer.State s, Level level, boolean close) {
        s.recipe = 0;
        s.vent = unit.getBlockState().getValue(CharcoalKilnBlock.SEALED);
        if (!s.vent) return;
        int stage = unit.recipe();
        s.phase = Math.clamp((KilnCycle.elapsed(stage) + (s.active ? s.time : 0)) / KilnCycle.TICKS, 0f, 1f);
        if (!s.active) return;
        s.boosted = KilnCycle.recovered(stage);
        s.flicker = close && !WorkshopMotion.reduced() ? .09f * (float)Math.sin(s.phase * 31.415926f) : 0;
        for (int mask = KilnCycle.sockets(stage); mask != 0; mask &= mask - 1) {
            var face = FACES[Integer.numberOfTrailingZeros(mask)];
            if (face == Direction.DOWN || s.blockPos.getY() + face.getStepY() > WorkshopCutaway.ceiling()) continue;
            var drum = PowerCableBlock.loaded(level, s.blockPos.relative(face));
            if (drum != null && drum.getBlock() instanceof KilnChamberBlock
                    && drum.getValue(KilnChamberBlock.FACING) == face.getOpposite()) s.recipe |= 1 << face.ordinal();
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
        var side = CellEnvelope.port(s.facing, Direction.from3DDataValue(s.outlets & 7));
        float x = 8 + side.x * 5.5f, z = 8 + (side.y == 0 ? side.z : 1) * 5.5f;
        float dx = side.x == 0 ? 1.52f : .47f, dz = side.x == 0 ? .47f : 1.52f;
        float h = side.y < 0 ? 12.79f : side.z < 0 ? 13.5f : 12.67f;
        solid(eye, p, v, light, x - dx, h, z - dz, x + dx, h + .43f, z + dz, s.pilot);
        if (!s.vent) return;
        /// A bronze gate descends over the throat as volatiles burn off.
        /// On a genuine hold only the inert gate remains in its last position.
        float slide = 5.13f + 4.75f * s.phase;
        if (eye.y() > 14) {
            solid(eye, p, v, light, slide, 15.38f, 5.17f, slide + .92f, 15.83f, 10.83f, YOKE);
        }
        if (!s.active) return;
        var heat = s.phase < .18f || s.phase > .83f ? SMOLDER : EMBER;
        if (eye.z() < .2f) {
            solid(eye, p, v, light, 5.56f, 6.18f, .105f, 10.44f, 7.24f + s.flicker, .19f, heat);
        }
        if (eye.y() > 14 && slide < 9.96f) {
            for (int i = 0; i < 3; i++) {
                float slit = 6f + i * 1.76f;
                solid(eye, p, v, light, slide + .94f, 15.36f, slit, 10.91f, 15.44f, slit + .63f, heat);
            }
            if (s.boosted) solid(eye, p, v, light, 5.7f, 15.46f, 11.13f, 10.3f, 15.62f, 11.87f, s.pilot);
        }
        if (eye.y() < 14) return;
        for (int mask = s.recipe; mask != 0; mask &= mask - 1) {
            var face = CellEnvelope.port(s.facing, FACES[Integer.numberOfTrailingZeros(mask)]);
            if (face.y > 0) {
                solid(eye, p, v, light, 4.7f, 31.04f, 6.51f, 7.17f, 31.12f, 9.49f, heat);
                solid(eye, p, v, light, 8.83f, 31.04f, 6.51f, 11.3f, 31.12f, 9.49f, heat);
            } else {
                x = 8 + 16.32f * face.x;
                z = 8 + 16.32f * face.z;
                solid(eye, p, v, light, x - 1.14f, 14.92f, z - 1.14f, x + 1.14f, 15.11f, z + 1.14f, heat);
            }
        }
    }
}
