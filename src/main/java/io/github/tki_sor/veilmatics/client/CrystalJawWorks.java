package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.server.AmethystCollectorBlock.Jaw;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;

import static io.github.tki_sor.veilmatics.client.LiquidMesh.solid;

/// The sleeves point down in tool space, including on a wall or a ceiling.
/// The tips clear a ten-pixel cluster. Only a paid release closes the jaws.
final class CrystalJawWorks {
    private CrystalJawWorks() {}

    static void read(HydroKinetics.State state, Jaw tool, Direction intake, long now, float partial) {
        var stroke = tool.stroke(now);
        var pos = tool.getBlockPos();
        state.turns = 0;
        state.discharge = -1;
        if (stroke != Jaw.Stroke.PARK && (tool.joules() > 0 || stroke == Jaw.Stroke.REACH || stroke == Jaw.Stroke.LIFT)) {
            var level = tool.getLevel();
            var tip = pos.relative(intake);
            if (level != null && tip.getY() <= WorkshopCutaway.ceiling() && ChunkView.loaded(level, tip)) {
                var cell = level.getBlockState(tip);
                float t = tool.phase(now, partial);
                if (stroke != Jaw.Stroke.LIFT && cell.is(Blocks.AMETHYST_CLUSTER))
                    state.turns = ease((t - .1f) / .86f);
                else if (stroke == Jaw.Stroke.LIFT && (cell.isAir() || cell.is(Blocks.WATER))) {
                    state.discharge = t;
                    state.turns = 1 - ease((t - .1f) / .9f);
                }
            }
        }
        RunLight pilot = switch (stroke) {
            case DARK -> RunLight.OFF;
            case PARK -> RunLight.IDLE;
            case BLOCKED -> RunLight.BLOCKED;
            case REACH, LIFT -> RunLight.WORK;
        };
        state.hoistLens = pilot.at(now, partial, pos);
    }

    private static float ease(float x) {
        x = Math.clamp(x, 0f, 1f);
        return x * x * (3 - 2 * x);
    }

    static void draw(PoseStack.Pose m, VertexConsumer out, HydroKinetics.State s) {
        int light = s.lightCoords;
        var eye = s.eye;
        float drop = 11.3f * s.turns;
        float foot = -7.76f - drop;
        float catchIn = s.discharge < 0 ? .85f * ease((s.turns - .9f) * 10)
                : .85f + 1.7f * ease(s.discharge * 6) - 2.55f * ease((s.discharge - .75f) * 4);
        for (int sign = -1; sign <= 1; sign += 2) {
            float x = sign * 5.97f;
            shoulder(m, out, s, sign * 6.65f);
            if (s.far && drop == 0) continue;
            if (drop > .04f)
                solid(eye, m, out, light, x - .73f, foot + 1.35f, -1.05f, x + .73f, -5.68f, 1.05f,
                        0xffaec4c7, 0xff6e9099, 0xff28424c);
            solid(eye, m, out, light, x - 1.18f, foot, -1.95f, x + 1.18f, foot + 1.98f, 1.95f,
                    0xffc88550, 0xff905032, 0xff593a32);
            float end = sign * (5.9f - catchIn);
            solid(eye, m, out, light, Math.min(x, end) - .91f, foot - .15f, -1.45f,
                    Math.max(x, end) + .91f, foot + .73f, 1.45f, 0xff749599, 0xff34515e, 0xff1b3440);
            if (!s.close || s.discharge < 0) continue;
            float chip = sign * (3.89f - 1.21f * ease(s.discharge * 6));
            float y = foot + .74f + 4.4f * ease((s.discharge - .64f) / .36f);
            solid(eye, m, out, light, chip - .7f, y, -.83f, chip + .7f, y + 1.74f, .83f,
                    0xffd6ccfb, 0xffb297e1, 0xff674788);
            solid(eye, m, out, light, chip - .44f, y + 1.74f, -.43f, chip + .44f, y + 2.36f, .43f,
                    0xffe2daf9, 0xffb297e1, 0xff8765ba);
        }
    }

    /// Wrap the lens onto the outer cheek. The receiver covers the roof;
    /// a flush light on the wall mount would also sit behind the steel vent.
    private static void shoulder(PoseStack.Pose m, VertexConsumer out, HydroKinetics.State s, float x) {
        var lens = s.hoistLens;
        if (s.pitch == 90) {
            solid(s.eye, m, out, lens.light(s.lightCoords), x - 1.12f, .75f, -4.26f, x + 1.12f, 4.06f, -2.66f,
                    lens.side(), lens.top(), lens.shade());
        } else if (s.pitch == 180) {
            solid(s.eye, m, out, lens.light(s.lightCoords), x - 1.12f, -3.46f, -4.26f, x + 1.12f, -.5f, -2.66f,
                    lens.shade(), lens.side(), lens.top());
        } else {
            solid(s.eye, m, out, s.lightCoords, x - 1.12f, 4.04f, -3.75f, x + 1.12f, 5.46f, -.5f, lens);
        }
    }
}
