package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.research.Technology;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import static io.github.tki_sor.veilmatics.client.TechnologyPlot.*;
import static io.github.tki_sor.veilmatics.client.TechnologyScreen.tr;

/// The preview's tool rail. Hold the actual products for the visible project,
/// not a second catalogue of how equipment is named, made or rendered.
final class ResearchShelf {
    private final ResearchPreview preview;
    private @Nullable Technology topic;
    private List<ItemStack> items = List.of();
    private int x,y,width,top,bottom,pitch,columns,recipeWidth,exampleWidth;
    private ItemStack selected = ItemStack.EMPTY;

    ResearchShelf(ResearchPreview preview) {
        this.preview = preview;
    }

    void hide() { bottom = top = 0; }

    void reset() {
        preview.clearSelection();
        hide();
    }

    private int slot(double u, double v) {
        if (u < x || u >= x+width || v < top || v >= bottom || v < y+16) return -1;
        int column = ((int)u - x) / pitch, row = ((int)v - y - 16) / pitch;
        int index = column + row*columns;
        return column < columns && index < items.size() ? index : -1;
    }

    private boolean recipe(double u, double v) {
        return recipeWidth > 0 && v >= top && v < bottom && v >= y && v < y+15
                && u >= x + width - recipeWidth && u < x + width;
    }

    private boolean example(double u, double v) {
        int end = x + width - recipeWidth;
        return exampleWidth > 0 && v >= top && v < bottom && v >= y && v < y+15
                && u >= end - exampleWidth && u < end;
    }

    boolean click(MouseButtonEvent e) {
        if (topic == null || bottom <= top) return false;
        if (e.isLeftMouse() && example(e.x(),e.y()))
            return TechnologyGuide.demonstrate(selected);
        if (e.isLeftMouse() && recipe(e.x(),e.y()))
            return TechnologyGuide.forItem(selected,topic.id(),true);
        int index = slot(e.x(),e.y());
        if (index < 0) return false;
        var stack = items.get(index);
        if (e.isRightMouse()) return TechnologyGuide.forItem(stack,topic.id(),true);
        if (!e.isLeftMouse()) return false;
        preview.select(topic.id(),stack);
        return true;
    }

    int layout(Technology technology, int left, int py, int w, int clipStart, int clipEnd) {
        if (topic != technology) {
            topic = technology;
            items=java.util.stream.Stream.concat(technology.unlocks().stream(),
                    io.github.tki_sor.veilmatics.research.TechTree.examples(technology.id()).stream())
                    .distinct().map(item->item.getDefaultInstance()).toList();
        }
        x = left;
        y = py;
        width = w;
        // Keep the longest current rack (assembly, seven devices) visible
        // above the fixed action bar even on a 320 x 240 canvas. Use a
        // second row rather than shrinking any hit area below 14 pixels.
        columns = Math.min(items.size(), Math.max(1, width / 14));
        pitch = Math.min(26, width / columns);
        int end = y+16+pitch*((items.size()+columns-1)/columns);
        top = Math.max(clipStart, y);
        bottom = Math.min(clipEnd, end);
        return end+5;
    }

    Fieldbook.@Nullable Symbol draw(GuiGraphicsExtractor g, Font font) {
        if (topic == null || bottom <= top) return null;
        selected = ItemStack.EMPTY;
        int hot = slot(g.mouseX(),g.mouseY());
        Fieldbook.Symbol hover = null;
        for (int i=0;i<items.size();i++) {
            var stack = items.get(i);
            boolean showing = preview.selected(topic.id(),stack);
            if (showing) selected = stack;
            int u=x+i%columns*pitch, v=y+16+i/columns*pitch;
            if (v+pitch <= top || v >= bottom) continue;
            cutout(g,u,v,pitch,showing,i==hot);
            icon(g,stack,u+pitch/2,v+pitch/2-1,Math.min(19,pitch-3));
            if (i == hot) {
                tooltip(g,font,topic,stack,showing);
                hover = new Fieldbook.Symbol(stack,new Rect2i(u,v,pitch,pitch));
            }
        }
        if (y+15 <= top) return hover;
        String open = tr("part_recipe").getString();
        String demo = tr("part_example").getString();
        var operation = TechnologyGuide.example(selected);
        String heading = tr("unlocks").getString();
        String name = selected.isEmpty() ? "" : selected.getHoverName().getString();
        recipeWidth = TechnologyGuide.available() && !selected.isEmpty() ? font.width(open)+17 : 0;
        exampleWidth = operation != null ? font.width(demo)+16 : 0;
        // The equipment name matters more than repeating the section name.
        // On small canvases retain both affordances as separate pictograms.
        if (width - recipeWidth - exampleWidth < Math.min(55,font.width(name))+4) {
            if (recipeWidth > 0) recipeWidth = 17;
            if (exampleWidth > 0) exampleWidth = 16;
        }
        int free = width - recipeWidth - exampleWidth - 4;
        int offset = font.width(heading)+6;
        if (offset + font.width(name) <= free) g.text(font,heading,x,y+3,SOFT,false);
        else offset = 0;
        if (!name.isEmpty() && free > offset+12) {
            if (font.width(name) > free-offset)
                name = font.plainSubstrByWidth(name,free-offset-font.width("…"))+"…";
            g.text(font,name,x+offset,y+3,TEXT,false);
        }
        if (operation != null) {
            int end = x+width-recipeWidth, start = end-exampleWidth;
            boolean on = example(g.mouseX(),g.mouseY());
            int ink = on ? TEXT : COPPER;
            if (on) g.fill(start,y,end,y+15,EDGE);
            for (int i=0;i<5;i++) g.fill(start+4+i,y+3+i,start+5+i,y+12-i,ink);
            if (exampleWidth > 16) g.text(font,demo,start+12,y+3,ink,false);
            if (on) g.setTooltipForNextFrame(tr("part_example_hint",operation),g.mouseX(),g.mouseY());
        }
        if (recipeWidth > 0) {
            int start = x+width-recipeWidth;
            boolean on = recipe(g.mouseX(),g.mouseY());
            int ink = on ? TEXT : MINT;
            if (on) g.fill(start,y,x+width,y+15,EDGE);
            for (int row=0;row<3;row++) for (int col=0;col<3;col++) {
                int u=start+3+3*col,v=y+3+3*row;
                g.fill(u,v,u+2,v+2,ink);
            }
            if (recipeWidth > 17) g.text(font,open,start+14,y+3,ink,false);
            if (on) g.setTooltipForNextFrame(tr("part_recipe_hint",selected.getHoverName()),g.mouseX(),g.mouseY());
        }
        return hover;
    }

    /// A single recessed rail, with a copper stop under the displayed tool.
    private static void cutout(GuiGraphicsExtractor g,int u,int v,int size,boolean selected,boolean hot) {
        int ink = selected ? 0xff3e433b : hot ? EDGE : INK;
        int right=u+size-1, low=v+size-1;
        g.fill(u+1,v,right-1,low,ink);
        g.fill(u,v+2,right,low-2,ink);
        if (selected) {
            g.fill(u,v+1,u+1,v+6,COPPER);
            g.fill(u+1,v,u+6,v+1,COPPER);
            g.fill(right-1,low-6,right,low-1,COPPER);
            g.fill(u+1,low-2,right-1,low,COPPER);
        } else if (hot) g.fill(u+1,low-1,right-1,low,MINT);
    }

    private static void tooltip(GuiGraphicsExtractor g,Font font,Technology tech,ItemStack stack,boolean showing) {
        var id=BuiltInRegistries.ITEM.getKey(stack.getItem());
        Component purpose=tech.description();
        if (id.getNamespace().equals(Veilmatics.MOD_ID)) {
            var key = WorkshopItemTooltips.purpose(stack.getItem());
            if (key == null) key = "tooltip.veilmatics.item."+id.getPath()+".purpose";
            if (Language.getInstance().has(key)) purpose=Component.translatable(key);
        }
        var tip = new ArrayList<Component>();
        tip.add(stack.getHoverName());
        if(!tech.unlocks().contains(stack.getItem()))tip.add(Component.translatable("research_map.veilmatics.related_equipment").withColor(SOFT & 0xffffff));
        tip.addAll(WorkshopNotes.lines(font,purpose,SOFT & 0xffffff,192));
        if (!showing) tip.add(tr("part_show").copy().withColor(COPPER & 0xffffff));
        if (TechnologyGuide.available())
            tip.add(tr("part_recipe_key").copy().withColor(MINT & 0xffffff));
        g.setComponentTooltipForNextFrame(font,tip,g.mouseX(),g.mouseY());
    }
}
