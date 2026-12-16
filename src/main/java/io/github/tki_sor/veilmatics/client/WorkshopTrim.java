package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.client.WorkshopDock.Button;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.util.Objects;

/// Shared edge treatment for the B and M rails. The visible face stays
/// inside its original picking rectangle, including on the smallest GUI.
final class WorkshopTrim {
    static final int PANEL = 0xE812232B, FACE = 0xF41B3440, LIFT = 0xF12B4750;
    static final int ACTIVE = 0xF023494B, DEPRESSED = 0xFB10232B;
    static final int CYAN = 0xFF86DDD1, PAPER = 0xFFE1EDE9, COPPER = 0xFFF3BC79;
    static final int MUTED = 0xFF879DA2, ALERT = 0xFFFF997D;

    private WorkshopTrim() {}

    static void plate(GuiGraphicsExtractor g, Button b, int face, int accent) {
        int x = b.x(), y = b.y(), r = x + b.w(), bottom = y + b.h();
        g.fill(x + 1, y + 1, r - 1, bottom - 1, face);
        g.fill(x, y + 2, x + 1, bottom - 2, face);
        g.fill(r - 1, y + 2, r, bottom - 2, face);
        g.fill(x + 2, y, r - 2, y + 1, face == DEPRESSED ? 0xF00B191F : 0xD4557077);
        g.fill(x + 2, bottom - 1, r - 2, bottom, 0xE70B1A20);
        if (accent != 0) {
            int n = Math.min(12, (b.w() - 6) / 2);
            g.fill(x + 3, bottom - 2, x + 3 + n, bottom - 1, accent);
        }
    }

    private static final Identifier PAPER_SPRITE = WorkshopFinish.tooltip(null)
            .withPath(path -> "tooltip/" + path + "_background");
    private static final Identifier RIM_SPRITE = WorkshopFinish.tooltip(null)
            .withPath(path -> "tooltip/" + path + "_frame");
    private static @Nullable Button hovered;
    private static long entered;

    static void hover(@Nullable Button over) {
        if (Objects.equals(over, hovered)) return;
        hovered = over;
        if (over != null) entered = Util.getMillis();
    }

    /// Fade just the backing over 100 ms. Binding text is always fully
    /// legible; an action, an error and a build receipt never wait on this.
    static float paperAlpha(long elapsed, boolean reduced) {
        if (reduced || elapsed >= 100) return 1.0F;
        float left = 1.0F - Math.max(0L, elapsed) / 100.0F;
        return 1.0F - 0.20F * left * left;
    }

    static void tip(GuiGraphicsExtractor g, Button b) {
        float opacity = paperAlpha(Util.getMillis() - entered, WorkshopMotion.reduced());
        // Same two 9-slices and bounds as vanilla: an eight-pixel clear
        // margin surrounds the workshop frame, with one shadow row below.
        int x = b.x() - 8, y = b.y() - 8, w = b.w() + 16, h = b.h() + 15;
        g.blitSprite(GuiPipeline.TEXTURED, PAPER_SPRITE, x, y, w, h, opacity);
        g.blitSprite(GuiPipeline.TEXTURED, RIM_SPRITE, x, y, w, h, opacity);
    }
}
