package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.BlueprintMenu;
import io.github.tki_sor.veilmatics.server.ModuleShelf;
import io.github.tki_sor.veilmatics.server.ModuleShelf.Card;
import io.github.tki_sor.veilmatics.simulation.ModulePlot;
import java.util.ArrayList;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

/// Full-size local proof on the left and the visitor's own six pockets on the
/// right. A filled pocket is never a valid destination. Publishing requires
/// an explicit second, separate press after the public-copy notice appears.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class BlueprintScreen extends AbstractContainerScreen<BlueprintMenu> implements WorkshopSurface {
    private static final int WIDTH = 300, HEIGHT = 214;
    private static final int ACTION = 6, REMOVE = 7, CLOSE = 8;
    private static final int INK = 0xff12232b, LIP = 0xff395764, FACE = 0xff1b3440, HOT = 0xff264753;
    private static final int TEXT = 0xffecf4f1, PALE = 0xffa1bac0, TEAL = 0xff7ae9cf;
    private static final int GOLD = 0xffffbe71, ALERT = 0xffff9273, QUIET = 0xff70868e;
    private int selected, pressed = -1, armed = -1, ticks;
    private boolean sent;

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.MENU_SCREEN,BlueprintMenu.ID,
                () -> (MenuScreens.ScreenConstructor<BlueprintMenu,BlueprintScreen>) BlueprintScreen::new);
    }

    public BlueprintScreen(BlueprintMenu menu, Inventory inventory, Component title) {
        super(menu,inventory,title,WIDTH,HEIGHT);
        for (int i=0; i<ModuleShelf.SLOTS; i++) {
            var page = menu.card(i);
            if (menu.mounted() != null ? page == null : page != null && !page.damaged()) {
                selected = i;
                break;
            }
        }
    }

    private static Component word(String id, Object... values) {
        return Component.translatable("blueprint.veilmatics." + id,values);
    }

    private int button() {
        return (menu.mounted() == null ? BlueprintMenu.POST : BlueprintMenu.COPY) + selected;
    }

    private int hit(double px, double py) {
        int x = (int)Math.floor(px)-leftPos, y = (int)Math.floor(py)-topPos;
        if (x >= 278 && x < 299 && y >= 2 && y < 22) return CLOSE;
        if (x >= 151 && x < 292 && y >= 41 && y < 155 && (y-41)%19 < 18) return (y-41)/19;
        if (y >= 184 && y < 206) {
            if (x >= 8 && x < 95 && menu.permits(BlueprintMenu.REMOVE)) return REMOVE;
            if (x >= 99 && x < 292 && menu.permits(button())) return ACTION;
        }
        return -1;
    }

    @Override protected void init() {
        super.init();
        pressed = armed = -1;
    }

    @Override protected void containerTick() {
        super.containerTick();
        if (armed >= 0 && --ticks <= 0) armed = -1;
    }

    private void select(int key) {
        if (key == CLOSE) { onClose(); return; }
        if (key < 0 || sent) return;
        if (key < ModuleShelf.SLOTS) {
            selected = key;
            armed = -1;
            return;
        }
        int code = key == REMOVE ? BlueprintMenu.REMOVE : button();
        if (!menu.permits(code)) return;
        if (code == BlueprintMenu.REMOVE || code < BlueprintMenu.COPY) {
            if (armed != code) {
                armed = code;
                ticks = 100;
                return;
            }
        }
        if (minecraft.gameMode == null) return;
        sent = true;
        minecraft.gameMode.handleInventoryButtonClick(menu.containerId,code);
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
        pressed = -1;
        if (event.isRightMouse() && armed >= 0) {
            armed = -1;
            return true;
        }
        if (!event.isLeftMouse()) return true;
        int key = hit(event.x(),event.y());
        if (key < 0) armed = -1;
        else if (!twice || armed < 0) pressed = key;
        return true;
    }

    @Override public boolean mouseReleased(MouseButtonEvent event) {
        int key = pressed;
        pressed = -1;
        if (event.isLeftMouse() && key >= 0 && key == hit(event.x(),event.y())) select(key);
        return true;
    }

    @Override public boolean keyPressed(KeyEvent event) {
        if (event.key() == InputConstants.KEY_ESCAPE && armed >= 0) { armed = -1; return true; }
        switch (event.key()) {
            case InputConstants.KEY_UP -> select((selected+ModuleShelf.SLOTS-1)%ModuleShelf.SLOTS);
            case InputConstants.KEY_DOWN -> select((selected+1)%ModuleShelf.SLOTS);
            case InputConstants.KEY_RETURN -> {
                if (!event.repeat() && armed != BlueprintMenu.REMOVE) select(ACTION);
            }
            default -> { return super.keyPressed(event); }
        }
        return true;
    }

    private void button(GuiGraphicsExtractor g, int x, int w, int code, boolean hover, Component msg) {
        int y = topPos+184;
        boolean active = !sent && menu.permits(code), held = active && armed == code;
        int hue = !active ? QUIET : code == BlueprintMenu.REMOVE ? ALERT : held ? GOLD : TEAL;
        g.fill(x,y,x+w,y+22,active && hover ? HOT : FACE);
        g.fill(x,y+20,x+w,y+22,active ? hue : LIP);
        if (active && pressed == (code == BlueprintMenu.REMOVE ? REMOVE : ACTION))
            g.fill(x+1,y+1,x+w-1,y+20,INK);
        int size = Math.min(w-6,font.width(msg));
        WorkshopHud.text(g,msg,x+(w-size)/2,y+6,w-6,hue);
    }

    private void paper(GuiGraphicsExtractor g, int x, int y, @Nullable Card card) {
        g.fill(x,y,x+136,y+113,0xff132d43);
        for (int u=7; u<135; u+=9) g.fill(x+u,y+1,x+u+1,y+112,0xff18394f);
        for (int v=7; v<112; v+=9) g.fill(x+1,y+v,x+135,y+v+1,0xff18394f);
        g.outline(x,y,136,113,0xff315977);
        g.fill(x+58,y-1,x+78,y+2,GOLD);
        if (card == null || card.damaged()) {
            WorkshopHud.text(g,card == null ? word("blank") : ModulePlanner.text("shelf.broken"),x+8,y+51,120,PALE);
            return;
        }
        int pitch = Math.min(10,Math.min(124/card.width(),78/card.depth()));
        int left = x+(136-pitch*card.width())/2, top = y+5+(78-pitch*card.depth())/2;
        int gold = card.layout().anchor();
        for (int row=0; row<card.depth(); row++) {
            int bits = card.rows().get(row);
            for (; bits!=0; bits &= bits-1) {
                int col = Integer.numberOfTrailingZeros(bits);
                int u = left+col*pitch, v = top+row*pitch;
                int color = gold >= 0 && ModulePlot.eastOf(gold)==col && ModulePlot.southOf(gold)==row ? GOLD : TEAL;
                int edge = pitch - (pitch > 3 ? 1 : 0);
                g.fill(u,v,u+edge,v+edge,color);
            }
        }
        g.fill(x+1,y+86,x+135,y+112,0xff112837);
        WorkshopHud.text(g,ModuleShelfScreen.name(card),x+5,y+89,126,TEXT);
        String size = card.width()+"×"+card.depth()+"×"+card.height();
        WorkshopHud.text(g,word("size",size,card.cells()),x+5,y+101,126,PALE);
    }

    private String hint() {
        if (armed == BlueprintMenu.REMOVE) return "unpin";
        if (armed >= 0) return "warn";
        if (menu.mounted() == null && !menu.editor()) return "visitor";
        if (menu.mounted() != null && menu.mounted().damaged()) return "obsolete";
        if (!menu.paper()) return "paper";
        if (menu.mounted() != null) return menu.card(selected) != null ? "empty_slot" : "claim";
        return menu.permits(button()) ? "publish" : "shelf";
    }

    @Override protected void extractLabels(GuiGraphicsExtractor g) {}

    @Override public void extractBackground(GuiGraphicsExtractor g) {
        super.extractBackground(g);
        int x = leftPos, y = topPos, hover = hit(g.mouseX(),g.mouseY());
        g.fill(x+2,y+3,x+WIDTH+2,y+HEIGHT+3,0x66000000);
        g.fill(x,y,x+WIDTH,y+HEIGHT,INK);
        g.outline(x,y,WIDTH,HEIGHT,LIP);
        g.fill(x+1,y+1,x+WIDTH-1,y+23,FACE);
        g.fill(x+8,y,x+53,y+2,GOLD);
        WorkshopHud.text(g,title,x+9,y+8,141,TEXT);
        boolean free = minecraft.player != null && minecraft.player.hasInfiniteMaterials();
        WorkshopHud.text(g,word(free ? "free" : menu.paper() ? "paper_ok" : "no_paper"),x+152,y+8,121,menu.paper()?TEAL:ALERT);
        g.text(font,"×",x+286,y+8,hover==CLOSE ? ALERT : TEXT,false);
        boolean shared = menu.mounted() != null;
        WorkshopHud.text(g,word(shared ? "master" : "proof"),x+9,y+28,133,shared ? GOLD : PALE);
        WorkshopHud.text(g,ModulePlanner.text("shelf.title"),x+152,y+28,138,PALE);
        var shown = shared ? menu.mounted() : menu.card(selected);
        paper(g,x+8,y+41,shown);
        for (int i=0; i<ModuleShelf.SLOTS; i++) {
            int u=x+151, v=y+41+19*i;
            var card = menu.card(i);
            int hue = card == null ? QUIET : card.damaged() ? ALERT : TEXT;
            g.fill(u,v,u+141,v+18,i==hover || i==selected ? HOT : FACE);
            if (i==selected) g.fill(u,v,u+2,v+18,GOLD);
            g.text(font,Integer.toString(i+1),u+7,v+5,i==selected?GOLD:PALE,false);
            var name = card == null ? ModulePlanner.text("shelf.empty") : ModuleShelfScreen.name(card);
            WorkshopHud.text(g,name,u+19,v+5,118,hue);
        }
        WorkshopHud.text(g,word(hint()),x+10,y+159,280,armed>=0?GOLD:TEXT);
        WorkshopHud.text(g,word(armed>=0?"cancel":"note"),x+10,y+171,280,PALE);
        if (menu.permits(BlueprintMenu.REMOVE)) {
            button(g,x+8,87,BlueprintMenu.REMOVE,hover==REMOVE,word(armed==BlueprintMenu.REMOVE?"confirm_remove":"remove"));
        } else {
            WorkshopHud.text(g,word(free ? "free" : "price"),x+11,y+190,82,PALE);
        }
        var action = shared ? word("copy",selected+1) : armed == button() ? word("confirm") : word("post");
        button(g,x+99,193,button(),hover==ACTION,action);
        var detail = hover>=0 && hover<ModuleShelf.SLOTS ? menu.card(hover)
                : g.mouseX()>=x+8 && g.mouseX()<x+144 && g.mouseY()>=y+41 && g.mouseY()<y+154 ? shown : null;
        if (detail != null && !detail.damaged()) {
            var lines = new ArrayList<Component>();
            lines.add(ModuleShelfScreen.name(detail));
            lines.add(word("size",detail.width()+"×"+detail.depth()+"×"+detail.height(),detail.cells()));
            if (detail.layout().anchor() >= 0)
                lines.add(ModulePlanner.text("shelf.anchor",ModulePlot.floorOf(detail.layout().anchor())+1));
            g.setComponentTooltipForNextFrame(font,lines,g.mouseX(),g.mouseY());
        }
    }
}
