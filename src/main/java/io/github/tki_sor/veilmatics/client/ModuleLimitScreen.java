package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.ModulePlanner.text;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.tki_sor.veilmatics.server.ModuleForecast.Bottleneck;
import io.github.tki_sor.veilmatics.server.ModuleNet.Report;
import io.github.tki_sor.veilmatics.server.RollStandBlock;
import io.github.tki_sor.veilmatics.simulation.ModuleSpan;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Rotation;

/// Drill down from a product's aggregate upper bound into one fitted machine.
/// A contributing inlet is not necessarily the only constraint. No virtual
/// routing here: the stencil is exactly the footprint selected by the player.
final class ModuleLimitScreen extends Screen implements WorkshopSurface {
    private static final int W = 304, H = 210, PLOT = 138;
    private static final int INK = 0xff101c22, GRID = 0xff14252d, RIM = 0xff354956, EDGE = 0xff587784;
    private static final int WHITE = 0xffe7f0ec, GREY = 0xff9db8c0, GOLD = 0xffffbf72, GREEN = 0xff66edc7;
    private static final int BACK = 0, PREV = 1, NEXT = 2, MARK = 3;
    private final ModuleLedgerScreen back;
    private final ModulePlanner desk;
    private final Report sheet;
    private final List<Bottleneck> lines;
    private final List<BlockPos> offsets;
    private final Chart floor, upper, lower;

    private record Chart(int x, int y, int width, int height, int step, int left, int top) {
        static Chart fit(ModuleSpan span, int x, int y, int width, int height) {
            int step = Math.min(22, Math.min((width - 6) / span.width(), (height - 17) / span.depth()));
            int left = x + (width - step * span.width()) / 2 - Math.min(0, span.x()) * step;
            int top = y + 11 + (height - 11 - step * span.depth()) / 2 - Math.min(0, span.z()) * step;
            return new Chart(x, y, width, height, step, left, top);
        }
    }
    private int row, pressed = -1;

    ModuleLimitScreen(ModuleLedgerScreen back, ModulePlanner desk, Report sheet, List<Bottleneck> lines) {
        super(text("feed.title"));
        this.back = back;
        this.desk = desk;
        this.sheet = sheet;
        this.lines = lines;
        row = desk.highlight() == null ? 0 : Math.max(0,lines.indexOf(desk.highlight()));
        var span = sheet.span().turn(desk.turns);
        floor = Chart.fit(span, 0, 0, PLOT, PLOT);
        // Preserve plan orientation. Split along the shorter axis to keep
        // the belt under a stand and the stand itself separately pickable.
        int w = span.width() >= span.depth() ? PLOT : PLOT / 2;
        int h = span.width() >= span.depth() ? PLOT / 2 : PLOT;
        upper = Chart.fit(span, 0, 0, w, h);
        lower = Chart.fit(span, PLOT - w, PLOT - h, w, h);
        Rotation turn = desk.turn();
        offsets = sheet.cells().stream().map(i -> i.offset(sheet.span(),turn)).toList();
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void tick() {
        if (ModulePlanner.current() != desk || desk.source != sheet) Minecraft.getInstance().gui.setScreen(null);
    }

    @Override public void onClose() {
        Minecraft.getInstance().gui.setScreen(ModulePlanner.current() == desk ? back : null);
    }

    private int hit(double mouseX, double mouseY) {
        double x = mouseX-(width-W)/2, y = mouseY-(height-H)/2;
        if (y >= 4 && y < 22) {
            if (x >= W-24 && x < W-3) return BACK;
            if (x >= W-117 && x < W-94 && row > 0) return PREV;
            if (x >= W-50 && x < W-28 && row+1 < lines.size()) return NEXT;
        }
        if (x >= 157 && x < W-10 && y >= 143 && y < 165) return MARK;
        return -1;
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
        if (!event.isLeftMouse()) return super.mouseClicked(event,twice);
        pressed = hit(event.x(),event.y());
        return pressed >= 0 || super.mouseClicked(event,twice);
    }

    @Override public boolean mouseReleased(MouseButtonEvent event) {
        if (!event.isLeftMouse() || pressed < 0) return super.mouseReleased(event);
        int key = pressed;
        pressed = -1;
        if (key == hit(event.x(),event.y())) {
            switch (key) {
                case BACK -> onClose();
                case PREV -> row--;
                case NEXT -> row++;
                case MARK -> mark();
            }
        }
        return true;
    }

    private void mark() {
        if (desk == ModulePlanner.current() && desk.source == sheet) {
            var pick = lines.get(row);
            desk.highlight(pick.equals(desk.highlight()) ? null : pick);
            Minecraft.getInstance().gui.setScreen(null);
        }
    }

    @Override public boolean keyPressed(KeyEvent event) {
        switch (event.key()) {
            case InputConstants.KEY_LEFT -> row = Math.max(0,row-1);
            case InputConstants.KEY_RIGHT -> row = Math.min(lines.size()-1,row+1);
            // A held Enter key is reserved for world confirmation. The
            // projection can be toggled with Space without crossing that edge.
            case InputConstants.KEY_SPACE -> mark();
            default -> {
                if (!Minecraft.getInstance().options.keyInventory.matches(event)) return super.keyPressed(event);
                onClose();
            }
        }
        return true;
    }

    private void caption(GuiGraphicsExtractor g, Component label, int x, int y, int wide, int shade) {
        WorkshopHud.text(g,label,x,y,wide,shade);
        if (g.mouseX() >= x && g.mouseX() < x+wide && g.mouseY() >= y && g.mouseY() < y+11)
            g.setTooltipForNextFrame(label,g.mouseX(),g.mouseY());
    }

    private Component part(int slot) { return sheet.cells().get(slot).shape().getBlock().getName(); }

    private void underlay(GuiGraphicsExtractor g, int x, int y, Bottleneck cut) {
        var line = cut.first();
        g.fill(x,y,x+PLOT,y+PLOT,0xff0c171f);
        for (int n=3; n<PLOT; n+=9) {
            g.fill(x+n,y,x+n+1,y+PLOT,GRID);
            g.fill(x,y+n,x+PLOT,y+n+1,GRID);
        }
        int terminal = offsets.get(line.terminal()).getY();
        int feed = offsets.get(line.limiting()).getY();
        int over;
        if (terminal == feed || cut.shared()) {
            over = deck(g, x, y, cut, floor, 0, GREY);
        } else {
            int a = deck(g, x, y, cut, upper, Math.max(terminal, feed), terminal > feed ? GREEN : GOLD);
            int b = deck(g, x, y, cut, lower, Math.min(terminal, feed), terminal < feed ? GREEN : GOLD);
            over = Math.max(a,b);
        }
        if (over >= 0) {
            var delta = offsets.get(over);
            var at = desk.anchor();
            var spot = at == null ? text("feed.offset",delta.toShortString())
                    : text("feed.location",at.offset(delta).toShortString());
            g.setComponentTooltipForNextFrame(font,List.of(part(over),spot),g.mouseX(),g.mouseY());
        }
    }

    private int deck(GuiGraphicsExtractor g, int x, int y, Bottleneck cut, Chart chart, int layer, int ink) {
        int header = y + chart.y;
        int edge = x + chart.x;
        g.text(font, "N", edge + 4, header + 3, GREY, false);
        if (chart != floor) {
            var anchor = desk.anchor();
            String height = anchor != null ? "Y " + (anchor.getY() + layer) : "Y" + (layer >= 0 ? "+" : "") + layer;
            g.text(font, height, edge + 15, header + 3, ink, false);
            g.fill(edge + 1, header, edge + chart.width - 1, header + 1, ink);
        }
        int step = chart.step;
        int over = -1;
        var line = cut.first();
        for (int i = 0; i < offsets.size(); i++) {
            var p = offsets.get(i);
            if (chart != floor && p.getY() != layer) continue;
            int u = x + chart.left + p.getX() * step, v = y + chart.top + p.getZ() * step;
            boolean lit = g.mouseX() >= u && g.mouseX() < u + step && g.mouseY() >= v && g.mouseY() < v + step;
            int edgeSize = Math.max(1, step - 1);
            g.fill(u, v, u + edgeSize, v + edgeSize, lit ? GREY : EDGE);
            if (step >= 18) g.item(sheet.cells().get(i).shape().getBlock().asItem().getDefaultInstance(),
                    u + (step - 16) / 2, v + (step - 16) / 2);
            if (lit && (over == -1 || i == line.terminal() || i == line.limiting())) over = i;
        }
        for (var station : cut.stations()) flag(g,x,y,station.terminal(),GREEN,chart,layer);
        flag(g,x,y,line.limiting(),GOLD,chart,layer);
        return over;
    }

    private void flag(GuiGraphicsExtractor g, int x, int y, int slot, int ink, Chart chart, int layer) {
        var p = offsets.get(slot);
        if (chart != floor && p.getY() != layer) return;
        int step = chart.step;
        int u = x + chart.left + p.getX() * step, v = y + chart.top + p.getZ() * step;
        g.fill(u-1,v-1,u+step,v+step,ink);
        if (step >= 18) g.item(sheet.cells().get(slot).shape().getBlock().asItem().getDefaultInstance(),
                u+(step-16)/2,v+(step-16)/2);
        else if (step >= 7) g.fill(u+1,v+1,u+step-2,v+step-2,INK);
    }

    private void scale(GuiGraphicsExtractor g, int x, int y, int w, String label, int speed, int max, int hue) {
        var formatted = EngineeringUnits.perMinute(speed/1000d);
        int right = x+w-font.width(formatted);
        WorkshopHud.text(g, text(label), x, y, right-x-3, GREY);
        g.text(font,formatted,right,y,hue,false);
        g.fill(x,y+12,x+w,y+16,RIM);
        g.fill(x,y+12,x+Math.max(1,(int)((long)speed*w/max)),y+16,hue);
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        int x = (width-W)/2, y = (height-H)/2, hover = hit(g.mouseX(),g.mouseY());
        int right = x+157, w = W-167;
        var cut = lines.get(row);
        var line = cut.first();
        g.fill(0,0,width,height,0x8a040c13);
        g.fill(x+3,y,x+W-3,y+H,INK);
        g.fill(x,y+4,x+3,y+H-4,INK);
        g.fill(x+5,y,x+56,y+2,GOLD);
        g.fill(x+57,y,x+W-5,y+1,RIM);
        WorkshopHud.text(g,title,x+10,y+9,W-128,WHITE);
        g.text(font,"‹",x+W-107,y+9,row==0 ? RIM : hover==PREV ? GOLD : WHITE,false);
        String pages = (row+1)+"/"+lines.size();
        g.text(font,pages,x+W-72-font.width(pages)/2,y+9,WHITE,false);
        g.text(font,"›",x+W-40,y+9,row+1==lines.size() ? RIM : hover==NEXT ? GOLD : WHITE,false);
        g.text(font,"×",x+W-17,y+9,hover==BACK ? GOLD : WHITE,false);
        underlay(g,x+9,y+26,cut);
        var stack = Item.byId(line.itemId()).getDefaultInstance();
        g.item(stack,right,y+26);
        caption(g,stack.getHoverName(),right+20,y+30,w-20,WHITE);
        scale(g,right,y+48,w,"feed.nameplate",cut.ratedMilli(),cut.ratedMilli(),GREEN);
        String cap = cut.shared() ? "feed.pool" : cut.outlet() ? "feed.dispatch" : "feed.auto";
        scale(g,right,y+70,w,cap,cut.ceilingMilli(),cut.ratedMilli(),GOLD);
        var tables = cut.shared() ? text("feed.tables", part(line.terminal()), cut.stations().size()) : part(line.terminal());
        caption(g,tables,right,y+93,w,GREEN);
        caption(g,part(line.limiting()),right,y+106,w,GOLD);
        var item = cut.outlet() ? text("feed.trickle")
                : line.materialId()==0 ? text("feed.shared")
                : text("feed.material",Item.byId(line.materialId()).getDefaultInstance().getHoverName());
        caption(g,item,right,y+121,w,GREY);
        boolean marked = cut.equals(desk.highlight());
        g.fill(right,y+143,x+W-10,y+165,hover==MARK ? 0xff355257 : 0xff223a43);
        g.fill(right,y+163,x+W-10,y+165,marked ? GREY : GOLD);
        var action = text(marked ? "feed.off" : "feed.mark");
        int inset = Math.max(4,(w-font.width(action))/2);
        WorkshopHud.text(g,action,right+inset,y+150,w-inset-3,WHITE);
        g.fill(x+9,y+171,x+W-10,y+172,RIM);
        var hint = cut.shared() ? "feed.pool_tip" : cut.outlet() ? "feed.slide_tip"
                : sheet.cells().get(line.terminal()).shape().getBlock() instanceof RollStandBlock
                ? "feed.rolling" : "feed.example";
        caption(g,text(hint),x+11,y+178,W-22,GREY);
        caption(g,text("feed.warning"),x+11,y+192,W-22,GREY);
    }
}
