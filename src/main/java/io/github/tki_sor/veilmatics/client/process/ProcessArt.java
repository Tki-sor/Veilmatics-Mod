package io.github.tki_sor.veilmatics.client.process;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/// Shared drawing primitives for the industrial cutaways and their live counterparts.
/// Text uses GUI coordinates, never physical pixels or a second GUI scale.
public final class ProcessArt {
    public static final int PAPER = 0xFFF5E6C2, SILVER = 0xFFB6CACE, MINT = 0xFF76E3CE,
            GOLD = 0xFFF8B668, WATER = 0xFF82D8F2, INK = 0xFF0D1920, RED = 0xFFFF9274;
    private static final Identifier PARTS = texture("parts");

    private ProcessArt() {}

    public static Identifier texture(String name) {
        return Identifier.fromNamespaceAndPath("veilmatics", "textures/gui/process/" + name + ".png");
    }

    public static void background(GuiGraphicsExtractor g, Identifier sheet) {
        g.blit(GuiPipeline.TEXTURED, sheet, 0, 0, 0, 0, 204, 122, 204, 122);
    }

    public static void text(GuiGraphicsExtractor g, Component label, int centerX, int y, int room, int color) {
        var font = Minecraft.getInstance().font;
        int width = font.width(label);
        if (width <= 0 || room < 1) return;
        if (width <= room) {
            g.text(font, label, centerX - width / 2, y, color, false);
            return;
        }
        float scale = (float) room / width;
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(centerX - room * .5f, y + .5f * font.lineHeight * (1 - scale));
        pose.scale(scale, scale);
        g.text(font, label, 0, 0, color, false);
        pose.popMatrix();
    }

    public static void sprite(GuiGraphicsExtractor g, int x, int y, int u, int v, int width, int height) {
        g.blit(GuiPipeline.TEXTURED, PARTS, x, y, u, v, width, height, 256, 256);
    }

    public static void meterGlass(GuiGraphicsExtractor g, int x, int y, int height) {
        g.fill(x + 1, y, x + 2, y + height, 0x61CFE7EE);
        g.fill(x + 2, y + 1, x + 5, y + 4, 0x54EDFFFF);
        g.fill(x + 11, y, x + 13, y + height, 0x55172637);
        for (int i = 1; i <= 4; i++) {
            int row = y + Math.ceilDiv(height * i, 4) - 1;
            g.fill(x + (i % 2 == 0 ? 9 : 11), row, x + 14, row + 1, 0xC6DDF2FE);
        }
    }
}
