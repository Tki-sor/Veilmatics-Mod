package io.github.tki_sor.veilmatics.client;

import net.minecraft.client.AttackIndicatorStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import static io.github.tki_sor.veilmatics.client.WorkshopDock.*;

/** The vanilla slot extractor keeps pickup animations, mod decorations and cooldowns intact. */
public final class WorkshopHotbar {
    @FunctionalInterface
    public interface SlotRenderer {
        void draw(GuiGraphicsExtractor graphics, int x, int y, Player player, ItemStack stack, int seed);
    }

    public static boolean draw(GuiGraphicsExtractor g, Player player, SlotRenderer renderer) {
        if (!visible() || player == null || player.isSpectator()) return false;
        var mc = Minecraft.getInstance();
        var layout = new Layout(g.guiWidth(),g.guiHeight(),CameraController.planning());
        var offhand = player.getOffhandItem();
        var hover = layout.hotbar(CameraController.cursorX(),CameraController.cursorY(),!offhand.isEmpty());
        int selected = player.getInventory().getSelectedSlot();
        int y = layout.height()-22;
        int x = layout.start();
        g.blitSprite(GuiPipeline.TEXTURED, WorkshopFinish.RACK, x, y, 182, 22);
        if (hover != null && hover.slot() >= 0 && hover.slot() != selected)
            g.fill(hover.x() + 1, y + 1, hover.x() + 19, y + 21, 0x4a7dbfbc);
        int sx = layout.slot(selected).x();
        g.blitSprite(GuiPipeline.TEXTURED, WorkshopFinish.COLLAR, sx - 2, y - 1, 24, 23);
        if (!offhand.isEmpty()) {
            var b = layout.offhand();
            g.blitSprite(GuiPipeline.TEXTURED, WorkshopFinish.POCKET, b.x(), y, 22, 22);
            renderer.draw(g,b.x()+3,y+3,player,offhand,10);
        }
        for (int i=0; i<9; i++) {
            var b = layout.slot(i);
            renderer.draw(g,b.x()+2,y+3,player,player.getInventory().getItem(i),i+1);
        }
        g.nextStratum();
        // The nine index glyphs are one atlas draw, not a rectangle per pixel.
        g.blitSprite(GuiPipeline.TEXTURED, WorkshopFinish.NUMBERS, x + 1, y + 1, 180, 7);
        g.blitSprite(GuiPipeline.TEXTURED, WorkshopFinish.SELECTED_NUMBER, 180, 7,
                20 * selected, 0, sx, y + 1, 20, 7);
        var stance = layout.stance();
        drawStance(g,stance,stance.equals(hover));
        // The workshop hides the crosshair. Keep its recharge feedback on the mode button.
        float charge = player.getAttackStrengthScale(0);
        if (charge < 1 && mc.options.attackIndicator().get() != AttackIndicatorStatus.OFF) {
            int left = stance.x()+2;
            g.fill(left,y+19,left+57,y+21,0xFF051222);
            g.fill(left,y+19,left+(int)(57*charge),y+21,0xFFFFBF63);
        }
        return true;
    }

    private static void drawStance(GuiGraphicsExtractor g, Button b, boolean hot) {
        var font = Minecraft.getInstance().font;
        int x = b.x(), y = b.y(), right = x+b.w();
        int ink = WorkshopMode.combat() ? 0xffffbd76 : 0xff86d9cd;
        g.fill(x,y,right,y+22,0xf012232b);
        g.fill(x,y,right,y+22,(ink & 0xFFFFFF) | (hot || pressed(b) ? 0x44000000 : 0x0f000000));
        g.outline(x,y,b.w(),22,hot || pressed(b) ? ink : 0xff557781);
        g.fill(x,y+5,x+2,y+17,ink);
        WorkshopGlyph.draw(g,b.tool(),x+5,y+4,ink);
        var title = b.tool().caption();
        var key = b.tool().binding().getTranslatedKeyMessage().getString();
        int available = b.w()-25-font.width(title);
        g.text(font,title,x+21,y+7,ink,false);
        if (!key.isBlank() && available > 0) {
            String badge = font.width(key) <= available ? key : "…";
            int left = right-3-font.width(badge);
            g.fill(left-1,y+2,right-2,y+12,0xe610232b);
            g.text(font,badge,left,y+3,0xFFDEEEF7,false);
        }
    }

    private WorkshopHotbar() {}
}
