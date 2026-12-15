package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.client.FactorySpace.Rect;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderHudEvent;

/// One late placement pass for every inspection layer. Submitting a label never
/// changes screen input or claims space before the real HUD has been extracted.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class FactoryLabels {
    private static final int MAX_CANDIDATES = 24;
    private static final List<Note> notes = new ArrayList<>(MAX_CANDIDATES);
    private record Note(int x, int y, int color, Component label, int priority) {}

    private FactoryLabels() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void clear(RenderHudEvent.Pre event) { notes.clear(); }

    public static void submit(GuiGraphicsExtractor g, int x, int y, int color, Component label, int priority) {
        if (x < -8 || y < -8 || x >= g.guiWidth()+8 || y >= g.guiHeight()+8) return;
        int at = notes.size();
        while (at > 0 && priority > notes.get(at-1).priority) --at;
        if (at >= MAX_CANDIDATES) return;
        if (notes.size() == MAX_CANDIDATES) notes.removeLast();
        notes.add(at, new Note(x, y, color, label, priority));
    }

    static FactorySpace space(WorkshopDock.Layout layout, boolean jade) {
        int w = layout.width(), h = layout.height();
        var space = new FactorySpace(w, h);
        // Health can grow upwards with additional hearts, armour, breath and mounts.
        // Keep the selected-item title and actionbar clear too.
        int band = Math.max(60, layout.statusHeight() + 2);
        space.reserve(0, h - 23, w, 23);
        space.reserve(w/2 - 112, h - band, 224, band);
        if (layout.plan()) space.reserve(layout.start(), layout.base(), 182, 24);
        for (var tool : WorkshopDock.VIEW) {
            var b = layout.view(tool);
            if (b != null) space.reserve(b.x(), b.y(), b.w(), b.h());
        }
        WorkshopDock.protectForLabels(space, layout);
        int guide = DemoQuest.left(w);
        if (guide < w) space.reserve(guide, 29, w - guide, 54);
        // Jade is optional. Don't bind its classes, or force it to use another theme.
        if (jade) space.reserve(w/2 - 110, 0, 220, 58);
        return space;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void finish(RenderHudEvent.Post event) {
        if (!WorkshopDock.visible()) return;
        var g = event.getGuiGraphics();
        if (notes.isEmpty() && !FactoryPorts.active()) return;
        int w = g.guiWidth(), h = g.guiHeight();
        var space = space(WorkshopDock.current(w,h), ModList.get().isLoaded("jade"));
        var font = Minecraft.getInstance().font;
        g.nextStratum();
        FactoryPorts.draw(g, space);
        int shown = 0, limit = Math.clamp(w/120, 2, 6);
        for (var note : notes) {
            int width = Math.min(Math.min(w-12, 180), font.width(note.label)+12);
            var panel = space.place(note.x, note.y, width, 14, 8);
            if (panel == null || tooFar(panel, note.x, note.y, note.priority > 10 ? 118 : 72)) continue;
            leader(g,space,panel,note.x,note.y,note.color);
            int x = panel.x(), y = panel.y();
            g.fill(x, y, x + width, y + 14, 0xE50A1821);
            g.fill(x, y + 2, x + 2, y + 12, note.color);
            WorkshopHud.text(g, note.label, x + 6, y + 3, width-10, note.color);
            space.reserve(panel);
            if (++shown >= limit) break;
        }
        notes.clear();
    }

    private static boolean tooFar(Rect box, int x, int y, int max) {
        return x < box.x() - max || x >= box.right() + max || y < box.y() - max || y >= box.bottom() + max;
    }

    /// Rasterise only exposed runs. A target under the hotbar is still identified
    /// by its short leader, but not even the endpoint dot paints over any button.
    static void leader(GuiGraphicsExtractor g, FactorySpace space, Rect panel, int x, int y, int color) {
        int tx = Math.clamp(x, panel.x()+2, panel.right()-3);
        int ty = Math.clamp(y, panel.y()+2, panel.bottom()-3);
        int run = Math.max(Math.abs(x-tx),Math.abs(y-ty));
        if (run < 1 || run > g.guiWidth() + g.guiHeight()) return;
        int ink = 0xAF000000 | (color & 0xffffff);
        boolean first = true;
        int lx = -1, ly = -1;
        for (int i = 0; i <= run; i++) {
            int px = x + (tx-x)*i/run, py = y + (ty-y)*i/run;
            if (!space.visible(px, py)) continue;
            if (first) {
                for (int u = px-1; u <= px+1; u++) for (int v = py-1; v <= py+1; v++) {
                    if (space.visible(u,v)) g.fill(u,v,u+1,v+1,color);
                }
                first = false;
            }
            if (ly == py && lx == px) continue;
            g.fill(px,py,px+1,py+1,ink);
            lx = px;
            ly = py;
        }
    }
}
