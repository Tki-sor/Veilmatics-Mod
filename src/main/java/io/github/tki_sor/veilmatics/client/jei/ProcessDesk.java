package io.github.tki_sor.veilmatics.client.jei;

import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.runtime.IRecipesGui;
import mezz.jei.common.Internal;
import mezz.jei.common.util.ImmutableRect2i;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.jspecify.annotations.Nullable;

/// World-facing equipment sits on graphite; the coloured engraving is the
/// operation, not a rarity or a machine side. JEI owns all controls and slots.
public enum ProcessDesk {
    CURRENT(0xFF7CD7CC, 0xFF315255),
    WATER(0xFF80C9E9, 0xFF2A4758),
    FORGE(0xFFEEA767, 0xFF624735),
    MILL(0xFFE1BD84, 0xFF584B39),
    MOON(0xFFCAB0F6, 0xFF4A415E);

    private static final int SHADOW = 0xFF091317;
    private static final int FACE = 0xFF101C22;
    private static final int TOP = 0xFF1A2B32;
    private static final int STEEL = 0xFF334549;
    private final int lamp;
    private final int rail;

    ProcessDesk(int lamp, int rail) {
        this.lamp = lamp;
        this.rail = rail;
    }

    /// Never infer ownership from a namespace or from the last screen. Native
    /// categories in mixed lookup results must immediately get their skin back.
    public static @Nullable ProcessDesk current() {
        if (!(Minecraft.getInstance().gui.screen() instanceof IRecipesGui view)) return null;
        return view.getSelectedRecipeCategory().orElse(null) instanceof MachineRecipeCategory ours ? ours.desk() : null;
    }

    public void housing(GuiGraphicsExtractor g, ImmutableRect2i area) {
        int l = area.x(), t = area.y(), r = l + area.width(), b = t + area.height();
        // Copper corners above, dark rolled edge below, no second recipe frame.
        bevel(g, l, t + 1, r, b + 1, 0x99030B0D);
        bevel(g, l, t, r, b, FACE);
        g.fill(l + 2, t, r - 2, t + 1, rail);
        g.fill(l + 2, t + 1, r - 2, t + 16, TOP);
        g.fill(l + 2, t + 16, r - 2, t + 17, SHADOW);
        g.fill(l + 1, t + 1, l + 2, b - 2, STEEL);
        g.fill(l + 2, b - 2, r - 2, b - 1, SHADOW);
        g.fill(l + 3, t + 3, l + 5, t + 14, lamp);
        g.fill(r - 5, t + 3, r - 3, t + 14, lamp);
        for (int i = 0; i < 3; i++) {
            int y = b - 4 - 2 * i;
            g.fill(r - 5 + 2 * i - 4, y, r - 3, y + 1, STEEL);
        }
    }

    public void wing(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        bevel(g,x,y,x+w,y+h,TOP);
        g.fill(x+2, y, x+w-2, y+1, rail);
        g.fill(x+1, y+2, x+2, y+h-2, STEEL);
    }

    public void tab(GuiGraphicsExtractor g, int x, int y, int width, int height, boolean selected) {
        int r = x + width, b = y + height;
        boolean hover = !selected && g.mouseX() >= x && g.mouseX() < r && g.mouseY() >= y && g.mouseY() < b;
        int lift = selected || hover ? 0 : 2;
        bevel(g, x + 1, y + lift, r - 1, b, selected ? TOP : hover ? rail : FACE);
        g.fill(x + 3, y + lift, r - 3, y + lift + 1, selected ? lamp : hover ? lamp : STEEL);
        if (selected) {
            g.fill(x + 1, b - 2, r - 1, b, TOP);
            g.fill(x + 2, y + 2, x + 3, b - 3, rail);
        }
    }

    /// JEI's two sorting stamps have charcoal ink, unlike its bright arrows.
    /// Give only those stamps a pale ceramic insert inside the moving key.
    /// Identity, not position or area, selects the artwork; a resource pack
    /// still draws the actual icon and JEI still depresses the whole stamp.
    public static void sortCap(IDrawable icon, GuiGraphicsExtractor g, int x, int y) {
        if (icon.getWidth() != 16 || icon.getHeight() != 16 || current() == null) return;
        var set = Internal.getTextures();
        if (icon != set.getBookmarksFirst() && icon != set.getCraftableFirst()) return;
        bevel(g, x+1, y+1, x+15, y+15, 0xFFB9C1B8);
        g.fill(x+3, y+1, x+13, y+2, 0xFFECE2C9);
        g.fill(x+3, y+14, x+13, y+15, 0xFF707F7B);
    }

    public void key(GuiGraphicsExtractor g, int x, int y, int width, int height,
                    boolean enabled, boolean hover, boolean pressed) {
        int r = x + width, b = y + height;
        boolean lit = enabled && (hover || pressed);
        bevel(g, x, y, r, b, lit ? rail : enabled ? TOP : FACE);
        g.fill(x + 2, b - 1, r - 2, b, lit ? lamp : enabled ? STEEL : SHADOW);
        if (pressed) g.fill(x + 2, y, r - 2, y + 1, SHADOW);
    }

    /// The numbers stay native. Cut the guide beside them to the actual page
    /// count, so it is never a second progress bar for the underlying process.
    public void index(GuiGraphicsExtractor g, ImmutableRect2i line, int margins, int page, int count) {
        int y = line.y() + line.height() / 2;
        int start = line.x() + 4;
        int room = (line.width() - margins) / 2 - 11;
        if (room < 4 || count < 2) return;
        int end = line.x() + line.width() - 4;
        g.fill(start,y,start+room,y+1,rail);
        g.fill(end-room,y,end,y+1,rail);
        if (count > room / 3 || page < 0 || page >= count) return;
        int gap = Math.min(5,room/count);
        for (int i = 0; i < count; i++) {
            int x = start + gap * i;
            g.fill(x,y-1,x+(page == i ? 2 : 1),y+2,page == i ? lamp : rail);
        }
    }

    private static void bevel(GuiGraphicsExtractor g, int l, int t, int r, int b, int colour) {
        if (r-l < 5 || b-t < 5) return;
        g.fill(l+2,t,r-2,t+1,colour);
        g.fill(l+1,t+1,r-1,t+2,colour);
        g.fill(l,t+2,r,b-2,colour);
        g.fill(l+1,b-2,r-1,b-1,colour);
        g.fill(l+2,b-1,r-2,b,colour);
    }
}
