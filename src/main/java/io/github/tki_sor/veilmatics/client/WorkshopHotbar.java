package io.github.tki_sor.veilmatics.client;

import net.minecraft.client.AttackIndicatorStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import static io.github.tki_sor.veilmatics.client.WorkshopDock.*;

/** The vanilla slot extractor keeps pickup animations, mod decorations and cooldowns intact. */
public final class WorkshopHotbar {
    private static final int EDGE = 0x9677ABBE, CYAN = 0xFF94F5FF;
    private static final int[] DIGITS = {
        0b010_110_010_010_111, 0b111_001_111_100_111, 0b111_001_111_001_111,
        0b101_101_111_001_001, 0b111_100_111_001_111, 0b111_100_111_101_111,
        0b111_001_010_010_010, 0b111_101_111_101_111, 0b111_101_111_001_111
    };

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
        g.fill(x,y,x+182,y+22,0xCF0A192D);
        g.fill(x,y,x+182,y+1,EDGE);
        for (int i=0; i<9; i++) {
            var b = layout.slot(i);
            g.fill(b.x(),y+1,b.x()+19,y+21,b.equals(hover) ? 0xA343829B : 0x76213B51);
        }
        int sx = layout.slot(selected).x();
        g.fill(sx-2,y,sx+22,y+22,0x494AF2FF);
        g.fill(sx,y+1,sx+20,y+21,0x863398AB);
        g.outline(sx-1,y,22,22,CYAN);
        g.fill(sx+5,y,sx+15,y+2,0xFFEFFFFF);
        if (!offhand.isEmpty()) {
            var b = layout.offhand();
            g.fill(b.x(),y,b.x()+22,y+22,0xCE10233A);
            g.outline(b.x(),y,22,22,EDGE);
            renderer.draw(g,b.x()+3,y+3,player,offhand,10);
        }
        for (int i=0; i<9; i++) {
            var b = layout.slot(i);
            renderer.draw(g,b.x()+2,y+3,player,player.getInventory().getItem(i),i+1);
        }
        g.nextStratum();
        for (int i=0; i<9; i++) {
            int left = layout.slot(i).x()+1;
            g.fill(left,y+1,left+5,y+8,0xE0071526);
            for (int p=0; p<15; p++) {
                if ((DIGITS[i] & (1 << (14-p))) == 0) continue;
                int dx = left+1+p%3, dy = y+2+p/3;
                g.fill(dx,dy,dx+1,dy+1,i == selected ? CYAN : 0xFFADCADA);
            }
        }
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
        int ink = WorkshopMode.combat() ? 0xFFFFC267 : 0xFF74F7CF;
        g.fill(x,y,right,y+22,0xE609192B);
        g.fill(x,y,right,y+22,(ink & 0xFFFFFF) | (hot || pressed(b) ? 0x55000000 : 0x19000000));
        g.outline(x,y,b.w(),22,ink);
        g.fill(x,y+5,x+2,y+17,ink);
        WorkshopGlyph.draw(g,b.tool(),x+5,y+4,ink);
        var title = b.tool().caption();
        var key = b.tool().binding().getTranslatedKeyMessage().getString();
        int available = b.w()-25-font.width(title);
        g.text(font,title,x+21,y+7,ink,false);
        if (!key.isBlank() && available > 0) {
            String badge = font.width(key) <= available ? key : "…";
            int left = right-3-font.width(badge);
            g.fill(left-1,y+2,right-2,y+12,0xBE041124);
            g.text(font,badge,left,y+3,0xFFDEEEF7,false);
        }
    }

    private WorkshopHotbar() {}
}
