package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.server.MoonResonatorBlock;
import io.github.tki_sor.veilmatics.server.ResonatorSlide;
import io.github.tki_sor.veilmatics.simulation.CellMotion;
import io.github.tki_sor.veilmatics.simulation.MoonCycle;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;

/// Copper contacts travel from the cartridge return to the delivery stop. The
/// drive keeps any remainder past 40, so each end is hidden under its own cap.
final class ResonanceWorks {
    private ResonanceWorks() {}

    static float position(int current, int steps, float elapsed) {
        float phase = CellMotion.eased(elapsed / PowerWindow.TICKS, 0, 1);
        int length = MoonCycle.RESONANCE_STEPS;
        float index = Math.floorMod(current - steps, length) + phase * steps;
        return 7 - 14 * (index % length) / length;
    }

    static void read(HydroKinetics.State s, ResonatorSlide drive, long now, float partial) {
        int current = drive.getBlockState().getValue(MoonResonatorBlock.PROGRESS);
        var brake = drive.brake();
        boolean blocked = brake == ResonatorSlide.Brake.FRONT || brake == ResonatorSlide.Brake.RETURN;
        s.live = drive.live(now);
        s.show = s.live || blocked || s.close && current != 0;
        if (!s.show) return;
        s.rearStop = brake == ResonatorSlide.Brake.RETURN;
        s.slideLamp = blocked ? RunLight.BLOCKED.at(now, partial, drive.getBlockPos())
                : s.live ? RunLight.WORK.still() : null;
        if (s.close) {
            float age = s.live && !WorkshopMotion.reduced() ? now - drive.advanced() + partial : PowerWindow.TICKS;
            s.contactZ = position(current, s.live ? drive.steps() : 0, age);
        }
    }

    static void draw(PoseStack.Pose pose, VertexConsumer out, HydroKinetics.State s) {
        var eye = s.eye;
        int light = s.lightCoords;
        if (s.slideLamp != null) {
            float stop = s.rearStop ? 6 : -6;
            LiquidMesh.solid(eye, pose, out, light, -2.4f, 6.5f, stop - .77f,
                    2.4f, 7.6f, stop + .77f, s.slideLamp);
        }
        if (!s.close) return;
        float start = Math.max(-5.99f, s.contactZ - 1);
        float end = Math.min(5.99f, s.contactZ + 1);
        if (start >= end) return;
        for (int side = -1; side <= 1; side += 2) {
            float x = side * 5.75f;
            LiquidMesh.solid(eye, pose, out, light, x - 1.34f, 5.5f, start,
                    x + 1.34f, 6.66f, end, 0xffd59860, 0xff9d5737, 0xff5d3831);
            float band = x - side * .53f;
            LiquidMesh.solid(eye, pose, out, light, band - .54f, 6.66f, start,
                    band + .54f, 7.06f, end, s.live ? RunLight.WORK.still() : RunLight.OFF.still());
        }
    }
}
