package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.ModulePlanner.text;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.FluidPipeBlock;
import io.github.tki_sor.veilmatics.server.LavaLadleBlock;
import io.github.tki_sor.veilmatics.server.ModuleNet.Report;
import io.github.tki_sor.veilmatics.server.ModuleWaterNet;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import io.github.tki_sor.veilmatics.simulation.WaterSketch;
import io.github.tki_sor.veilmatics.simulation.WaterSketch.Kind;
import io.github.tki_sor.veilmatics.simulation.WaterSketch.Weather;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;

/// A local commissioning trial. Read the surveyed drawing once, then change
/// weather and the individual shuttle valves without ever sending a write.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class ModuleWaterScreen extends Screen implements WorkshopSurface {
    private static final int W = 308, H = 218, PLOT_X = 8, PLOT_Y = 49;
    private static final int INK = 0xff101c22, EDGE = 0xff385768, TEXT = 0xffe6eee9, DIM = 0xffa0bac4;
    private static final int BRASS = 0xffffbd72, GREEN = 0xff70e5b1, BLUE = 0xff63d5f0, RUST = 0xffff9778;
    private static final int BACK = 4, LAST = 5, MORE = 6, PUMP = 7, FILL = 8, RESET = 9, NODE = 10;
    private static final Weather[] SKIES = Weather.values();
    private static final String[] LABELS = {"noon","rain","storm","night"};
    private static int serial;
    private final ModuleLedgerScreen ledger;
    private final ModulePlanner planner;
    private final Report survey;
    private final int sequence;
    private final BitSet thrown = new BitSet();
    private int row, age, pressed = -1;
    private boolean pumps = true, full = true, expired;
    private Weather sky = Weather.NOON;
    private WaterSketch graph;
    private ModuleBasinPlot plot;
    private List<WaterSketch.Circuit> groups = List.of();
    private int[] group = new int[0];

    static boolean supports(Report survey) {
        for (var ink : survey.cells())
            if (FluidPipeBlock.hasTerminal(ink.shape()) && !(ink.shape().getBlock() instanceof LavaLadleBlock))
                return true;
        return false;
    }

    static void open(ModuleLedgerScreen ledger, ModulePlanner planner, Report survey) {
        var page = new ModuleWaterScreen(ledger, planner, survey);
        Minecraft.getInstance().gui.setScreen(page);
        ClientPacketDistributor.sendToServer(new ModuleWaterNet.Ask(page.sequence,survey.ticket()));
    }

    private ModuleWaterScreen(ModuleLedgerScreen ledger, ModulePlanner planner, Report survey) {
        super(text("water.title"));
        this.ledger = ledger;
        this.planner = planner;
        this.survey = survey;
        if (serial == Integer.MAX_VALUE) serial = 0;
        sequence = ++serial;
    }

    @SubscribeEvent static void register(RegisterClientPayloadHandlersEvent event) {
        event.register(ModuleWaterNet.Reply.TYPE, (reply, context) -> {
            if (Minecraft.getInstance().gui.screen() instanceof ModuleWaterScreen current)
                current.receive(reply);
        });
    }

    private void receive(ModuleWaterNet.Reply reply) {
        if (sequence != reply.sequence() || survey.ticket() != reply.ticket() || graph != null) return;
        if (reply.chart() == null || reply.chart().nodes().stream().anyMatch(n -> n.slot() >= survey.cells().size())) {
            expired = true;
            return;
        }
        graph = reply.chart();
        plot = new ModuleBasinPlot(planner,survey,graph);
        group = new int[graph.nodes().size()];
        refresh(-1);
    }

    private void refresh(int keep) {
        groups = graph.circuits(thrown);
        Arrays.fill(group,-1);
        int best = -1;
        for (int r = 0; r < groups.size(); r++) {
            var cut = groups.get(r);
            for (int part : cut.members()) group[part] = r;
            if (best < 0 && (cut.shortReservoir()
                    || cut.loads() > 0 && graph.budget(cut,sky,pumps,full).balance() < 0)) best = r;
        }
        row = keep >= 0 && group[keep] >= 0 ? group[keep] : Math.max(0,best);
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void tick() {
        if (planner != ModulePlanner.current() || survey != planner.source)
            Minecraft.getInstance().gui.setScreen(null);
        else if (graph == null && ++age > 100) expired = true;
    }

    @Override public void onClose() {
        Minecraft.getInstance().gui.setScreen(planner == ModulePlanner.current() ? ledger : null);
    }

    private int hit(double px, double py) {
        double x = px - (width-W)/2, y = py - (height-H)/2;
        if (y >= 4 && y < 22 && x >= 283 && x < 304) return BACK;
        if (groups.isEmpty()) return -1;
        if (y >= 4 && y < 22) {
            if (x >= 125 && x < 173) return RESET;
            if (x >= 177 && x < 200 && row > 0) return LAST;
            if (x >= 255 && x < 278 && row+1 < groups.size()) return MORE;
        }
        if (y >= 25 && y < 44 && x >= 8 && x < 300) return (int)(x-8)/73;
        if (y >= 165 && y < 185) {
            if (x >= 151 && x < 224) return PUMP;
            if (x >= 226 && x < 300) return FILL;
        }
        int node = plot.hit(x-PLOT_X,y-PLOT_Y);
        return node < 0 ? -1 : NODE+node;
    }

    private void press(int tap) {
        if (tap == BACK) { onClose(); return; }
        if (groups.isEmpty()) return;
        if (tap >= NODE) {
            int i = tap-NODE;
            var n = graph.nodes().get(i);
            plot.select(i);
            if (n.kind() == Kind.VALVE || n.kind().dock()) {
                thrown.flip(n.slot());
                refresh(i);
            } else if (group[i] >= 0) row = group[i];
        } else if (tap >= 0 && tap < SKIES.length) sky = SKIES[tap];
        else switch (tap) {
            case LAST -> row = Math.max(0,row-1);
            case MORE -> row = Math.min(groups.size()-1,row+1);
            case PUMP -> pumps = !pumps;
            case FILL -> full = !full;
            case RESET -> {
                sky = Weather.NOON;
                pumps = full = true;
                thrown.clear();
                plot.select(-1);
                refresh(-1);
            }
        }
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
        if (!event.isLeftMouse()) return super.mouseClicked(event,twice);
        pressed = hit(event.x(),event.y());
        return pressed >= 0 || super.mouseClicked(event,twice);
    }

    @Override public boolean mouseReleased(MouseButtonEvent event) {
        if (!event.isLeftMouse() || pressed < 0) return super.mouseReleased(event);
        int tap = pressed;
        pressed = -1;
        if (tap == hit(event.x(),event.y())) press(tap);
        return true;
    }

    @Override public boolean keyPressed(KeyEvent event) {
        switch (event.key()) {
            case InputConstants.KEY_LEFT -> press(LAST);
            case InputConstants.KEY_RIGHT -> press(MORE);
            case InputConstants.KEY_TAB -> press((sky.ordinal()+1)%SKIES.length);
            default -> {
                if (!Minecraft.getInstance().options.keyInventory.matches(event)) return super.keyPressed(event);
                onClose();
            }
        }
        return true;
    }

    private void center(GuiGraphicsExtractor g, int x, int y, int w, Component label, int color) {
        WorkshopHud.text(g,label,x+Math.max(2,(w-font.width(label))/2),y,w-4,color);
    }

    private void switchKey(GuiGraphicsExtractor g, int x, int y, int w, String label, boolean on, boolean hover) {
        g.fill(x,y,x+w,y+19,hover ? 0xff315362 : on ? 0xff214453 : 0xff182b35);
        if (on) g.fill(x+1,y+17,x+w-1,y+19,BLUE);
        center(g,x,y+5,w,text("water."+label),on ? BLUE : TEXT);
    }

    private void reading(GuiGraphicsExtractor g, int x, int y, String label, int count, int rate, int color) {
        String value = EngineeringUnits.flowPerMinute(rate);
        int right = x+149-font.width(value);
        WorkshopHud.text(g,text("water."+label,count),x,y,right-x-4,DIM);
        g.text(font,value,right,y,color,false);
    }

    private void meter(GuiGraphicsExtractor g, int x, int y) {
        var cut = groups.get(row);
        var bill = graph.budget(cut,sky,pumps,full);
        int sign = bill.balance() < 0 ? RUST : GREEN;
        WorkshopHud.text(g,text("water.circuit",cut.bores(),cut.tanks()),x,y+1,149,BRASS);
        reading(g,x,y+18,"pumps",cut.pumps(),bill.pump(),GREEN);
        reading(g,x,y+33,"catch",cut.area(),bill.rain(),BLUE);
        reading(g,x,y+48,"loads",cut.loads(),bill.draw(),TEXT);
        g.fill(x,y+61,x+149,y+62,EDGE);
        reading(g,x,y+66,cut.variable() ? "partial" : "net",0,bill.balance(),sign);
        String amount = EngineeringUnits.volume(bill.usable());
        int end = x+149-font.width(amount);
        WorkshopHud.text(g,text("water.reserve"),x,y+84,end-x-3,DIM);
        g.text(font,amount,end,y+84,BLUE,false);
        g.fill(x,y+99,x+149,y+105,0xff071319);
        if (cut.capacity() > 0) {
            int held = (int)(149L*cut.locked()/cut.capacity());
            if (held > 0) g.fill(x,y+99,x+held,y+105,BRASS);
            if (full && held < 149) g.fill(x+held,y+99,x+149,y+105,BLUE);
        }
        if (g.mouseX() >= x && g.mouseX() < x+149 && g.mouseY() >= y+82 && g.mouseY() < y+110)
            g.setComponentTooltipForNextFrame(font,List.of(
                    text("water.protected",EngineeringUnits.volume(cut.locked()),EngineeringUnits.volume(cut.capacity())),
                    text("water.not_stock")),g.mouseX(),g.mouseY());
    }

    private void advice(GuiGraphicsExtractor g, int x, int y) {
        var cut = groups.get(row);
        var a = graph.budget(cut,sky,pumps,full);
        Component hint;
        int ink = BRASS;
        if (cut.tooLong()) hint = text("water.limit",ProcessWater.PIPE_LIMIT);
        else if (cut.shortReservoir()) {
            hint = text("water.bucket_tank", EngineeringUnits.volume(cut.minimumDraw()));
            ink = RUST;
        } else if (cut.pouring() > 0) {
            hint = text("water.bucket_limit",EngineeringUnits.flowPerMinute(cut.pouring()));
        } else if (cut.sharedDraw() > 0) hint = text("water.shared", EngineeringUnits.flowPerMinute(cut.sharedDraw()));
        else if (cut.variable()) hint = text("water.conditional");
        else if (a.balance() < 0) {
            hint = text("water.need",a.seconds(),a.extraPumps());
            ink = RUST;
        } else if (a.draw() == 0) hint = text("water.idle");
        else {
            hint = text("water.ok");
            ink = GREEN;
        }
        WorkshopHud.text(g,hint,x,y,W-16,ink);
        WorkshopHud.text(g,text("water.scope"),x,y+12,W-16,DIM);
        if (g.mouseY() >= y-1 && g.mouseY() < y+23 && g.mouseX() >= x && g.mouseX() < x+W-16)
            g.setComponentTooltipForNextFrame(font,List.of(text("water.method"),text("water.warning"),
                    text("water.forecast")),g.mouseX(),g.mouseY());
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        int x = (width-W)/2, y = (height-H)/2;
        int hover = hit(g.mouseX(),g.mouseY());
        g.fill(0,0,width,height,0x8a040c13);
        g.fill(x+3,y,x+W-3,y+H,INK);
        g.fill(x,y+3,x+W,y+H-3,INK);
        g.fill(x+5,y,x+W-5,y+1,EDGE);
        g.fill(x+5,y,x+71,y+2,BLUE);
        WorkshopHud.text(g,title,x+9,y+9,112,TEXT);
        center(g,x+283,y+9,21,Component.literal("×"),hover == BACK ? BRASS : TEXT);
        if (groups.isEmpty()) {
            String message = graph == null ? (expired ? "expired" : "reading") : "empty";
            center(g,x+8,y+102,W-16,text("water."+message),DIM);
            return;
        }
        switchKey(g,x+125,y+4,48,"reset",false,hover==RESET);
        center(g,x+177,y+9,23,Component.literal("<"),row == 0 ? EDGE : hover == LAST ? BRASS : TEXT);
        center(g,x+200,y+9,55,Component.literal((row+1)+" / "+groups.size()),BRASS);
        center(g,x+255,y+9,23,Component.literal(">"),row+1 == groups.size() ? EDGE : hover == MORE ? BRASS : TEXT);
        for (int i = 0; i < SKIES.length; i++)
            switchKey(g,x+8+73*i,y+25,72,LABELS[i],sky == SKIES[i],hover == i);
        plot.render(g,font,x+PLOT_X,y+PLOT_Y,thrown,group,row,hover-NODE,sky,pumps);
        meter(g,x+151,y+49);
        switchKey(g,x+151,y+165,73,pumps ? "power" : "outage",pumps,hover == PUMP);
        switchKey(g,x+226,y+165,74,full ? "full" : "dry",full,hover == FILL);
        advice(g,x+8,y+190);
    }
}
