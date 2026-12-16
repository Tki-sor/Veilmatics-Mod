package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.ModulePlanner.text;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.tki_sor.veilmatics.server.ModuleShelf;
import io.github.tki_sor.veilmatics.server.ModuleShelf.Binding;
import io.github.tki_sor.veilmatics.server.ModuleShelf.Card;
import io.github.tki_sor.veilmatics.server.ModuleShelf.Command;
import io.github.tki_sor.veilmatics.server.ModuleShelf.Index;
import io.github.tki_sor.veilmatics.server.ModuleShelf.Result;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.ModulePlot;
import java.util.ArrayList;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import org.jspecify.annotations.Nullable;

/// A player's six drawings in this world. A card is a catalogue entry, not
/// placement data. Even a successful fetch just starts a new unpaid preview.
final class ModuleShelfScreen extends Screen implements WorkshopSurface {
    private static final int W = 304, H = 218, CARD_W = 144, CARD_H = 40;
    private static final int SAVE = 6, OPEN = 7, ERASE = 8, CLOSE = 9;
    private static final int INK = 0xff101e26, LIP = 0xff38515d, FACE = 0xff192d38, HOT = 0xff233e4c;
    private static final int TEXT = 0xffecf4f1, PALE = 0xffa1bac0, TEAL = 0xff7ae9cf;
    private static final int GOLD = 0xffffbe71, ALERT = 0xffff9273, QUIET = 0xff657e88;
    private static int serial;
    private final ModulePlanner desk;
    private @Nullable Index index;
    private @Nullable Command waiting;
    private @Nullable EditBox label;
    private int selected, pressed = -1, armed = -1, task, sent = -10, age, armedAt;
    private String notice = "wait";

    private ModuleShelfScreen(ModulePlanner m) {
        super(text("shelf.title"));
        desk = m;
    }

    static void open(ModulePlanner m) {
        if (m == ModulePlanner.current() && !m.busy())
            Minecraft.getInstance().gui.setScreen(new ModuleShelfScreen(m));
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override protected void init() {
        pressed = armed = -1;
        String value = label == null ? "" : label.getValue();
        label = addRenderableWidget(new EditBox(font,(width-W)/2+13,(height-H)/2+151,137,14,text("shelf.name")));
        label.setBordered(false);
        label.setMaxLength(ModuleShelf.NAME);
        label.setHint(text("shelf.name"));
        label.setValue(value);
        label.setResponder(ignored -> armed = -1);
        label.setTextColor(TEXT);
        if (index == null && waiting == null) send(Command.BROWSE);
    }

    @Override public void tick() {
        age++;
        if (ModulePlanner.current() != desk) { Minecraft.getInstance().gui.setScreen(null); return; }
        if (armed >= 0 && age - armedAt > 90) armed = -1;
        if (waiting != null && age - sent > 100) {
            // Never retry writes on timeout. A delayed TAKE can invalidate an
            // old survey on the server; normal review will detect that too.
            waiting = null;
            notice = "timeout";
            index = null;
        }
    }

    @Override public void onClose() {
        if (waiting == null || waiting == Command.BROWSE) super.onClose();
    }

    private void send(Command command) {
        if (waiting != null || desk != ModulePlanner.current() || desk.busy()) return;
        if (++serial <= 0) serial = 1;
        task = serial;
        waiting = command;
        sent = age;
        notice = "wait";
        armed = -1;
        var layout = new Binding(desk.turns,desk.gap,desk.repeat,desk.bookmark());
        long ticket = desk.source == null ? 0 : desk.source.ticket();
        String value = label == null || command != Command.KEEP ? "" : label.getValue().strip();
        ClientPacketDistributor.sendToServer(new ModuleShelf.Ask(task,command,selected,
                index == null ? 0 : index.revision(),ticket,layout,value));
    }

    void receive(Index reply) {
        if (waiting == null || task != reply.serial() || desk != ModulePlanner.current()) return;
        waiting = null;
        index = reply;
        notice = reply.result().name().toLowerCase(Locale.ROOT);
        if (reply.result() == Result.BROWSED && desk.source != null) {
            for (int i = 0; i < ModuleShelf.SLOTS; i++) if (reply.at(i) == null) { selected = i; break; }
        }
        select(selected);
        if (reply.result() == Result.TAKEN) {
            var card = reply.at(reply.slot());
            if (reply.plan() != null && card != null && desk.recall(reply.plan(), card.layout())) onClose();
            else notice = "expired";
        }
    }

    private void select(int slot) {
        armed = -1;
        selected = slot;
        var card = index == null ? null : index.at(slot);
        if (label != null) label.setValue(card == null ? "" : card.name());
    }

    private boolean legal() {
        return label != null && ModuleShelf.label(label.getValue());
    }

    private boolean enabled(int action) {
        if (action == CLOSE) return waiting == null || waiting == Command.BROWSE;
        if (index == null || waiting != null || index.result() == Result.FORBIDDEN) return false;
        var card = index.at(selected);
        if (action < ModuleShelf.SLOTS) return action >= 0;
        if (age - sent < 3 || desk.busy()) return false;
        return switch (action) {
            case OPEN -> card != null && !card.damaged();
            case SAVE -> desk.source != null && legal();
            case ERASE -> card != null;
            default -> false;
        };
    }

    private void activate(int key) {
        if (!enabled(key)) return;
        if (key == CLOSE) { onClose(); return; }
        if (key < ModuleShelf.SLOTS) { select(key); notice = "browsed"; return; }
        if (armed != key && (key == ERASE || key == SAVE && index != null && index.at(selected) != null)) {
            armed = key;
            armedAt = age;
            return;
        }
        switch (key) {
            case OPEN -> send(Command.TAKE);
            case SAVE -> send(Command.KEEP);
            case ERASE -> send(Command.ERASE);
        }
    }

    private int hit(double px, double py) {
        int x = (int)Math.floor(px)-(width-W)/2, y = (int)Math.floor(py)-(height-H)/2;
        if (x >= W-24 && x < W-3 && y >= 3 && y < 21) return CLOSE;
        if (x >= 8 && x < W-8 && y >= 23 && y < 143
                && (y-23)%CARD_H < CARD_H-2 && (x-8)%CARD_W < CARD_W-2)
            return (y-23)/CARD_H*2 + (x-8)/CARD_W;
        if (x >= 159 && x < W-9 && y >= 145 && y < 165) return SAVE;
        if (y >= 188 && y < 209) {
            if (x >= 9 && x < 102) return ERASE;
            if (x >= 107 && x < W-9) return OPEN;
        }
        return -1;
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
        pressed = -1;
        if (!event.isLeftMouse()) return super.mouseClicked(event,twice);
        int key = hit(event.x(),event.y());
        if (key < 0) { armed = -1; return super.mouseClicked(event,twice); }
        setFocused(null);
        // A double click on Save or Erase must not also confirm the action.
        if (enabled(key) && !(twice && armed == key)) pressed = key;
        return true;
    }

    @Override public boolean mouseReleased(MouseButtonEvent event) {
        if (event.isLeftMouse() && pressed >= 0) {
            int key = pressed;
            pressed = -1;
            if (key == hit(event.x(),event.y())) activate(key);
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override public boolean keyPressed(KeyEvent event) {
        boolean editing = label != null && label.isFocused();
        if (event.key() == InputConstants.KEY_ESCAPE) {
            if (armed >= 0) armed = -1;
            else if (editing) setFocused(null);
            else onClose();
            return true;
        }
        if (editing) {
            if (event.key() == InputConstants.KEY_RETURN) { setFocused(null); return true; }
            return super.keyPressed(event);
        }
        if (Minecraft.getInstance().options.keyInventory.matches(event)) { onClose(); return true; }
        switch (event.key()) {
            case InputConstants.KEY_UP -> activate(Math.floorMod(selected-2,ModuleShelf.SLOTS));
            case InputConstants.KEY_DOWN -> activate((selected+2)%ModuleShelf.SLOTS);
            case InputConstants.KEY_LEFT, InputConstants.KEY_RIGHT -> activate(selected^1);
            case InputConstants.KEY_RETURN -> { if (armed < 0) activate(OPEN); }
            default -> { return super.keyPressed(event); }
        }
        return true;
    }

    private Component name(Card card) {
        if (card.damaged()) return text("shelf.broken");
        if (!card.name().isEmpty()) return Component.literal(card.name());
        return Item.byId(card.icon()).getDefaultInstance().getHoverName();
    }

    private static String dimensions(Card card) {
        return card.width()+"×"+card.depth()+"×"+card.height();
    }

    private void trace(GuiGraphicsExtractor g, int x, int y, Card card, int ink) {
        int scale = Math.min(5, 32 / Math.max(card.width(),card.depth()));
        int left = x+(32-card.width()*scale)/2, top = y+(32-card.depth()*scale)/2;
        for (int row = 0; row < card.rows().size(); row++) {
            int bits = card.rows().get(row);
            while (bits != 0) {
                int from = Integer.numberOfTrailingZeros(bits);
                int to = from + Integer.numberOfTrailingZeros(~(bits >>> from));
                g.fill(left+from*scale,top+row*scale,left+to*scale,top+(row+1)*scale,ink);
                bits = to == 32 ? 0 : bits & (-1 << to);
            }
        }
        int pin = card.layout().anchor();
        if (pin >= 0) {
            int dx = left + ModulePlot.eastOf(pin) * scale, dy = top + ModulePlot.southOf(pin) * scale;
            g.fill(dx-1,dy-1,dx+scale+1,dy+scale+1,INK);
            g.fill(dx,dy,dx+scale,dy+scale,GOLD);
        }
    }

    private void card(GuiGraphicsExtractor g, int ix, int x, int y, boolean hover) {
        boolean chosen = selected == ix;
        var card = index == null ? null : index.at(ix);
        g.fill(x,y,x+CARD_W-2,y+CARD_H-2,chosen ? 0xff20404a : hover ? HOT : FACE);
        g.fill(x+3,y+3,x+35,y+35,0xff101e27);
        if (chosen || hover) g.fill(x,y+3,x+2,y+35,chosen ? TEAL : GOLD);
        if (card != null && !card.damaged()) {
            trace(g,x+3,y+3,card,chosen ? TEAL : PALE);
            WorkshopHud.text(g,name(card),x+40,y+7,CARD_W-45,TEXT);
            WorkshopHud.text(g,Component.literal(dimensions(card)+"  "+card.layout().turns()*90+"°"),
                    x+40,y+22,CARD_W-45,PALE);
            if (hover) {
                var details = new ArrayList<Component>();
                details.add(name(card));
                details.add(text("shelf.cells",card.cells(),dimensions(card),EngineeringUnits.power(card.demand())));
                details.add(text("shelf.stride",text("side."+card.layout().repeat().getSerializedName()),card.layout().gap()));
                if (card.layout().anchor() >= 0)
                    details.add(text("shelf.anchor",ModulePlot.floorOf(card.layout().anchor())+1));
                g.setComponentTooltipForNextFrame(font,details,g.mouseX(),g.mouseY());
            }
        } else {
            g.text(font,"0"+(ix+1),x+13,y+15,card == null ? QUIET : ALERT,false);
            if (index != null) WorkshopHud.text(g,card == null ? text("shelf.empty") : name(card),
                    x+40,y+15,CARD_W-46,card == null ? PALE : ALERT);
        }
    }

    private void action(GuiGraphicsExtractor g,int key,int hover,int x,int y,int w,int hue,String caption) {
        boolean ready = enabled(key);
        int shade = ready ? armed == key ? ALERT : hue : QUIET;
        g.fill(x,y,x+w,y+20,!ready ? FACE : hover == key ? 0xff2b4953 : HOT);
        if (ready) g.fill(x,y+18,x+w,y+20,shade);
        var line = text("shelf." + (armed == key ? "yes_" : "") + caption);
        int at = Math.max(5,(w-font.width(line))/2);
        WorkshopHud.text(g,line,x+at,y+6,w-at-4,shade);
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        int x = (width-W)/2, y = (height-H)/2, hover = hit(g.mouseX(),g.mouseY());
        g.fill(0,0,width,height,0x8a040c13);
        g.fill(x+3,y,x+W-3,y+H,INK);
        g.fill(x,y+4,x+3,y+H-4,INK);
        g.fill(x+5,y,x+56,y+2,GOLD);
        g.fill(x+57,y,x+W-5,y+1,LIP);
        WorkshopHud.text(g,title,x+10,y+8,W-130,TEXT);
        if (desk.source != null) WorkshopHud.text(g,text("shelf.cut",desk.source.cells().size()),x+W-127,y+8,96,TEAL);
        g.text(font,"×",x+W-17,y+8,hover == CLOSE ? ALERT : TEXT,false);
        for (int i=0; i<ModuleShelf.SLOTS; i++)
            card(g,i,x+8+(i%2)*CARD_W,y+23+(i/2)*CARD_H,hover==i);
        boolean focus = label != null && label.isFocused();
        g.fill(x+9,y+145,x+154,y+165,0xff0c171e);
        g.fill(x+9,y+164,x+154,y+165,focus ? TEAL : LIP);
        if (label != null) label.active = desk.source != null && waiting == null;
        action(g,SAVE,hover,x+159,y+145,W-168,GOLD,"save");
        action(g,ERASE,hover,x+9,y+188,93,ALERT,"erase");
        action(g,OPEN,hover,x+107,y+188,W-116,TEAL,"open");
        boolean prompt = armed != -1;
        String note = !legal() ? "label" : prompt ? armed == SAVE ? "overwrite" : "deleting" : notice;
        WorkshopHud.text(g,text("shelf."+note),x+11,y+172,W-22,prompt || !legal() ? ALERT : PALE);
        super.extractRenderState(g);
    }
}
