package io.github.tki_sor.veilmatics.client.jei;

import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.resources.Identifier;

/// These small pieces share a texture sheet. The JEI widget owns the clock,
/// including pauses and rewind; no sprite depends on system time.
final class BenchMotion {
    private static final Identifier SHEET = ProcessArt.texture("bench_motion");

    private BenchMotion() {}

    static void part(GuiGraphicsExtractor g, int x, int y, int u, int v, int w, int h) {
        g.blit(GuiPipeline.TEXTURED, SHEET, x, y, u, v, w, h, 256, 160);
    }

    static void head(GuiGraphicsExtractor g, int left, int y, int width, float phase, int color) {
        int x = left + Math.round((width - 1) * phase);
        g.fill(left, y, x + 1, y + 1, color);
        g.fill(x - 2, y - 4, x + 3, y + 4, ProcessArt.INK);
        g.fill(x - 1, y - 3, x + 2, y + 3, color);
        g.fill(x - 1, y - 3, x + 2, y - 2, ProcessArt.PAPER);
    }
}
