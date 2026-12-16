package io.github.tki_sor.veilmatics.client;

import net.minecraft.core.BlockPos;
import net.minecraft.util.LightCoordsUtil;

/// Pigment and local face light for an existing gauge, lens or mechanical
/// stop. A machine owns the meaning and geometry. No scene list, block light,
/// overlay, timer, tick listener or additional draw pass lives here.
enum RunLight {
    OFF(0xff354952, 0xff243840, 0xff14272e, 0),
    IDLE(0xff628c8e, 0xff406469, 0xff263f47, 3),
    WORK(0xff98e8d9, 0xff47b9ad, 0xff245c65, 10),
    FULL(0xffe4be82, 0xffbd854d, 0xff6f4935, 6),
    BLOCKED(0xffecae62, 0xffbf703b, 0xff6b3b2c, 9);

    record Lens(int top, int side, int shade, int emission) {
        int light(int worldLight) {
            return emission == 0 ? worldLight : LightCoordsUtil.lightCoordsWithEmission(worldLight, emission);
        }
    }

    private final Lens fixed;
    RunLight(int top, int side, int shade, int emission) {
        fixed = new Lens(top, side, shade, emission);
    }

    Lens still() { return fixed; }

    /// Sample during state extraction, not inside a deferred vertex writer.
    /// The amber lip stays visible at the trough. Neighboring chutes never
    /// pulse in lockstep. Held or unpowered parts must not use this signal.
    Lens at(long tick, float partial, BlockPos pos) {
        if (this != BLOCKED || WorkshopMotion.reduced()) return fixed;
        long phase = tick + pos.getX() * 17L + pos.getY() * 37L + pos.getZ() * 29L;
        int frame = ((int) phase << 1) + (partial >= .5f ? 1 : 0);
        return Amber.CYCLE[frame & 127];
    }

    private static final class Amber {
        static final Lens[] CYCLE = cycle();

        private static Lens[] cycle() {
            var values = new Lens[128];
            for (int i = 0; i <= 64; i++) {
                float t = i / 64f;
                float k = t * t * (3 - 2 * t);
                values[i] = new Lens(tone(0xffca864d, 0xffffc679, k),
                        tone(0xffa85c34, 0xffd88543, k), 0xff6b3b2c, 9);
                if (i > 0 && i < 64) values[128 - i] = values[i];
            }
            return values;
        }

        private static int tone(int from, int to, float k) {
            int rgb = 0xff000000;
            for (int b = 0; b < 24; b += 8) {
                int a = (from >>> b) & 255;
                int z = (to >>> b) & 255;
                rgb |= (a + Math.round((z - a) * k)) << b;
            }
            return rgb;
        }
    }
}
