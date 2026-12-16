package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.server.FlowChartMenu;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.neoforged.neoforge.client.event.RegisterClientTooltipComponentFactoriesEvent;
import io.github.tki_sor.veilmatics.server.FlowChartItem;
import io.github.tki_sor.veilmatics.simulation.HydraulicReed;
import io.github.tki_sor.veilmatics.simulation.TraceRoll;
import io.github.tki_sor.veilmatics.simulation.FlowChart;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;


/// Measure any interval on a tear-off. The two rulers, the zero-flow search
/// and the pocket preview read the same signed, half-second receipts.
/// No packet or chunk is requested when an operator moves either ruler.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class FlowChartScreen extends AbstractContainerScreen<FlowChartMenu> implements WorkshopSurface {
    private static final int W = 288, H = 184, X = 38, TOP = 35, TRACK = 16, WIDTH = FlowChart.SIZE * 2;
    private static final int CREAM = 0xffffdfb0, STEEL = 0xffb3cad0, GOLD = 0xffffc263;
    private static final int TYPE = 0xff503f36, DULL = 0xff966c45, TEAL = 0xff12616e, FIRE = 0xff982e20,
            RUST = 0xffa35116, PLUM = 0xff674773, LINE = 0xffb49361;
    private static final int FULL = 1, PAUSE = 2, FOLLOW = 3, GUIDE = 4;
    private static final int CHANGE = 5, GAIN = 6, PRINT = 7, RACK = 8;
    private static final int[] PENS = { 0xff79e3d2, 0xffffc16d, 0xffd99bf1, 0xffff7252 };
    private boolean cutting;
    private int gear;
    private HydraulicReed reed;
    private TraceRoll punched;

    public TraceRoll trial() {
        if (!cutting) return TraceRoll.BLANK;
        prepare();
        return punched;
    }

    public int selectedPort() { return lane; }
    public int point() { return cursor; }
    public int trialTime() { return (cursor - Math.min(cursor,pin)) * FlowChart.STEP; }

    private void prepare() {
        var next = new HydraulicReed(Math.min(pin, cursor), Math.max(pin, cursor), lane, gear);
        if (next.equals(reed)) return;
        reed = next;
        punched = reed.punch(chart);
    }

    /// Keep the actual rulers visible over the raw chart. Only the four
    /// new contact lanes below them are expanded to fit the selected cut.
    private void strip(GuiGraphicsExtractor g) {
        prepare();
        int x = 13, end = 196;
        if (punched.blank()) return;
        for (int i = 0; i < TraceRoll.CHANNELS; ++i) {
            int base = 155 + 6 * i;
            g.fill(x,base,end,base+1,0xff304654);
            g.fill(x,base-3,x+3,base,PENS[i]);
            int left = x + 6;
            for (int j = 0; j < punched.points().size(); j++) {
                int until = j == punched.changes() ? punched.ticks() : punched.time(j+1);
                int right = x + 6 + (end-x-6)*until/punched.ticks();
                int level = punched.level(j,i);
                if (level > 0 && right > left)
                    g.fill(left,base-Math.ceilDiv(level*4,15),right,base,PENS[i]);
                left = right;
            }
        }
        int pos = x+6+(end-x-6)*(cursor-reed.first())*FlowChart.STEP/punched.ticks();
        g.fill(pos,150,pos+1,175,0x99ffffff);
        int ack = menu.receipt();
        stamp(g,FlowChartMenu.range(reed),240,150,73,hover==GAIN?GOLD:CREAM);
        stamp(g,word("ticket."+ack),240,166,74,ack==FlowChartMenu.PRINTED?PENS[0]:
                ack!=0?PENS[3]:hover==PRINT?GOLD:STEEL);
        if (hover==PRINT || hover==GAIN) {
            int y=hover==PRINT?176:161;
            g.fill(205,y,275,y+1,ack==FlowChartMenu.PRINTED && hover==PRINT?PENS[0]:GOLD);
        }
    }

    private List<Component> previewNotes(int key) {
        if (key==CHANGE)
            return List.of(word("rewind"),word("reader"),word("contact_price"));
        if (key==GAIN) return List.of(word("gain"),word("gain_hint"),word("contact_note"));
        if (key==PRINT) return List.of(word("issued."+menu.receipt()),word("contact_price"),word("reader"));
        int i = punched.indexAt((cursor-reed.first())*FlowChart.STEP);
        return List.of(word("ruler",EDGES[lane],punched.level(i,0),punched.level(i,1),
                punched.level(i,2),punched.level(i,3)),word("blue"),word("violet"),word("contact_note"));
    }

    private static final int LABEL = 10, ROLL = 20, RECEIPT = 30;
    private static final Identifier PAPER = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,
            "textures/gui/flow_chart.png");
    private static final Component[] EDGES = java.util.Arrays.stream(Direction.values()).map(d ->
            Component.translatable("factory.veilmatics.side." + d.getSerializedName())).toArray(Component[]::new);
    private static final Component IN = word("in"), OUT = word("out"), EMPTY = Component.literal("·");
    private static final Component[] CONTROLS = {EMPTY, word("all"), word("gap"), word("event")};

    private final FlowChart chart;
    private final Component caption;
    private final Component[] amounts = new Component[FlowChart.PORTS * 2];
    private final FlowChart.Span[] totals = new FlowChart.Span[FlowChart.PORTS];
    private int peak, lane, pin, cursor, pressed, dragging, hover;
    private int oldLane = -1, oldPin = -1, oldPoint = -1;
    private long hoverAt;
    private Component time, sample;
    private List<Component> detail = List.of();

    public FlowChartScreen(FlowChartMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, W, H);
        chart = menu.sheet();
        cursor = chart.teeth() - 1;
        caption = word("caption", medium(chart), duration(chart.ticks()));
        long best = -1;
        for (int p = 0; p < FlowChart.PORTS; p++) {
            var s = chart.span(0, cursor, p);
            if (s.out() > best || best == 0 && s.in() > 0) {
                best = s.out();
                lane = p;
            }
        }
        peak = peak(chart);
    }

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.MENU_SCREEN, Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "flow_chart"),
                () -> (MenuScreens.ScreenConstructor<FlowChartMenu, FlowChartScreen>) FlowChartScreen::new);
    }

    @SubscribeEvent public static void tooltip(RegisterClientTooltipComponentFactoriesEvent event) {
        event.register(FlowChartItem.Thumbnail.class, page -> new Miniature(page.chart()));
    }

    @Override protected void init() {
        super.init();
        dragging = pressed = hover = 0;
    }

    private static Component word(String key, Object... args) {
        return Component.translatable("hydrogram.veilmatics." + key, args);
    }

    private static Component medium(FlowChart chart) {
        return Component.translatable("status.veilmatics.flow_vane." + (chart.hot() ? "hot" : "water"));
    }

    private static String duration(int ticks) { return EngineeringUnits.duration(Electrical.seconds(ticks)); }

    private static Component value(long mb) {
        if (mb == 0) return EMPTY;
        if (mb < 1_000_000) return Component.literal(EngineeringUnits.volume((int)mb));
        return Component.literal(EngineeringUnits.number(mb / 1000000.0) + " kB");
    }

    private void update() {
        if (cursor == oldPoint && pin == oldPin && lane == oldLane) return;
        int a = Math.min(pin,cursor), b = Math.max(pin,cursor);
        if (cursor != oldPoint || pin != oldPin) {
            for (int p=0; p<FlowChart.PORTS; ++p) {
                var s = chart.span(a,b,p);
                totals[p] = s;
                amounts[p*2] = value(s.in());
                amounts[p*2+1] = value(s.out());
            }
            time = Component.literal(duration(a * FlowChart.STEP) + " / " + duration(chart.stop(b)));
        }
        var mark = totals[lane];
        var incoming = chart.mb(cursor,lane,false);
        var outgoing = chart.mb(cursor,lane,true);
        sample = word("sample", EDGES[lane], value(incoming), value(outgoing));
        detail = List.of(word("where", EDGES[lane], duration(cursor*FlowChart.STEP), duration(chart.stop(cursor))),
                word("pulse", incoming, outgoing),
                word("sum", duration(mark.width()), mark.in(), mark.out()),
                word("quiet", mark.pulses(), duration(mark.dryTicks())),
                word("scale", peak));
        oldPoint = cursor;
        oldLane = lane;
        oldPin = pin;
    }

    private int target(double x, double y) {
        if (x < 7 || x >= W-7 || y < 3 || y >= H-4) return 0;
        if (x >= 9 && x < 95 && y >= 4 && y < 19) return 0;
        if (y >= 132 && y < 147 && x >= 202) return CHANGE;
        if (y >= 147 && cutting) return x < 202 ? RACK : y < 164 ? GAIN : PRINT;
        if (y >= 147) return x < 47 ? FULL : x < 91 ? PAUSE : x < 134 ? FOLLOW : GUIDE;
        if (y < TOP || y >= TOP+TRACK*FlowChart.PORTS) return GUIDE;
        return (x < X ? LABEL : x >= X+WIDTH ? RECEIPT : ROLL) + (int)(y-TOP)/TRACK;
    }

    private int position(double x) {
        return Math.clamp((int)((x-X)*chart.teeth()/WIDTH),0,chart.teeth()-1);
    }

    private void ruler(double x) {
        if (dragging == 1) cursor = position(x);
        else pin = position(x);
        hoverAt = System.nanoTime();
    }

    private int ink(int i) {
        return (chart.mb(i,lane,false) > 0 ? 1 : 0) | (chart.mb(i,lane,true) > 0 ? 2 : 0);
    }

    private void press(int key) {
        if (key==CHANGE) cutting = !cutting;
        if (key==GAIN) gear = (gear+1) % HydraulicReed.GEARS;
        if (key==PRINT && menu.receipt()!=FlowChartMenu.PRINTED && minecraft.gameMode!=null) {
            prepare();
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId,reed.pack());
        }
        if (key == FULL) {
            pin = 0;
            cursor = chart.teeth()-1;
        } else if (key == PAUSE) {
            int longest = 0;
            for (int i=0; i<chart.teeth();) {
                if (ink(i) != 0) { i++; continue; }
                int a = i;
                while (i < chart.teeth() && ink(i) == 0) i++;
                int ticks = chart.stop(i-1) - a*FlowChart.STEP;
                if (ticks > longest) {
                    longest = ticks;
                    pin = a;
                    cursor = i-1;
                }
            }
            if (longest == 0) press(FULL);
        } else if (key == FOLLOW) {
            for (int offset=1; offset<=chart.teeth(); ++offset) {
                int next = (cursor+offset)%chart.teeth();
                if (next > 0 && ink(next-1) != ink(next)) {
                    pin = next-1;
                    cursor = next;
                    break;
                }
            }
        } else if (key >= LABEL) lane = key%10;
        hoverAt = System.nanoTime();
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
        double x=event.x()-leftPos, y=event.y()-topPos;
        int key = target(x,y);
        if (key == 0 || !event.isLeftMouse() && !event.isRightMouse()) return super.mouseClicked(event,twice);
        if (key >= ROLL && key < RECEIPT) {
            lane = key-ROLL;
            dragging = event.isRightMouse() ? 2 : 1;
            ruler(x);
        } else if (event.isLeftMouse()) pressed = key;
        return true;
    }

    @Override public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (dragging == 0) return super.mouseDragged(event,dx,dy);
        ruler(event.x()-leftPos);
        return true;
    }

    @Override public boolean mouseReleased(MouseButtonEvent event) {
        if (dragging != 0 && (event.isLeftMouse() && dragging == 1 || event.isRightMouse() && dragging == 2)) {
            ruler(event.x()-leftPos);
            dragging = 0;
            return true;
        }
        if (pressed == 0 || !event.isLeftMouse()) return super.mouseReleased(event);
        if (pressed == target(event.x()-leftPos,event.y()-topPos)) press(pressed);
        pressed = 0;
        return true;
    }

    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (target(x-leftPos,y-topPos) < LABEL || dy == 0) return super.mouseScrolled(x,y,dx,dy);
        cursor = Math.clamp(cursor+(dy>0?-1:1),0,chart.teeth()-1);
        hoverAt = System.nanoTime();
        return true;
    }

    @Override public boolean keyPressed(KeyEvent event) {
        switch (event.key()) {
            case InputConstants.KEY_LEFT -> cursor = Math.max(cursor-1,0);
            case InputConstants.KEY_RIGHT -> cursor = Math.min(cursor+1,chart.teeth()-1);
            case InputConstants.KEY_UP -> lane = Math.floorMod(lane-1,FlowChart.PORTS);
            case InputConstants.KEY_DOWN -> lane = (lane+1)%FlowChart.PORTS;
            case InputConstants.KEY_HOME -> press(FULL);
            case InputConstants.KEY_END -> press(PAUSE);
            case InputConstants.KEY_SPACE -> pin = cursor;
            default -> { return super.keyPressed(event); }
        }
        hoverAt = System.nanoTime();
        return true;
    }

    private static int peak(FlowChart chart) {
        int max = 0;
        for (int value : chart.counts()) max = Math.max(max,value);
        return max;
    }

    private static void bars(GuiGraphicsExtractor g, FlowChart chart, int lane, int start, int width,
                             int centre, int height, int peak) {
        if (peak == 0) return;
        int inlet = chart.hot() ? FIRE : TEAL;
        int exit = chart.hot() ? PLUM : RUST;
        int previousIn = 0, previousOut = 0, xIn = start, xOut = start;
        for (int t = 0; t <= chart.teeth(); ++t) {
            int x = start + t * width / chart.teeth();
            int in = t == chart.teeth() ? 0 : Math.toIntExact(Math.ceilDiv((long)chart.mb(t,lane,false)*height,peak));
            int out = t == chart.teeth() ? 0 : Math.toIntExact(Math.ceilDiv((long)chart.mb(t,lane,true)*height,peak));
            if (in != previousIn) {
                if (previousIn>0) g.fill(xIn,centre-previousIn,x,centre,inlet);
                previousIn = in;
                xIn = x;
            }
            if (out != previousOut) {
                if (previousOut>0) g.fill(xOut,centre+1,x,centre+1+previousOut,exit);
                previousOut = out;
                xOut = x;
            }
        }
    }

    private void stamp(GuiGraphicsExtractor g, Component label, int centre, int y, int room, int color) {
        int pixels = font.width(label);
        if (pixels <= room) g.text(font,label,centre-pixels/2,y,color,false);
        else {
            float scale = Math.max(.5F, room/(float)pixels);
            g.pose().pushMatrix();
            g.pose().translate(centre-room*.5F, y+(1-scale)*4F);
            g.pose().scale(scale,scale);
            var line = font.plainSubstrByWidth(label.getString(),Math.round(room/scale));
            g.text(font,line,0,0,color,false);
            g.pose().popMatrix();
        }
    }

    private void graph(GuiGraphicsExtractor g) {
        int last = TOP + TRACK*FlowChart.PORTS;
        int left = X+Math.min(pin,cursor)*WIDTH/chart.teeth();
        int right = X+(Math.max(pin,cursor)+1)*WIDTH/chart.teeth();
        if (left>X) g.fill(X,TOP,left,last,0x21302015);
        if (right<X+WIDTH) g.fill(right,TOP,X+WIDTH,last,0x21302015);
        int ink = chart.hot()?FIRE:TEAL, rust = chart.hot()?PLUM:RUST;
        int stripe = Math.max(1,(int)Math.ceil(chart.teeth()/8.0));
        for (int t=0; t<chart.teeth();t+=stripe) {
            int x=X+t*WIDTH/chart.teeth();
            g.fill(x,TOP,x+1,last,0x3d836234);
            g.fill(x,last+1,x+1,last+3,DULL);
        }
        stamp(g,IN,220,25,34,ink);
        stamp(g,OUT,259,25,35,rust);
        for (int p=0;p<FlowChart.PORTS;++p) {
            int centre = TOP+p*TRACK+7;
            boolean selected=p==lane;
            if (selected) {
                g.fill(10,centre-7,278,centre+8,0x3811afb9);
                g.fill(9,centre-7,12,centre+8,ink);
            }
            if (hover>=LABEL && hover%10==p) g.fill(12,centre+7,278,centre+8,DULL);
            stamp(g,EDGES[p],24,centre-4,24,selected?TEAL:TYPE);
            g.fill(X,centre,X+WIDTH,centre+1,LINE);
            bars(g,chart,p,X,WIDTH,centre,6,peak);
            stamp(g,amounts[p*2],220,centre-4,36,ink);
            stamp(g,amounts[p*2+1],259,centre-4,36,rust);
        }
        int a = X+(pin*2+1)*WIDTH/(2*chart.teeth());
        int b = X+(cursor*2+1)*WIDTH/(2*chart.teeth());
        g.fill(a,TOP-1,a+1,last+1,RUST);
        g.fill(a-2,TOP-3,a+3,TOP+1,RUST);
        g.fill(a-1,TOP+1,a+2,TOP+3,RUST);
        g.fill(b,TOP,b+1,last+2,0xff283449);
        g.fill(b-2,last,b+3,last+3,0xff283449);
        g.fill(b-1,last-2,b+2,last,0xff283449);
        stamp(g,time,118,135,130,TYPE);
    }

    @Override public void extractBackground(GuiGraphicsExtractor g) {
        super.extractBackground(g);
        int key=target(g.mouseX()-leftPos,g.mouseY()-topPos);
        if (key!=hover) {
            hover=key;
            hoverAt=System.nanoTime();
        }
        update();
        g.pose().pushMatrix();
        g.pose().translate(leftPos,topPos);
        g.blit(GuiPipeline.TEXTURED,PAPER,0,0,0,0,W,H,W,H);
        WorkshopHud.text(g,title,24,8,108,CREAM);
        ProcessArt.text(g,caption,206,8,127,chart.hot()?GOLD:0xff82e2e1);
        stamp(g,word("face"),24,25,28,DULL);
        stamp(g,word("legend"),115,24,151,DULL);
        graph(g);
        stamp(g, word(cutting?"close":"punch"),240,135,72,key==CHANGE?TEAL:TYPE);
        g.fill(207,145,273,146,key==CHANGE?TEAL:DULL);
        if (cutting) strip(g);
        else for(int i=1;i<=3;i++) {
            int x=27+43*(i-1);
            if (key==i) g.fill(x-18,174,x+18,175,GOLD);
            ProcessArt.text(g,CONTROLS[i],x,160+(pressed==i?1:0),36,key==i?GOLD:CREAM);
        }
        if (!cutting) ProcessArt.text(g,sample,207,153,136,GOLD);
        if (!cutting) ProcessArt.text(g,word("silence",duration(totals[lane].dryTicks())),207,167,136,STEEL);
        g.pose().popMatrix();
        if (key != 0 && dragging==0 && pressed==0 && System.nanoTime()-hoverAt>460_000_000L) {
            List<Component> note;
            if (key>=LABEL) {
                int p=key%10;
                if (p==lane) note=detail;
                else {
                    var scope=totals[p];
                    note=List.of(EDGES[p],word("sum",duration(scope.width()),scope.in(),scope.out()),word("pick"));
                }
            } else if (key==GUIDE) note=List.of(word("handles"),word("wheel"),word("counter"));
            else if (key>=CHANGE) note=previewNotes(key);
            else note=List.of(word("key."+key),word("handles"));
            g.setComponentTooltipForNextFrame(font,note,g.mouseX(),g.mouseY());
        }
    }

    @Override protected void extractLabels(GuiGraphicsExtractor g) {}

    private static final class Miniature implements ClientTooltipComponent {
        private final FlowChart chart;
        private final int peak;
        private final Component caption;
        Miniature(FlowChart chart) {
            this.chart=chart;
            peak=peak(chart);
            caption=word("caption",medium(chart),duration(chart.ticks()));
        }
        @Override public int getWidth(Font font) { return 180; }
        @Override public int getHeight(Font font) { return 77; }
        @Override public void extractImage(Font font, int x, int y, int width, int height, GuiGraphicsExtractor g) {
            g.fill(x,y,x+180,y+74,0xff885f38);
            g.fill(x+1,y+1,x+179,y+73,0xffffeac2);
            g.text(font,caption,x+7,y+4,TYPE,false);
            for (int p=0;p<FlowChart.PORTS;p++) {
                int line = y+19+9*p;
                g.fill(x+9,line,x+171,line+1,LINE);
                bars(g,chart,p,x+10,160,line,3,peak);
            }
            for (int i=1;i<=7;i++) {
                g.fill(x+2,y+9*i,x+5,y+9*i+3,DULL);
                g.fill(x+175,y+9*i,x+178,y+9*i+3,DULL);
            }
        }
    }
}
