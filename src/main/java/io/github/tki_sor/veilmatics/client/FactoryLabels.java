package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.client.FactorySpace.Rect;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;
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
    private static final List<Rect> equipment = new ArrayList<>(2);
    private static final int STRIP = 36;
    private record Note(int x, int y, int color, Component label, int priority, boolean meter, int samples) {}

    private static FactorySpace.Focus focus;
    private static boolean hasIdentificationCallback;
    private static @Nullable Rect identification;
    private static @Nullable BlockPos identified;
    private static boolean reported;

    private FactoryLabels() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void clear(RenderHudEvent.Pre event) {
        notes.clear();
        equipment.clear();
        BeltGhost.clearDeck();
        // Jade runs at NORMAL in Post. LOW captions and LOWEST machine overlays
        // only consume measurements from this extraction, never the last world.
        WorkshopNotices.clear(identification,event.getGuiGraphics().guiWidth());
        reported = false;
        identified = null;
        identification = null;
        used = 0;
        focus = FactoryPorts.focus(event.getGuiGraphics());
    }

    // Moving electricity or fluid marks are batched without per-pixel allocations.
    // At most 4096 short trace fragments are accepted in one extraction, shared
    // across all networks. Drop excess distant detail instead of spilling into UI.
    private static final int[] marks = new int[5 * 4096];
    private static int used;

    public static void trace(GuiGraphicsExtractor g, int l, int t, int r, int b, int ink) {
        if (l < 0 || t < 0 || r > g.guiWidth() || b > g.guiHeight() || l >= r || t >= b || used >= marks.length) return;
        marks[used++] = l;
        marks[used++] = t;
        marks[used++] = r;
        marks[used++] = b;
        marks[used++] = ink;
    }

    private static void drawTraces(GuiGraphicsExtractor g, FactorySpace space) {
        for (int i = 0; i < used; i += 5) {
            int l = marks[i], t = marks[i+1], r = marks[i+2], b = marks[i+3];
            if (space.clear(l,t,r,b)) g.fill(l,t,r,b,marks[i+4]);
        }
        used = 0;
    }

    /// Only text avoids the inspected equipment. The path, the pause mark
    /// and their leaders still need to reach the exact blocked outlet.
    static void expose(@Nullable Rect area) {
        if (area != null) equipment.add(area);
    }

    public static void submit(GuiGraphicsExtractor g, int x, int y, int color, Component label, int priority) {
        queue(g, x, y, color, label, priority, false, 0);
    }

    /// Eight completed half-second intervals, oldest in the low nibble. The graph
    /// shares its caption's bounds: an extra sample never covers a second label.
    public static void submitMeter(GuiGraphicsExtractor g, int x, int y, int color, Component label,
                                   int priority, int samples) {
        queue(g, x, y, color, label, priority, true, samples);
    }

    private static void queue(GuiGraphicsExtractor g, int x, int y, int color, Component label,
                              int priority, boolean meter, int samples) {
        if (x < -8 || y < -8 || x >= g.guiWidth()+8 || y >= g.guiHeight()+8) return;
        int at = notes.size();
        while (at > 0 && priority > notes.get(at-1).priority) --at;
        if (at >= MAX_CANDIDATES) return;
        if (notes.size() == MAX_CANDIDATES) notes.removeLast();
        notes.add(at, new Note(x, y, color, label, priority, meter, samples));
    }

    static boolean jade() { return ModList.get().isLoaded("jade"); }

    static void identificationAvailable() { hasIdentificationCallback = true; }

    static void identification(Rect bounds, @Nullable BlockPos pos, boolean signalVisible) {
        identification = bounds;
        reported = signalVisible;
        identified = pos == null ? null : pos.immutable();
    }

    static boolean reports(BlockPos pos) {
        return reported && identifies(pos);
    }

    static boolean identifies(@Nullable BlockPos pos) {
        return pos != null && pos.equals(identified);
    }

    static FactorySpace.Header header(int width) {
        return new FactorySpace.Header(width, identification != null || !hasIdentificationCallback && jade(),
                focus, identification, WorkshopNotices.badges());
    }

    static FactorySpace space(WorkshopDock.Layout layout, boolean jade) {
        int w = layout.width(), h = layout.height();
        var space = new FactorySpace(w, h);
        // Health can grow upwards with additional hearts, armour, breath and mounts.
        // Keep the selected-item title and actionbar clear too.
        int band = Math.max(60, layout.statusHeight() + 2);
        space.reserve(0, h - 23, w, 23);
        space.reserve(w/2 - 112, h - band, 224, band);
        for (var tool : WorkshopDock.VIEW) {
            var b = layout.view(tool);
            if (b != null) space.reserve(b.x(), b.y(), b.w(), b.h());
        }
        WorkshopDock.protectForLabels(space, layout);
        int guide = DemoQuest.left(w);
        // Effect rows still move the guide when Jade isn't installed.
        var header = jade ? header(w) : new FactorySpace.Header(w, false, focus, null, WorkshopNotices.badges());
        if (guide < w) {
            int height = DemoQuest.height(w);
            space.reserve(guide, header.guideY(guide), w - guide, height);
        }
        WorkshopNotices.reserve(space);
        ResearchDispatch.reserve(space);
        if (header.measured() != null) space.reserve(header.measured());
        else if (header.jade()) space.reserve(header.left(), 0, header.span(), 58);
        return space;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void finish(RenderHudEvent.Post event) {
        if (used == 0 && notes.isEmpty() && !FactoryPorts.active() && !BeltGhost.shown()
                && !ModulePlanner.active() && !SupplyDial.active()) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.gui.screen() != null || mc.gui.hud.isHidden()) return;
        var g = event.getGuiGraphics();
        int w = g.guiWidth(), h = g.guiHeight();
        var space = space(WorkshopDock.current(w,h), jade());
        var font = Minecraft.getInstance().font;
        g.nextStratum();
        if (WorkshopDock.visible() && ModulePlanner.active()) ModuleCaption.draw(g, space);
        if (BeltGhost.shown()) BeltGhost.legend(g, space);
        if (WorkshopDock.visible()) FactoryPorts.draw(g, space);
        if (SupplyDial.active()) SupplyDial.draw(g, space);
        int shown = 0, limit = Math.clamp(w/120, 2, 6);
        for (var note : notes) {
            int width = Math.min(Math.min(w-12, 180), font.width(note.label)+12);
            boolean meter = note.meter && width + STRIP <= w - 12;
            int reach = note.priority > 10 ? 118 : 72;
            int mark = space.mark();
            for (int i = 0; i < equipment.size(); i++) space.reserve(equipment.get(i));
            var panel = space.place(note.x, note.y, meter ? width + STRIP : width, 14, 8);
            if (meter && (panel == null || tooFar(panel, note.x, note.y, reach))) {
                // Keep the reading even if the trace itself cannot fit.
                panel = space.place(note.x, note.y, width, 14, 8);
                meter = false;
            }
            space.rollback(mark);
            if (panel == null || tooFar(panel, note.x, note.y, reach)) continue;
            leader(g,space,panel,note.x,note.y,note.color);
            int x = panel.x(), y = panel.y();
            g.fill(x, y, x + panel.w(), y + 14, WorkshopTrim.PANEL);
            g.fill(x, y + 2, x + 2, y + 12, note.color);
            WorkshopHud.text(g, note.label, x + 6, y + 3, width-10, note.color);
            if (meter) {
                // One GUI unit per hand-off above a shared baseline. Never
                // rescale the y-axis when a line empties or a new peak arrives.
                for (int i = 0; i < 8; i++) {
                    int left = x + width + 4 * i;
                    int value = Math.min(10, (note.samples >>> (4 * i)) & 15);
                    g.fill(left, y+11, left+3, y+12, 0xFF506D78);
                    if (value != 0) g.fill(left, y+11-value, left+3, y+11, note.color);
                }
            }
            space.reserve(panel);
            if (++shown >= limit) break;
        }
        notes.clear();
        drawTraces(g,space);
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
