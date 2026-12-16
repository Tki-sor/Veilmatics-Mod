package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.client.WorkshopDock.Button;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.TooltipRenderUtil;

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

    static void tip(GuiGraphicsExtractor g, Button b) {
        // Vanilla pads a tooltip by 12; the workshop sprites have an eight
        // pixel transparent margin and a one-pixel shadow below the frame.
        TooltipRenderUtil.extractTooltipBackground(g, b.x() + 4, b.y() + 4,
                b.w() - 8, b.h() - 9, WorkshopFinish.tooltip(null));
    }
}
