package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.ModulePlanner.text;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.tki_sor.veilmatics.server.ModuleStock;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock;
import io.github.tki_sor.veilmatics.server.ModuleForecast;
import io.github.tki_sor.veilmatics.server.ModuleForecast.Bottleneck;
import io.github.tki_sor.veilmatics.server.ModuleNet.Material;
import io.github.tki_sor.veilmatics.server.ModuleNet.Ink;
import io.github.tki_sor.veilmatics.server.ModuleNet.Report;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;

/// The survey fixes part targets. While the ledger is open, count carried
/// stock locally and let the player opt this drawing into sealed-kit use.
/// No item here can be picked up. The server reprices after returning.
final class ModuleLedgerScreen extends Screen implements WorkshopSurface {
    private static final int W = 292, H = 199, ROWS = 5;
    private static final int PANEL = 0xff101c22, BLUE = 0xff213744, RIM = 0xff41596a;
    private static final int TEXT = 0xffe6eee9, PALE = 0xff9db4bd, BRASS = 0xffffc079, MINT = 0xff68e7c5;
    private static final int MATERIAL = 0, RATE = 1, TRIAL = 2, PREV = 3, NEXT = 4, EXIT = 5;
    private static final int SERVICE = 6, KITS = 7, CASES = 8, WATER = 9, ATLAS = 11, FEED = 12;
    private final boolean water;
    private final ModulePlanner planner;
    private final Report survey;
    private final List<Group> feeds;
    private final Report report;
    private final int copies;
    private List<Material> parts;
    private int packed, refresh;
    private record Group(int bound, int stations, boolean shared, List<Bottleneck> affected) {}
    private boolean rate;
    private int page, pressed = -1;

    static void open(ModulePlanner m) {
        var r = m.review != null && !m.review.cells().isEmpty() ? m.review : m.source;
        if (r != null) Minecraft.getInstance().gui.setScreen(new ModuleLedgerScreen(m,r));
        else ModuleTrialScreen.open(null,0);
    }

    private ModuleLedgerScreen(ModulePlanner m, Report r) {
        super(m.copies == 1 ? text("ledger") : text("ledger").copy().append(" ×" + m.copies));
        copies = m.copies;
        planner = m;
        report = r;
        // The survey has the original cell order; subsequent quotes only
        // carry rotated shells. Group only proven identical material sources.
        survey = m.source == null ? report : m.source;
        water = ModuleWaterScreen.supports(survey);
        feeds = survey.products().stream().map(product -> {
            var affected = survey.limits().stream().filter(l -> l.itemId() == product.item()).toList();
            var cuts = ModuleForecast.group(affected, slot ->
                    survey.cells().get(slot).shape().getBlock() instanceof MechanicalPressBlock);
            int bound = product.milliPerMinute();
            for (var cut : cuts) bound -= cut.ratedMilli() - cut.ceilingMilli();
            return new Group(bound * copies, affected.size() * copies, cuts.stream().anyMatch(Bottleneck::shared), cuts);
        }).toList();
        // A player can open this ledger before the first site reply. In
        // that case only the bill of materials needs expanding locally.
        var sorted = new ArrayList<>(report.parts());
        if (report == survey && copies > 1)
            sorted.replaceAll(p -> new Material(p.item(), p.count() * copies, p.held(), p.boxed()));
        if (!report.creative())
            sorted.sort(Comparator.comparingInt(p -> Math.min(0,p.held()-p.count())));
        parts = List.copyOf(sorted);
        supplies();
    }

    /// The atlas compares like-sized blueprints. Keep the individual
    /// bay with the first collision, or the one under the cursor.
    private Report site() {
        int unit = survey.cells().size();
        if (copies == 1 || unit == 0 || report.cells().size() != unit * copies) return report;
        var stride = planner.stride();
        int slot = report.pin().equals(planner.anchor()) ? 0 : copies - 1;
        for (int i = 0; i < report.cells().size(); i++) {
            var cell = report.cells().get(i);
            if (cell.issue() == io.github.tki_sor.veilmatics.server.ModuleIssue.CLEAR) continue;
            if (report.pin().offset(cell.offset(report.span(), planner.turn())).equals(report.problem())) {
                slot = i / unit;
                break;
            }
        }
        var cells = new ArrayList<Ink>(unit);
        for (int i = 0; i < unit; i++) {
            var cell = report.cells().get(slot * unit + i);
            cells.add(new Ink(survey.cells().get(i).key(), cell.shape(), cell.issue(), cell.pending(),
                    cell.joined(),cell.conflict(),0,List.of(),cell.kept()));
        }
        return new Report(report.sequence(), report.action(), report.ticket(), report.turns(),
                report.pin().offset(stride.multiply(slot)), report.problem(), report.issue(), survey.span(),
                List.copyOf(cells), survey.parts(), survey.products(), List.of(), survey.watts(), survey.supply(),
                report.creative());
    }

    private void supplies() {
        var player = Minecraft.getInstance().player;
        if (player == null || report.creative() || parts.isEmpty()) return;
        parts = ModuleStock.preview(player.getInventory(),parts);
        packed = parts.stream().mapToInt(Material::boxed).sum();
        refresh = 10;
    }

    private boolean cases() {
        return !report.creative() && (packed > 0 || planner.kits()) && !planner.busy();
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void tick() {
        if (planner != ModulePlanner.current()) onClose();
        else if (!rate && --refresh <= 0) supplies();
    }

    void firstTab() { rate = false; page = 0; }

    private void trial() { ModuleTrialScreen.open(this, report.ticket()); }

    private int pages() {
        return Math.max(1,Math.ceilDiv(rate ? report.products().size() : parts.size(), ROWS));
    }

    private int hit(double mouseX, double mouseY) {
        double x = mouseX - (width - W)/2, y = mouseY - (height - H)/2;
        if (y >= 4 && y < 22 && x >= W-24 && x < W-4) return EXIT;
        if (y >= 4 && y < 22 && x >= 223 && x < 266 && !survey.cells().isEmpty()) return ATLAS;
        if (water && y >= 4 && y < 22 && x >= 178 && x < 221) return WATER;
        if (y >= 4 && y < 22 && x >= 102 && x < 177 && planner.serviceable(survey)) return SERVICE;
        if (y >= 24 && y < 42 && x >= 7 && x < W-7) return (int)(x-7)*3/(W-14);
        if (rate && x >= 8 && x < W-8 && y >= 60 && y < 60+ROWS*22 && (y-60)%22 < 21) {
            int row = page*ROWS + (int)(y-60)/22;
            if (row < feeds.size() && !feeds.get(row).affected().isEmpty()) return FEED+row;
        }
        if (!rate && cases() && x >= 7 && x < 142 && y >= 43 && y < 59) return CASES;
        if (!rate && !parts.isEmpty() && y >= H-23 && y < H-4 && x >= 143 && x < 214) return KITS;
        if (y >= H-23 && y < H-4 && x >= W-72 && x < W-6) {
            if (x < W-53 && page > 0) return PREV;
            if (x >= W-25 && page+1 < pages()) return NEXT;
        }
        return -1;
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
        if (!event.isLeftMouse()) return super.mouseClicked(event, twice);
        pressed = hit(event.x(), event.y());
        return pressed >= 0 || super.mouseClicked(event, twice);
    }

    @Override public boolean mouseReleased(MouseButtonEvent event) {
        if (!event.isLeftMouse() || pressed < 0) return super.mouseReleased(event);
        int tap = pressed;
        pressed = -1;
        if (tap != hit(event.x(), event.y())) return true;
        if (tap >= FEED) {
            Minecraft.getInstance().gui.setScreen(new ModuleLimitScreen(this, planner, survey, feeds.get(tap-FEED).affected()));
            return true;
        }
        switch (tap) {
            case MATERIAL, RATE -> { rate = tap == RATE; page = 0; }
            case SERVICE -> {
                planner.prepareService();
                Minecraft.getInstance().gui.setScreen(new ModuleServiceScreen(this,planner,survey));
            }
            case TRIAL -> trial();
            case WATER -> ModuleWaterScreen.open(this,planner,survey);
            case ATLAS -> Minecraft.getInstance().gui.setScreen(new ModuleAtlasScreen(this,planner,survey,site()));
            case KITS -> ModulePackScreen.open(this, survey, copies);
            case CASES -> planner.toggleKits(survey);
            case PREV -> page--;
            case NEXT -> page++;
            case EXIT -> onClose();
        }
        return true;
    }

    @Override public boolean keyPressed(KeyEvent e) {
        if (Minecraft.getInstance().options.keyInventory.matches(e)) { onClose(); return true; }
        switch (e.key()) {
            case InputConstants.KEY_LEFT -> page = Math.max(0, page - 1);
            case InputConstants.KEY_RIGHT -> page = Math.min(pages() - 1, page + 1);
            case InputConstants.KEY_TAB -> { if (rate) trial(); else { rate = true; page = 0; } }
            default -> { return super.keyPressed(e); }
        }
        return true;
    }

    private void tail(GuiGraphicsExtractor g, Component label, int x, int y, int color) {
        g.text(font,label,x-font.width(label),y,color,false);
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        int x = (width-W)/2, y = (height-H)/2;
        int hover = hit(g.mouseX(), g.mouseY());
        g.fill(0,0,width,height,0x8a040c13);
        g.fill(x+4,y,x+W-4,y+H,PANEL);
        g.fill(x,y+4,x+4,y+H-4,PANEL);
        g.fill(x+W-4,y+4,x+W,y+H-4,PANEL);
        g.fill(x+5,y,x+51,y+2,BRASS);
        g.fill(x+52,y,x+W-5,y+1,RIM);
        WorkshopHud.text(g,title,x+10,y+9,planner.serviceable(survey) ? 89 : 162,TEXT);
        if (water) {
            var label = text("water.tab");
            g.fill(x+178,y+4,x+221,y+22,hover==WATER ? 0xff285260 : 0xff1d343f);
            g.fill(x+178,y+20,x+221,y+21,hover==WATER ? MINT : RIM);
            WorkshopHud.text(g,label,x+178+Math.max(2,(43-font.width(label))/2),y+9,39,0xff70d9ec);
            if (hover==WATER) g.setTooltipForNextFrame(text("water.tab_tip"),g.mouseX(),g.mouseY());
        }
        if (planner.serviceable(survey)) {
            var tool = text("service.work");
            g.fill(x+102,y+4,x+177,y+22,hover==SERVICE ? 0xff31505c : 0xff1f333c);
            g.fill(x+102,y+20,x+177,y+21,hover==SERVICE ? BRASS : RIM);
            WorkshopHud.text(g,tool,x+102+Math.max(3,(75-font.width(tool))/2),y+9,70,BRASS);
            if (hover==SERVICE) g.setTooltipForNextFrame(text("service.tip"),g.mouseX(),g.mouseY());
        }
        var span = survey.span().turn(planner.turns);
        if (!water) tail(g,Component.literal(Integer.toString(survey.cells().size() * copies)),x+216,y+9,PALE);
        if (!survey.cells().isEmpty()) {
            var tab = text("atlas.tab");
            g.fill(x+223,y+4,x+266,y+22,hover==ATLAS ? 0xff285260 : 0xff1d343f);
            g.fill(x+223,y+20,x+266,y+21,hover==ATLAS ? MINT : RIM);
            WorkshopHud.text(g,tab,x+223+Math.max(2,(43-font.width(tab))/2),y+9,39,0xff96d3f3);
            if (hover==ATLAS) g.setComponentTooltipForNextFrame(font,List.of(
                    text("atlas.title",span.width(),span.depth(),span.height()),text("atlas.tip")),
                    g.mouseX(),g.mouseY());
        }
        g.text(font,"×",x+W-17,y+9,hover == EXIT ? BRASS : TEXT,false);
        for (int k = 0; k < 3; k++) {
            int a = x + 7 + Math.ceilDiv((W-14)*k,3);
            int w = x + 7 + Math.ceilDiv((W-14)*(k+1),3) - a;
            boolean active = k == (rate ? RATE : MATERIAL);
            g.fill(a,y+24,a+w-1,y+42,active || hover == k ? BLUE : 0xff182830);
            if (active) g.fill(a+3,y+41,a+w-4,y+42,MINT);
            Component tab = text(k == RATE ? "nameplate" : k == TRIAL ? "runs" : "materials");
            g.text(font,tab,a+(w-font.width(tab))/2,y+29,active ? MINT : PALE,false);
        }
        int n = rate ? report.products().size() : parts.size();
        Component name = null;
        List<Component> description = null;
        if (!rate) {
            if (cases()) {
                boolean on = planner.kits();
                g.fill(x+7,y+43,x+142,y+59,hover == CASES ? 0xff31505c : 0xff16272f);
                g.fill(x+11,y+47,x+19,y+55,on ? MINT : PALE);
                g.fill(x+12,y+48,x+18,y+54,PANEL);
                if (on) g.fill(x+13,y+49,x+17,y+53,MINT);
                var title = packed == 0 ? text("cases.empty") : text(on ? "cases.on" : "cases.off",packed);
                WorkshopHud.text(g,title,x+24,y+47,115,on ? MINT : BRASS);
                if (hover == CASES) description = List.of(text("cases.info"),text("cases.order"),text("cases.limit"));
            } else g.text(font,text("part"),x+11,y+47,PALE,false);
            tail(g,text("available"),x+W-63,y+47,PALE);
            tail(g,text("deficit"),x+W-12,y+47,BRASS);
        } else {
            var load = text("power", EngineeringUnits.power(survey.watts() * copies));
            var generation = text("supply", EngineeringUnits.power(survey.supply() * copies));
            WorkshopHud.text(g,load,x+11,y+47,W/2-15,BRASS);
            tail(g,generation,x+W-12,y+47,MINT);
        }
        if (n == 0) WorkshopHud.text(g,text("unrated"),x+13,y+101,W-26,PALE);
        for (int i = 0; i < ROWS && i + page*ROWS < n; i++) {
            int row = page*ROWS + i, t = y + 60 + i * 22;
            int item = rate ? report.products().get(row).item() : parts.get(row).item();
            var stack = Item.byId(item).getDefaultInstance();
            boolean lit = g.mouseX() >= x+8 && g.mouseX() < x+W-8 && g.mouseY() >= t && g.mouseY() < t+21;
            if (lit) name = stack.getHoverName();
            g.fill(x+7,t,x+W-7,t+21,lit ? BLUE : (i & 1) == 0 ? 0xff18272e : 0xff14212a);
            g.item(stack, x+11,t+2);
            if (rate) {
                var value = survey.products().get(row);
                var throughput = Component.literal(EngineeringUnits.perMinute(value.milliPerMinute() * copies / 1000d));
                var group = feeds.get(row);
                if (group.affected().isEmpty()) {
                    WorkshopHud.text(g,stack.getHoverName(),x+33,t+6,W-50-font.width(throughput),TEXT);
                    tail(g,throughput,x+W-12,t+6,MINT);
                } else {
                    var bounded = text(group.shared() ? "feed.pooled" : "feed.limit",EngineeringUnits.perMinute(group.bound()/1000d));
                    var nominal = text("feed.rated",throughput);
                    int wide = Math.max(font.width(bounded), font.width(nominal));
                    WorkshopHud.text(g,stack.getHoverName(),x+33,t+6,W-50-wide,TEXT);
                    tail(g,nominal,x+W-12,t+1,PALE);
                    tail(g,bounded,x+W-12,t+11,BRASS);
                    g.fill(x+7,t+1,x+9,t+19,BRASS);
                    if (lit) description = List.of(stack.getHoverName(),nominal,bounded,
                            text(group.shared() ? "feed.pool_hint" : "feed.hint", group.stations()));
                }
            } else {
                var part = parts.get(row);
                boolean sealed = planner.kits() && part.boxed() > 0;
                int have = planner.kits() ? part.held() : part.loose();
                int lack = report.creative() ? 0 : Math.max(0,part.count() - have);
                String from = sealed ? part.loose()+"+"+part.boxed() : String.valueOf(have);
                var count = Component.literal((report.creative() ? "∞" : from)+" / "+part.count());
                if (lit && part.boxed() > 0) description = List.of(stack.getHoverName(),
                        text("cases.row",part.loose(),part.boxed()),text("cases.order"));
                WorkshopHud.text(g,stack.getHoverName(),x+33,t+6,W-104-font.width(count),TEXT);
                tail(g,count,x+W-63,t+6,sealed ? MINT : PALE);
                tail(g,Component.literal(lack == 0 ? "—" : "+"+lack),x+W-12,t+6,lack == 0 ? MINT : BRASS);
            }
        }
        g.fill(x+8,y+172,x+W-8,y+173,RIM);
        Component summary = rate ? text("theory") : report.creative() ? text("creative")
                : text("balance",parts.stream().mapToInt(p ->
                        Math.max(0,p.count()-(planner.kits()?p.held():p.loose()))).sum());
        WorkshopHud.text(g,summary,x+11,y+181,rate || parts.isEmpty() ? W-88 : 128,PALE);
        if (!rate && !parts.isEmpty()) {
            var clip = text("kit.label");
            g.fill(x+143,y+H-23,x+214,y+H-4,hover == KITS ? 0xff31505c : BLUE);
            g.fill(x+143,y+H-5,x+214,y+H-4,hover == KITS ? MINT : RIM);
            WorkshopHud.text(g,clip,x+143+Math.max(3,(71-font.width(clip))/2),y+181,66,MINT);
            if (hover == KITS) g.setTooltipForNextFrame(text("kit.tip"),g.mouseX(),g.mouseY());
        }
        g.text(font,"<",x+W-66,y+181,page == 0 ? RIM : hover == PREV ? MINT : TEXT,false);
        var index = Component.literal((page+1)+"/"+pages());
        g.text(font,index,x+W-39-font.width(index)/2,y+181,PALE,false);
        g.text(font,">",x+W-18,y+181,page+1>=pages() ? RIM : hover == NEXT ? MINT : TEXT,false);
        if (description != null) g.setComponentTooltipForNextFrame(font,description,g.mouseX(),g.mouseY());
        else if (name != null) g.setTooltipForNextFrame(name,g.mouseX(),g.mouseY());
    }
}
