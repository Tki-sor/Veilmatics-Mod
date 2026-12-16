package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.ModulePlanner.text;
import static io.github.tki_sor.veilmatics.simulation.EngineeringUnits.energy;
import static io.github.tki_sor.veilmatics.simulation.EngineeringUnits.number;
import static io.github.tki_sor.veilmatics.simulation.EngineeringUnits.power;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.tki_sor.veilmatics.server.ModuleBench;
import io.github.tki_sor.veilmatics.server.ModuleRace.Ask;
import io.github.tki_sor.veilmatics.server.ModuleRace.Op;
import io.github.tki_sor.veilmatics.server.ModuleRace.Sheet;
import io.github.tki_sor.veilmatics.server.ModuleRace.Status;
import io.github.tki_sor.veilmatics.server.ModuleTrial.Log;
import io.github.tki_sor.veilmatics.simulation.TrialDial;
import io.github.tki_sor.veilmatics.simulation.TrialDial.Strip;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import org.jspecify.annotations.Nullable;

/// A matched pair of ten-segment chart recorders. Items are the handoffs
/// from one workstation, electricity covers all loads on the same drawing.
/// They share the scales but never add unlike products or missing columns.
final class ModuleRaceScreen extends Screen implements WorkshopSurface {
    private static final int W = 304, H = 218, PITCH = 13, RAIL = 80, WIDTH = TrialDial.COLUMNS * PITCH;
    private static final int INK = 0xff101c22, PAPER = 0xff18272e, RIM = 0xff395565, FOCUS = 0xff264250;
    private static final int WHITE = 0xffe6eee9, PALE = 0xffa2bbc4, MINT = 0xff69e0bc, BLUE = 0xff8ecff2;
    private static final int GOLD = 0xffffc079, RED = 0xffff9872, DIM = 0xff6a858c;
    private static final int CLOSE = 1, CONTROL = 2, RETURN = 3;
    private static int serial, selected = TrialDial.QUICK;

    private final ModuleTrialScreen parent;
    private final Log log;
    private final int station;
    private final boolean original;
    private int run, period, age, sent, received, clicked, lock;
    private boolean running, pressedWhileLive;
    private @Nullable Sheet sheet;

    ModuleRaceScreen(ModuleTrialScreen parent, Log log, int station) {
        super(text("race.title"));
        this.parent = parent;
        this.log = log;
        this.station = station;
        original = log.stations().get(station).origin().stop() != ModuleBench.Stop.DRAWING;
        begin(selected, false);
    }

    @Override public boolean isPauseScreen() { return false; }

    private void begin(int duration, boolean start) {
        if (serial == Integer.MAX_VALUE) serial = 0;
        run = ++serial;
        running = start;
        received = age;
        sheet = null;
        selected = period = duration;
        if (start) lock = age + 5;
        request(start ? Op.START : Op.RESUME);
    }

    private void request(Op operation) {
        sent = age;
        ClientPacketDistributor.sendToServer(new Ask(run, log.ticket(), log.count(), log.previous(),
                station, period, operation.ordinal()));
    }

    void receive(Sheet reply) {
        if (reply.run() != run || reply.duration() != period) return;
        if (sheet != null && sheet.ticks() > reply.ticks() && reply.status() == Status.LIVE) return;
        received = age;
        sheet = reply;
        running = reply.status() == Status.LIVE;
    }

    @Override public void tick() {
        if (!ModulePlanner.active()) { onClose(); return; }
        age++;
        if ((running || sheet == null) && age - received > 70) {
            stop();
            sheet = new Sheet(run, Status.TIMEOUT, period, 0, Strip.ABSENT, Strip.ABSENT, Strip.ABSENT);
        }
        if (running && age - sent >= TrialDial.LOOK) request(Op.POLL);
        else if (!running && sheet == null && age - sent >= 20) request(Op.RESUME);
    }

    private void stop() {
        if (running && Minecraft.getInstance().getConnection() != null) request(Op.STOP);
        running = false;
    }

    @Override public void removed() {
        stop();
        super.removed();
    }

    @Override public void onClose() {
        Minecraft.getInstance().gui.setScreen(ModulePlanner.active() ? parent : null);
    }

    private int hit(double mx, double my) {
        double x = mx - (width-W)/2, y = my - (height-H)/2;
        if (y >= 4 && y < 23) {
            if (x >= 272 && x < 298) return CLOSE;
            if (!running && x >= 177 && x < 220) return TrialDial.QUICK;
            if (!running && x >= 222 && x < 265) return TrialDial.MINUTE;
        }
        if (recorded() && x >= 214 && x < 290 && y >= 100 && y < 119) return RETURN;
        if (x >= 214 && x < 297 && y >= 188 && y < 211) return CONTROL;
        return 0;
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
        if (!event.isLeftMouse()) return super.mouseClicked(event, twice);
        clicked = hit(event.x(), event.y());
        pressedWhileLive = running;
        return clicked != 0 || super.mouseClicked(event, twice);
    }

    @Override public boolean mouseReleased(MouseButtonEvent event) {
        if (!event.isLeftMouse() || clicked == 0) return super.mouseReleased(event);
        int action = clicked;
        clicked = 0;
        // Don't turn a Stop press into a new Start if the clock finished
        // in the middle of that click.
        if (action == hit(event.x(),event.y()) && (action != CONTROL || pressedWhileLive == running)) act(action);
        return true;
    }

    private void act(int action) {
        if (action == CLOSE) onClose();
        else if (action == RETURN && recorded()) Minecraft.getInstance().gui.setScreen(null);
        else if (action == CONTROL) {
            if (age < lock) return;
            if (running) {
                stop();
                begin(period,false);
            } else begin(period,true);
        } else if (!running && TrialDial.duration(action) && period != action) begin(action,false);
    }

    @Override public boolean keyPressed(KeyEvent event) {
        if (Minecraft.getInstance().options.keyInventory.matches(event)) { onClose(); return true; }
        int key = switch (event.key()) {
            case InputConstants.KEY_LEFT -> TrialDial.QUICK;
            case InputConstants.KEY_RIGHT -> TrialDial.MINUTE;
            case InputConstants.KEY_SPACE, InputConstants.KEY_RETURN -> CONTROL;
            default -> 0;
        };
        if (key == 0) return super.keyPressed(event);
        if (!event.repeat()) act(key);
        return true;
    }

    private static Component name(int item) {
        return Item.byId(item).getDefaultInstance().getHoverName();
    }

    private static Component word(String key, Object... values) {
        return text("race." + key, values);
    }

    private static String seconds(int ticks) { return number(ticks / 20d) + " s"; }

    private static void print(GuiGraphicsExtractor g, Component label, int x, int y, int width, int color) {
        WorkshopHud.text(g,label,x,y,width,color);
    }

    private void button(GuiGraphicsExtractor g, int action, int hot, Component label, int x, int y, int w, int h) {
        boolean active = action == period, on = action == hot;
        int paper = active ? 0xff344b53 : on ? FOCUS : PAPER;
        int ink = running && TrialDial.duration(action) && !active ? DIM
                : on || active ? GOLD : action == CONTROL ? running ? RED : MINT : WHITE;
        g.fill(x,y,x+w,y+h,paper);
        g.fill(x,y+h-2,x+w,y+h,on || active || action == CONTROL ? ink : RIM);
        int offset = Math.max(3,(w-font.width(label))/2);
        print(g,label,x+offset,y+(h-10)/2+(clicked == action && on ? 1 : 0),w-6,ink);
    }

    private void chart(GuiGraphicsExtractor g, int x, int y, Strip strip, int ticks, int hue,
                       int ceiling, int peak, int hovered) {
        int width = period / TrialDial.COLUMNS;
        for (int i = 0; i < TrialDial.COLUMNS; i++) {
            int left = x + i*PITCH;
            g.fill(left,y,left+PITCH-1,y+40,hovered == i ? FOCUS : i*width < ticks ? 0xff13242a : INK);
            for (int j = 0; j < 3; j++) g.fill(left,y+9+j*10,left+3,y+10+j*10,0xff31464f);
            if (!strip.present() || ticks <= i*width) continue;
            var mark = strip.marks().get(i);
            if (mark.pieces() > 0) {
                int bar = (int) Math.ceil(35d*mark.pieces()/ceiling);
                g.fill(left+2,y+39-bar,left+PITCH-3,y+39,hue);
                g.fill(left+2,y+39-bar,left+PITCH-3,y+40-bar,WHITE);
            }
            if (strip.wired()) {
                int height = (int) (35L*mark.joules()/peak);
                g.fill(left+1,y+38-height,left+PITCH-2,y+40-height,GOLD);
            }
        }
        g.fill(x,y+40,x+WIDTH-1,y+41,RIM);
        if (ticks <= 0) {
            var label = word("ready");
            print(g,label,x+Math.max(4,(WIDTH-font.width(label))/2),y+17,WIDTH-8,DIM);
        } else if (ticks < period) {
            int sweep = x + (WIDTH-1)*ticks/period;
            g.fill(sweep,y,sweep+1,y+41,WHITE);
        }
    }

    private static int max(Strip a, Strip b, boolean work) {
        int max = 1;
        for (var strip : List.of(a,b))
            for (var mark : strip.marks()) max = Math.max(max, work ? mark.joules() : mark.pieces());
        return max;
    }

    /// A baseline is a reference for a future build, not "Copy 0".
    /// The small print marks the actual selected machine on this survey.
    private void nextBuild(GuiGraphicsExtractor g, int x, int y) {
        var planner = ModulePlanner.current();
        var survey = planner == null ? null : planner.source;
        if (survey != null && survey.ticket() == log.ticket()) {
            var span = survey.span();
            var pin = log.stations().get(station).offset();
            int pitch = Math.min(8, Math.min(56 / span.width(), 37 / span.depth()));
            int px = x+42 - span.width()*pitch/2 - Math.min(0,span.x())*pitch;
            int py = y+25 - span.depth()*pitch/2 - Math.min(0,span.z())*pitch;
            int edge = Math.max(1,pitch-1);
            g.fill(x+13,y+4,x+71,y+46,INK);
            for (var part : survey.cells()) {
                int u = px + span.dx(part.key())*pitch;
                int v = py + span.dz(part.key())*pitch;
                int color = span.dy(part.key()) == pin.getY() ? RIM : 0xff273843;
                g.fill(u,v,u+edge,v+edge,color);
            }
            int u = px + pin.getX()*pitch, v = py + pin.getZ()*pitch;
            g.fill(u-1,v-1,u+edge+1,v+edge+1,GOLD);
            g.fill(u,v,u+edge,v+edge,MINT);
        }
        boolean ready = recorded();
        print(g,word(ready ? "reference" : "not_built"),x+80,y+7,ready ? 132 : 211,ready ? MINT : BLUE);
        if (ready) {
            int hover = hit(g.mouseX(),g.mouseY());
            button(g,RETURN,hover,word("blueprint"),x+214,y+4,76,19);
            if (hover == RETURN) g.setTooltipForNextFrame(word("blueprint_hint"),g.mouseX(),g.mouseY());
        }
        print(g,word(ready ? "repeat_hint" : "no_copy"),x+80,y+29,211,PALE);
    }

    private boolean recorded() {
        return original && log.count() == 0 && !running && sheet != null && sheet.status() == Status.COMPLETE;
    }

    private void lane(GuiGraphicsExtractor g, int x, int y, boolean old, Strip strip,
                      int ticks, int units, int peak, int hovered) {
        int color = old ? MINT : BLUE;
        g.fill(x+7,y,x+W-7,y+50,PAPER);
        g.fill(x+7,y,x+9,y+50,color);
        if (!old && log.count() == 0) {
            nextBuild(g,x,y);
            return;
        }
        print(g,old ? word("source") : word("copy", log.number()),x+13,y+5,64,color);
        if (old && !original) {
            print(g,word("no_source"),x+13,y+25,W-26,PALE);
            return;
        }
        var row = log.stations().get(station);
        var initial = old ? row.origin() : row.copy();
        int id = strip.product() > 0 ? strip.product() : initial.itemId();
        if (id > 0) g.item(Item.byId(id).getDefaultInstance(),x+12,y+15);
        String amount = ticks > 0 && strip.present() ? "×"+strip.pieces() : "—";
        print(g,Component.literal(amount),x+(id > 0 ? 31 : 13),y+19,id > 0 ? 47 : 64,WHITE);
        int watts = strip.meanWatts(ticks);
        print(g,Component.literal(watts < 0 ? "—" : power(watts)),x+13,y+35,64,watts < 0 ? DIM : GOLD);
        chart(g,x+RAIL,y+4,strip,ticks,color,units,peak,hovered);
        boolean live = ticks > 0 && strip.present();
        String reason = strip.why().name().toLowerCase(Locale.ROOT);
        print(g,word(live ? "wait" : "product"),x+216,y+5,78,PALE);
        if (live && strip.held() > 0) {
            print(g,word("why."+reason),x+216,y+18,78,GOLD);
            print(g,Component.literal(strip.held()+" / "+strip.samples()),x+216,y+34,78,WHITE);
        } else if (live) print(g,word("none"),x+216,y+23,78,MINT);
        else print(g,id > 0 ? name(id) : word("unknown"),x+216,y+23,78,WHITE);

        if (g.mouseY() < y || g.mouseY() >= y+50 || g.mouseX() < x+7 || g.mouseX() >= x+W-7) return;
        var details = new ArrayList<Component>();
        details.add(id > 0 ? name(id) : name(row.machine()));
        int span = period / TrialDial.COLUMNS;
        if (hovered >= 0 && ticks > hovered * span && live) {
            var mark = strip.marks().get(hovered);
            int end = Math.min(ticks,(hovered+1)*span);
            details.add(word("slot",seconds(hovered*span),seconds(end),mark.pieces()));
            if (strip.wired()) details.add(word("joules",energy(mark.joules()),power(mark.joules()*20d/(end-hovered*span))));
        } else if (g.mouseX() >= x+214 && live) {
            details.add(word("samples",strip.held(),strip.samples()));
            if (strip.missing() > 0) details.add(word("lack",name(strip.missing()),strip.materialHits()));
        } else {
            if (live) details.add(word("slot","0 s",seconds(ticks),strip.pieces()));
            if (watts >= 0) details.add(word("joules",energy(strip.joules()),power(watts)));
            details.add(word("handoff"));
            details.add(word("scope"));
        }
        g.setComponentTooltipForNextFrame(font,details,g.mouseX(),g.mouseY());
    }

    /// Only a completed run of the same length and product may be compared
    /// with the saved original. In particular a half-full chart is not half
    /// a minute's worth of forecast output.
    private void summary(GuiGraphicsExtractor g, int x, int y, Strip a, Strip b, int ticks) {
        var data = sheet;
        Component first, second;
        int hue = WHITE;
        if (data == null) {
            first = text("trial.wait");
            second = word("handoff");
        } else if (data.status() == Status.EMPTY) {
            var prior = data.prior();
            first = prior.present() ? word("prior", prior.pieces(), seconds(period)) : word("instruction");
            second = word("scope");
        } else if (data.status() != Status.LIVE && data.status() != Status.COMPLETE) {
            hue = RED;
            first = word("error." + data.status().name().toLowerCase(Locale.ROOT));
            second = word("retry");
        } else if (a.present() && b.present() && a.product() != 0 && b.product() != 0 && a.product() != b.product()) {
            hue = GOLD;
            first = word("different");
            second = word("scope");
        } else {
            int output = a.pieces()+b.pieces();
            boolean dual = a.present() && b.present();
            int product = a.product() > 0 ? a.product() : b.product();
            var prior = data.prior();
            boolean compare = dual && ticks == period && prior.present() && prior.product() == product && product > 0;
            first = compare ? word("delta",prior.pieces(), output, signed(output-prior.pieces()))
                    : word(dual ? "sum" : "total", output, seconds(ticks));
            int watts = (a.wired() || b.wired()) && ticks > 0
                    ? (int) ((a.joules()+b.joules())*20L / ticks) : -1;
            if (compare && prior.wired() && watts >= 0)
                second = word("pair_w",power(prior.meanWatts(period)),power(watts));
            else if (watts >= 0)
                second = word("draw",power(watts),energy(a.joules()+b.joules()));
            else second = word("mechanical");
            if (data.status() == Status.COMPLETE) hue = MINT;
            if (g.mouseX() >= x+7 && g.mouseX() < x+W-7 && g.mouseY() >= y && g.mouseY() < y+32) {
                var info = new ArrayList<Component>();
                info.add(first);
                info.add(second);
                if (compare && prior.wired() && watts >= 0 && output > 0 && prior.pieces() > 0)
                    info.add(word("unit", energy(prior.joules()/(double)prior.pieces()),
                            energy((a.joules()+b.joules())/(double)output)));
                info.add(word("handoff"));
                info.add(word("scope"));
                g.setComponentTooltipForNextFrame(font,info,g.mouseX(),g.mouseY());
            }
        }
        print(g,first,x+11,y+4,W-22,hue);
        print(g,second,x+11,y+17,W-22,PALE);
    }

    private static String signed(int n) { return (n > 0 ? "+" : "") + n; }

    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        int x = (width-W)/2, y = (height-H)/2, hover = hit(g.mouseX(),g.mouseY());
        g.fill(0,0,width,height,0x8a040c13);
        g.fill(x+4,y,x+W-4,y+H,INK);
        g.fill(x,y+4,x+4,y+H-4,INK);
        g.fill(x+5,y,x+51,y+2,GOLD);
        g.fill(x+52,y,x+W-5,y+1,RIM);
        int id = log.stations().get(station).machine();
        g.item(Item.byId(id).getDefaultInstance(),x+10,y+6);
        print(g,word("tag",station+1,name(id)),x+31,y+9,143,WHITE);
        button(g,TrialDial.QUICK,hover,Component.literal("10 s"),x+177,y+4,43,19);
        button(g,TrialDial.MINUTE,hover,Component.literal("60 s"),x+222,y+4,43,19);
        button(g,CLOSE,hover,Component.literal("×"),x+272,y+4,26,19);
        if (hover == TrialDial.QUICK || hover == TrialDial.MINUTE)
            g.setTooltipForNextFrame(word("interval",seconds(hover/TrialDial.COLUMNS)),g.mouseX(),g.mouseY());

        var data = sheet;
        int ticks = data == null ? 0 : data.ticks();
        var a = data == null ? Strip.ABSENT : data.source();
        var b = data == null ? Strip.ABSENT : data.copy();
        int ceiling = max(a,b,false), peak = max(a,b,true);
        print(g,title,x+10,y+29,66,GOLD);
        g.fill(x+RAIL,y+30,x+RAIL+5,y+36,MINT);
        print(g,word("output"),x+RAIL+9,y+29,56,PALE);
        g.fill(x+RAIL+65,y+32,x+RAIL+73,y+34,GOLD);
        print(g,word("work"),x+RAIL+77,y+29,56,PALE);
        print(g,word("step",seconds(period/TrialDial.COLUMNS)),x+216,y+29,78,PALE);
        int mx = g.mouseX()-x-RAIL, my = g.mouseY()-y;
        int slot = mx >= 0 && mx < WIDTH && my >= 42 && my < 146 ? mx/PITCH : -1;
        lane(g,x,y+42,true,a,ticks,ceiling,peak,slot);
        lane(g,x,y+96,false,b,ticks,ceiling,peak,slot);
        summary(g,x,y+151,a,b,ticks);
        g.fill(x+10,y+189,x+204,y+192,RIM);
        g.fill(x+10,y+189,x+10+194*ticks/period,y+192,running ? GOLD : MINT);
        boolean complete = data != null && data.status() == Status.COMPLETE;
        Component clock = running ? word("elapsed",seconds(ticks),seconds(period))
                : complete ? word("done",seconds(ticks)) : word("length",seconds(period));
        print(g,clock,x+10,y+198,194,running ? GOLD : PALE);
        button(g,CONTROL,hover,word(running ? "stop" : complete ? "repeat" : "start"),x+214,y+188,83,23);
        if (hover == CONTROL)
            g.setTooltipForNextFrame(word(running ? "leave" : "action"),g.mouseX(),g.mouseY());
    }
}
