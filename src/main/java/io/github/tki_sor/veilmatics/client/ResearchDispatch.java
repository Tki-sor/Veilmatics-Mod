package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.TechnologyPlot.*;

import io.github.tki_sor.veilmatics.research.ResearchView;
import io.github.tki_sor.veilmatics.research.TechTree;
import io.github.tki_sor.veilmatics.research.Technology;
import java.util.ArrayDeque;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/// One non-interactive dispatch, not an extra screen. The binding on the
/// ticket is the player's own research key, never a captured mouse click.
final class ResearchDispatch {
    private static final int LIFE = 96, HEIGHT = 32;
    private static final ArrayDeque<ResearchDispatch> tickets = new ArrayDeque<>();
    private static FactorySpace.@Nullable Rect bounds;
    private final String id;
    private final ItemStack symbol;
    private final Component title, release;
    private int first = -1;

    private ResearchDispatch(Technology tech) {
        id = tech.id();
        var items = tech.unlocks();
        var primary = items.stream().filter(item -> item instanceof BlockItem).findFirst().orElse(items.getFirst());
        symbol = primary.getDefaultInstance();
        title = Component.translatable("research_map.veilmatics.breakthrough", tech.title());
        release = items.size() == 1 ? symbol.getHoverName()
                : Component.translatable("research_map.veilmatics.release", symbol.getHoverName(), items.size() - 1);
    }

    private static void append(String id, ResearchView before, ResearchView after) {
        if (id.isEmpty() || before.known(id) || !after.known(id)) return;
        var tech = TechTree.find(id);
        if (tech != null) tickets.addLast(new ResearchDispatch(tech));
    }

    static void receive(ResearchView before, ResearchView after) {
        // Initial syncs and save migrations are not discoveries. A single
        // snapshot may contain the last samples from several parallel benches.
        if (before == ResearchView.EMPTY || before.book().version() != after.book().version()
                || before.project().isEmpty() || !after.known(before.project())
                || Minecraft.getInstance().gui.screen() instanceof TechnologyScreen) return;
        append(before.project(), before, after);
        for (String id : before.queue()) append(id, before, after);
    }

    static void clear() {
        tickets.clear();
        bounds = null;
    }

    static void reserve(FactorySpace space) {
        if (bounds != null) space.reserve(bounds);
    }

    static String shortcut() {
        if (bounds == null || tickets.isEmpty() || Minecraft.getInstance().gui.hud.isHidden()) return "";
        return tickets.getFirst().id;
    }

    static boolean draw(GuiGraphicsExtractor g) {
        bounds = null;
        if (tickets.isEmpty()) return false;
        var mc = Minecraft.getInstance();
        if (mc.gui.screen() instanceof TechnologyScreen) clear();
        if (tickets.isEmpty() || mc.level == null || mc.gui.screen() != null || mc.gui.hud.isHidden()) return false;
        int tick = mc.gui.hud.getGuiTicks();
        var card = tickets.getFirst();
        if (card.first < 0 || tick < card.first) card.first = tick;
        int age = tick - card.first;
        if (age >= LIFE) {
            tickets.removeFirst();
            return false;
        }
        return card.paint(mc, g, age);
    }

    private boolean paint(Minecraft mc, GuiGraphicsExtractor g, int age) {
        var key = Fieldbook.technologyBinding();
        var caption = key.isUnbound() ? Component.empty() : key.getTranslatedKeyMessage();
        int keyWidth = key.isUnbound() ? 0 : Math.clamp(mc.font.width(caption) + 8, 15, 52);
        int width = Math.min(g.guiWidth() - 8, Math.clamp(45 + keyWidth
                + Math.max(mc.font.width(title), mc.font.width(release)), 148, 252));
        var layout = WorkshopDock.current(g.guiWidth(), g.guiHeight());
        var space = FactoryLabels.space(layout, FactoryLabels.jade());
        var box = space.place(g.guiWidth() / 2, 24, width, HEIGHT, 0);
        if (box == null && width > 148) box = space.place(g.guiWidth() / 2, 24, 148, HEIGHT, 0);
        if (box == null) return false;
        bounds = box;
        int x = box.x(), y = box.y(), right = x + box.w();
        boolean still = WorkshopMotion.reduced();
        int travel = still ? 0 : Math.clamp(5 - Math.min(age, LIFE - age), 0, 5);
        int cap = right - 5 - keyWidth;
        g.nextStratum();
        // A stamped unlock tab slots into the left edge of the reader.
        g.fill(x+12,y+2,right,y+30,0xf012232b);
        g.fill(x+16,y+2,right,y+3,EDGE);
        g.fill(x+16,y+29,right,y+30,EDGE);
        int center = x + 16 - Math.min(travel,2);
        cut(g,center,y+16,14,COPPER);
        cut(g,center,y+16,13,PANEL);
        icon(g,symbol,center,y+16,20);
        if (travel == 0) {
            cut(g,x+27,y+26,5,INK);
            check(g,x+27,y+26,MINT);
        }
        int text = x+36-travel;
        WorkshopHud.text(g,title,text,y+6,cap-text-3,MINT);
        WorkshopHud.text(g,release,text,y+18,cap-text-3,TEXT);
        if (keyWidth > 0) {
            g.fill(cap,y+9,right-5,y+23,EDGE);
            g.fill(cap+1,y+10,right-6,y+21,INK);
            int pad = Math.max(3,(keyWidth-mc.font.width(caption))/2);
            WorkshopHud.text(g,caption,cap+pad,y+12,keyWidth-2*pad,COPPER);
        }
        int edge = x + 35;
        int rule = still ? 9 : (right-edge)*(LIFE-age)/LIFE;
        if (rule > 0) g.fill(edge,y+29,edge+rule,y+30,MINT);
        return true;
    }
}
