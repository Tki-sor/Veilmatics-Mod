package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;

import io.github.tki_sor.veilmatics.simulation.AssemblyClock;
import io.github.tki_sor.veilmatics.simulation.FittingMotion;
import io.github.tki_sor.veilmatics.simulation.OutfeedTrial;
import io.github.tki_sor.veilmatics.simulation.TrayRun;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/// Cutaway, in integer GUI pixels. Each pickup makes two unloaded/loaded
/// trips per cycle, even on the slower cold-press demonstration. The powered
/// clamp and ram run at their own speeds, not in slow motion while waiting.
final class TrayCutaway {
    private static final int STEEL = 0xFF577081, SHADOW = 0xFF243E46, BRASS = 0xFFC57746;
    private static final int SET = 0x3d; // N N / PSP
    private static final int WINDOW = AssemblyClock.cycleTicks(true);

    private TrayCutaway() {}

    static void draw(GuiGraphicsExtractor g, TrayRun line, float phase) {
        double tick = phase * line.periodTicks();
        int interval = line.periodTicks() / 2;
        approach(g, (tick % interval) / interval, true);
        approach(g, phase, false);
        if (line.rotary()) rotor(g, tick % interval, interval);
        else if (line.usesArm()) arm(g, tick % interval, interval);
        else {
            g.fill(42, 61, 66, 68, INK);
            g.fill(43, 21, 63, 41, 0x88233135);
            g.fill(43, 40, 63, 41, MINT);
            plate(g, 28 + (int) (44 * (tick % interval) / interval), 54);
        }

        var tool = line.flight(phase);
        if (line.paired()) {
            if (tool.aligning()) {
                double t = tool.locator();
                int gap = 11 - Math.round(5 * smooth((float) Math.min(t * 3, (1 - t) * 5)));
                jaw(g, 92 - gap - 5);
                jaw(g, 92 + gap);
                int travel = Math.round(37 * smooth((float) ((t - .8) * 5)));
                mix(g, 92 + travel, 56);
            } else {
                jaw(g, 76);
                jaw(g, 103);
            }
        } else {
            g.fill(74, 42, 111, 74, 0xFF11212A);
            g.fill(82, 21, 102, 41, 0x88233135);
            lane(g, tick / WINDOW);
            if (tool.aligning()) mix(g, 132, 57);
        }

        if (tool.stamping()) {
            if (tool.die() < .86) mix(g, 132, 57);
            else finished(g, 132, 58);
        }
        // The previous order exits as soon as the press releases. No
        // moving goods remain on a stopped slide during a long wait.
        double sent = (tick + 2 * line.periodTicks() - 2 * WINDOW) % line.periodTicks();
        if (line.outlet() == TrayRun.Outlet.SPLIT) {
            fork(g, sent);
        } else if (sent < 8) {
            int first = 144 + (int) (sent * 4);
            finished(g, first, 57);
            if (!line.toBelt()) finished(g, first, 53);
        }
        if (line.toBelt() && sent < AssemblyClock.STEP_TICKS + 8) {
            // The second tray waits on the paid slide until the next dispatch.
            double release = Math.max(0, sent - AssemblyClock.STEP_TICKS);
            finished(g, 144 + (int) (release * 4), 53 + (int) Math.min(release, 4));
        }
        var paid = tool.stamping() ? .5 + .5 * tool.die()
                : !line.paired() && tool.aligning() ? .5 * tool.locator() : 0;
        var head = FittingMotion.sample(SET, (float) paid, line.paired() ? .5F : 0F, (float) sent / 5, -1);
        int x = 132 + Math.round(head.x() * 1.5F);
        int y = 48 + Math.round(head.depth() * 7);
        g.fill(x - 4, 46, x + 4, y + 1, STEEL);
        g.fill(x - 2, 46, x, y + 1, SILVER);
        g.fill(x - 8, y, x + 8, y + 5, INK);
        g.fill(x - 7, y, x + 7, y + 3, BRASS);
        g.fill(x - 7, y, x + 7, y + 1, GOLD);
        g.fill(x - 5, y + 3, x + 5, y + 4, SILVER);
        light(g, 92, line.paired() && tool.aligning());
        light(g, 132, tool.stamping() || !line.paired() && tool.aligning());
    }

    private static void fork(GuiGraphicsExtractor g, double sent) {
        g.fill(146, 45, 179, 65, INK);
        g.fill(146, 51, 159, 59, SHADOW);
        g.fill(154, 47, 160, 63, STEEL);
        g.fill(157, 47, 178, 52, SHADOW);
        g.fill(157, 58, 178, 63, SHADOW);
        g.fill(160, 46, 178, 47, MINT);
        g.fill(160, 63, 178, 64, GOLD);
        if (sent < OutfeedTrial.STROKE) {
            float phase = (float) sent / OutfeedTrial.STROKE;
            int x = 145 + Math.round(28 * phase);
            int d = Math.round(4 * smooth((phase - .24F) * 2));
            finished(g, x, 51 - d);
            finished(g, x, 56 + d);
        }
    }

    static void destination(GuiGraphicsExtractor g, TrayRun.Outlet outlet, int ink) {
        if (outlet == TrayRun.Outlet.SPLIT) {
            g.fill(156, 78, 162, 81, STEEL);
            g.fill(161, 74, 163, 85, SILVER);
            g.fill(163, 74, 168, 77, MINT);
            g.fill(163, 82, 168, 85, GOLD);
        } else if (outlet == TrayRun.Outlet.BELT) {
            g.fill(156, 79, 168, 84, INK);
            g.fill(156, 79, 168, 80, ink);
            for (int x = 157; x <= 165; x += 4) {
                g.fill(x, 81, x + 2, 83, STEEL);
                g.fill(x, 81, x + 2, 82, SILVER);
            }
            finished(g, 162, 74);
        } else {
            g.fill(156, 74, 168, 85, INK);
            g.fill(157, 75, 167, 84, STEEL);
            g.fill(158, 77, 166, 83, SHADOW);
            g.fill(158, 75, 166, 76, SILVER);
            g.fill(159, 81, 165, 82, ink);
            g.fill(160, 76, 164, 78, BRASS);
            g.fill(160, 76, 164, 77, GOLD);
        }
        g.fill(156, 87, 199, 88, ink);
    }

    private static void light(GuiGraphicsExtractor g, int x, boolean working) {
        g.fill(x - 8, 68, x + 8, 70, working ? MINT : SHADOW);
    }

    private static float smooth(float x) {
        x = Math.clamp(x, 0F, 1F);
        return x * x * (3 - 2 * x);
    }

    private static void jaw(GuiGraphicsExtractor g, int x) {
        g.fill(x, 52, x + 4, 62, INK);
        g.fill(x, 52, x + 3, 61, STEEL);
        g.fill(x, 52, x + 1, 61, SILVER);
        g.fill(x, 52, x + 3, 54, GOLD);
    }

    private static void plate(GuiGraphicsExtractor g, int x, int y) {
        g.fill(x - 4, y, x + 4, y + 3, STEEL);
        g.fill(x - 4, y, x + 4, y + 1, SILVER);
    }

    private static void finished(GuiGraphicsExtractor g, int x, int y) {
        g.fill(x - 5, y, x + 5, y + 4, SHADOW);
        g.fill(x - 5, y, x + 5, y + 1, SILVER);
        g.fill(x - 4, y + 1, x + 4, y + 3, STEEL);
        g.fill(x - 2, y + 2, x + 2, y + 3, MINT);
    }

    private static void mix(GuiGraphicsExtractor g, int x, int y) {
        for (int u = x - 6; u <= x + 2; u += 8) {
            g.fill(u, y, u + 4, y + 3, BRASS);
            g.fill(u, y, u + 4, y + 1, GOLD);
            g.fill(u, y + 3, u + 4, y + 5, SILVER);
        }
        g.fill(x - 1, y + 2, x + 1, y + 5, PAPER);
    }

    private static void lane(GuiGraphicsExtractor g, double t) {
        g.fill(74, 53, 115, 62, INK);
        g.fill(74, 54, 115, 60, SHADOW);
        for (int x = 75 + (int) (t * 12) % 6; x < 114; x += 6) g.fill(x, 55, x + 1, 60, STEEL);
    }

    private static void approach(GuiGraphicsExtractor g, double fraction, boolean copper) {
        // Centreline lengths of the two paths around the upper legend.
        int d = Math.min(67, (int) (fraction * 68));
        int x = 24 + Math.min(47, d), y = 79 - Math.max(0, d - 47);
        if (copper) {
            x = 24 + Math.min(d, 15) + Math.clamp(d - 26, 0, 32);
            y = 31 + Math.clamp(d - 15, 0, 11) + Math.max(0, d - 58);
        }
        g.fill(x - 1, y - 1, x + 2, y + 2, copper ? BRASS : STEEL);
        g.fill(x - 1, y - 1, x + 2, y, copper ? GOLD : SILVER);
    }

    /// Both jaws share one axis. The empty jaw comes back below the
    /// working jaw in the same ten ticks; it never carries a second sheet.
    private static void rotor(GuiGraphicsExtractor g, double tick, int interval) {
        int swing = AssemblyClock.armTicks(true);
        double age = tick - interval + swing;
        float t = smooth((float) (age / swing));
        int dx = Math.round(18 * (float) Math.cos(Math.PI * t));
        int dy = Math.round(8 * (float) Math.sin(Math.PI * t));
        link(g, 52 + dx, 54 + dy, 52 - dx, 54 - dy);
        grip(g, 52 + dx, 54 + dy, 6, MINT);
        grip(g, 52 - dx, 54 - dy, age < 0 ? 6 : 4, GOLD);
        g.fill(48, 50, 56, 58, INK);
        g.fill(49, 51, 55, 57, BRASS);
        g.fill(50, 51, 54, 52, GOLD);
        g.fill(51, 53, 53, 55, PAPER);
        if (age >= 0) plate(g, 52 - dx, 54 - dy);
        else if (age > -7) plate(g, 34 + (int) age, 54);
    }

    private static void grip(GuiGraphicsExtractor g, int x, int y, int gap, int color) {
        g.fill(x - gap, y - 2, x + gap, y, STEEL);
        for (int j = x - gap; j <= x + gap; j += 2 * gap)
            g.fill(j - 1, y - 2, j + 1, y + 3, color);
    }

    private static void arm(GuiGraphicsExtractor g, double t, int interval) {
        int swing = AssemblyClock.ARM_HALF_TICKS;
        boolean loaded = t >= interval - swing;
        float position = loaded ? smooth((float) ((t - interval + swing) / swing))
                : 1 - smooth((float) (t / swing));
        int x = 34 + Math.round(36 * position);
        int y = 50 - Math.round(5 * (float) Math.sin(Math.PI * position));
        int elbow = 51 + (x - 51) / 2;
        link(g, 53, 61, elbow, 46);
        link(g, elbow, 46, x, y);
        g.fill(elbow - 3, 44, elbow + 3, 48, BRASS);
        g.fill(elbow - 2, 43, elbow + 2, 49, BRASS);
        g.fill(elbow - 1, 45, elbow + 1, 47, PAPER);
        g.fill(x - 3, y, x + 3, y + 3, SILVER);
        grip(g, x, y + 4, loaded ? 4 : 6, GOLD);
        if (loaded) plate(g, x, y + 4);
        else if (t > interval - swing - 7) plate(g, 34 - (int) (interval - swing - t), 54);
    }

    private static void link(GuiGraphicsExtractor g, int x, int y, int u, int v) {
        int width = (int) Math.round(Math.hypot(u - x, v - y));
        if (width < 1) return;
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(x, y);
        pose.rotate((float) Math.atan2(v - y, u - x));
        g.fill(0, -1, width, 2, STEEL);
        g.fill(0, -2, width, -1, SILVER);
        pose.popMatrix();
    }
}
