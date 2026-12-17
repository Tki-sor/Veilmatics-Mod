package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.ModulePlanner.text;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.tki_sor.veilmatics.server.ModuleBench;
import io.github.tki_sor.veilmatics.server.ModuleRace;
import io.github.tki_sor.veilmatics.server.ModuleTrial;
import io.github.tki_sor.veilmatics.server.ModuleTrial.Log;
import io.github.tki_sor.veilmatics.server.ModuleTrial.Station;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import org.jspecify.annotations.Nullable;

/// A rolling side-by-side trial of corresponding stations. No averaging of
/// different products. The production group is live while this screen is open.
final class ModuleTrialScreen extends Screen implements WorkshopSurface {
    private static final int W = 304, H = 218, ROWS = 5;
    private static final int COL = 70, LEFT = 87;
    private static final int TOP = 63, LINE = 25;
    private static final int INK = 0xff101c22, ROW = 0xff18272e, HOT = 0xff213744, RIM = 0xff41596a;
    private static final int WHITE = 0xffe6eee9, PALE = 0xff9db4bd, GOLD = 0xffffc079;
    private static final int GREEN = 0xff68e7c5, BLUE = 0xff8ecff2;
    private static final int EXIT = 1, OLDER = 2, NEWER = 3, UP = 4, DOWN = 5;
    private static final int CLOCK = 10;
    private static int counter;
    private final @Nullable ModuleLedgerScreen parent;
    private final long ticket;
    private @Nullable Log log;
    private int sequence, age, sent = -20, arrived, previous, page;
    private int pressed = -1;
    private boolean pending;

    static void open(@Nullable ModuleLedgerScreen parent, long ticket) {
        Minecraft.getInstance().gui.setScreen(new ModuleTrialScreen(parent, ticket));
    }

    private ModuleTrialScreen(@Nullable ModuleLedgerScreen back, long ticket) {
        super(text("run"));
        this.parent = back;
        this.ticket = ticket;
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void onClose() {
        Minecraft.getInstance().gui.setScreen(ModulePlanner.active() ? parent : null);
    }

    @Override public void tick() {
        if (!ModulePlanner.active()) { onClose(); return; }
        age++;
        if (age - sent < (pending ? 60 : 20)) return;
        request();
    }

    private void request() {
        if (counter == Integer.MAX_VALUE) counter = 0;
        pending = true;
        sent = age;
        sequence = ++counter;
        ClientPacketDistributor.sendToServer(new ModuleTrial.Ask(sequence, ticket, previous));
    }

    void receive(Log update) {
        if (!pending || update.sequence() != sequence) return;
        if (!update.invalid() && (ticket > 0 && ticket != update.ticket() || update.previous() != previous)) return;
        pending = false;
        arrived = age;
        log = update;
        page = Math.min(page, pages()-1);
    }

    private int pages() {
        return log == null ? 1 : Math.max(1, Math.ceilDiv(log.stations().size(), ROWS));
    }

    private boolean eligible(int i) {
        if (log == null || log.invalid() || log.previous() != previous || age - arrived > 65
                || i < 0 || i >= log.stations().size()) return false;
        var unit = log.stations().get(i);
        return !unit.supply() && ModuleRace.supports(unit.machine())
                && (log.count() > 0 || unit.origin().stop() != ModuleBench.Stop.DRAWING);
    }

    private boolean enabled(int key) {
        if (key >= CLOCK) return eligible(key - CLOCK);
        return switch (key) {
            case OLDER -> log != null && previous + 1 < Math.min(log.count(), ModuleTrial.COPIES);
            case NEWER -> previous > 0;
            case UP -> page > 0;
            case DOWN -> page + 1 < pages();
            case EXIT -> true;
            default -> false;
        };
    }

    private int hit(double mouseX, double mouseY) {
        double x = mouseX - (width-W)/2, y = mouseY - (height-H)/2;
        if (y >= 3 && y < 22) {
            if (x >= W-26 && x < W-4) return EXIT;
            if (x >= W-111 && x < W-91) return OLDER;
            if (x >= W-51 && x < W-31) return NEWER;
        } else if (x >= 7 && x < LEFT && y >= TOP && y < TOP + ROWS * LINE && (y - TOP) % LINE < LINE - 1) {
            int i = page * ROWS + (int) (y - TOP) / LINE;
            if (eligible(i)) return CLOCK + i;
        } else if (y >= H-24 && y < H-4) {
            if (x >= W-79 && x < W-59) return UP;
            if (x >= W-27 && x < W-6) return DOWN;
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
        int click = pressed;
        pressed = -1;
        if (click == hit(event.x(), event.y())) use(click);
        return true;
    }

    private void use(int key) {
        if (!enabled(key)) return;
        if (key >= CLOCK && log != null) {
            pending = false;
            sent = age - 20;
            Minecraft.getInstance().gui.setScreen(new ModuleRaceScreen(this, log, key - CLOCK));
            return;
        }
        switch (key) {
            case OLDER, NEWER -> {
                previous += key == OLDER ? 1 : -1;
                // Only publish the new column after its own acknowledgement.
                // Coalesce rapid turns instead of submitting an unbounded burst.
                pending = false;
                sent = Math.min(sent, age-10);
            }
            case UP -> page--;
            case DOWN -> page++;
            case EXIT -> onClose();
        }
    }

    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (dy == 0) return super.mouseScrolled(x, y, dx, dy);
        use(dy > 0 ? UP : DOWN);
        return true;
    }

    @Override public boolean keyPressed(KeyEvent event) {
        if (Minecraft.getInstance().options.keyInventory.matches(event)) { onClose(); return true; }
        switch (event.key()) {
            case InputConstants.KEY_UP -> use(UP);
            case InputConstants.KEY_DOWN -> use(DOWN);
            case InputConstants.KEY_LEFT -> use(OLDER);
            case InputConstants.KEY_RIGHT -> use(NEWER);
            case InputConstants.KEY_TAB -> {
                if (parent != null) parent.firstTab();
                onClose();
            }
            default -> { return super.keyPressed(event); }
        }
        return true;
    }

    private static ModuleBench cell(Station row, int column) {
        return switch (column) { case 0 -> row.initial(); case 1 -> row.origin(); default -> row.copy(); };
    }

    private static boolean absent(ModuleBench reading) {
        return switch (reading.stop()) { case OUT_OF_REACH, REPLACED, DRAWING -> true; default -> false; };
    }

    private static int tint(ModuleBench value) {
        return switch (value.stop()) {
            case RUNNING -> GREEN;
            case CALIBRATING, PREPARING, RECLAIMING -> BLUE;
            case IDLE, UNKNOWN, REPLACED, OUT_OF_REACH, DRAWING -> PALE;
            default -> GOLD;
        };
    }

    private static Component status(ModuleBench reading) {
        return text("stop." + reading.stop().name().toLowerCase(Locale.ROOT));
    }

    private static Component part(int id) {
        return Item.byId(id).getDefaultInstance().getHoverName();
    }

    private void centered(GuiGraphicsExtractor g, String label, int x, int y, int color) {
        g.text(font, label, x-font.width(label)/2, y, color, false);
    }

    private void button(GuiGraphicsExtractor g, int key, int hover, String label, int x, int y) {
        int color = !enabled(key) ? RIM : key == hover ? GOLD : WHITE;
        centered(g, label, x, y, color);
    }

    private static String total(Log data, int column, boolean supply) {
        long sum = 0;
        boolean available = false, incomplete = false;
        for (var row : data.stations()) {
            if (row.supply() != supply) continue;
            var mark = cell(row, column);
            incomplete |= absent(mark);
            if (mark.watts() < 0) continue;
            sum += mark.watts();
            available = true;
        }
        return !available ? "—" : EngineeringUnits.power(sum) + (incomplete ? "*" : "");
    }

    private static String volume(ModuleBench value) {
        if (value.sampleTicks() <= 0 || value.itemId() == 0) return "—";
        return value.items() + " / " + EngineeringUnits.duration(value.sampleTicks()/20d);
    }

    private static String primary(ModuleBench value) {
        if (value.sampleTicks() > 0 && value.itemId() > 0) return volume(value);
        return value.watts() < 0 ? "—" : EngineeringUnits.power(value.watts());
    }

    private static String coordinates(BlockPos spot) {
        return spot.getX()+", "+spot.getY()+", "+spot.getZ();
    }

    private List<Component> details(Log data, Station row, int column) {
        var value = cell(row, column);
        if (value.stop() == ModuleBench.Stop.DRAWING) return List.of(part(row.machine()), text("shelf.no_survey"));
        var spot = column < 2 ? data.origin().offset(row.offset())
                : data.copy().offset(row.offset().rotate(data.turn()));
        var lines = new ArrayList<Component>();
        lines.add(part(row.machine()));
        lines.add(text("point", coordinates(spot), status(value)));
        if (absent(value)) return lines;
        if (value.supply() > 0) lines.add(text("needs", part(value.supply())));
        if (value.itemId() > 0) {
            lines.add(text("delivered", part(value.itemId()), volume(value)));
            if (value.sampleTicks() > 0) lines.add(text("batches", value.batches()));
        }
        if (value.milliItemsPerMinute() > 0)
            lines.add(text("steady", EngineeringUnits.perMinute(value.milliItemsPerMinute()/1000d)));
        if (value.watts() >= 0)
            lines.add(text(row.supply() ? "sent_w" : "drew_w", EngineeringUnits.power(value.watts())));
        return lines;
    }

    private void row(GuiGraphicsExtractor g, Log data, int x, int y, Station row, int index, boolean current) {
        boolean lit = g.mouseY() >= y && g.mouseY() < y+LINE-1 && g.mouseX() >= x+7 && g.mouseX() < x+W-7;
        g.fill(x+7,y,x+W-7,y+LINE-1,lit ? HOT : (index & 1) == 0 ? ROW : 0xff14212a);
        g.item(Item.byId(row.machine()).getDefaultInstance(),x+10,y+4);
        WorkshopHud.text(g,part(row.machine()),x+30,y+3,LEFT-34,WHITE);
        g.text(font,"#"+(index+1),x+30,y+14,PALE,false);
        int focus = g.mouseX() < x+LEFT ? -1 : Math.min(2,(g.mouseX()-x-LEFT)/COL);
        boolean clock = eligible(index);
        if (clock) {
            boolean over = lit && focus == -1;
            g.fill(x+55,y+13,x+LEFT-3,y+23,over ? 0xff805136 : 0xff413931);
            WorkshopHud.text(g,text("race.dial"),x+57,y+14,LEFT-61,over ? WHITE : GOLD);
        }
        if (lit && focus == -1) {
            var details = new ArrayList<Component>();
            details.add(part(row.machine()));
            details.add(row.origin().stop() == ModuleBench.Stop.DRAWING ? text("shelf.no_survey")
                    : text("source", coordinates(data.origin().offset(row.offset()))));
            if (clock) details.add(text("race.open"));
            g.setComponentTooltipForNextFrame(font,details,g.mouseX(),g.mouseY());
        }
        for (int column = 0; column < 3; column++) {
            if (column == 2 && (data.count() == 0 || !current)) continue;
            var sample = cell(row,column);
            int left = x+LEFT+column*COL+2;
            int shade = tint(sample);
            if (lit && focus == column) {
                g.fill(left-2,y+1,left+COL-4,y+LINE-2,0xff2d4653);
                g.setComponentTooltipForNextFrame(font,details(data,row,column),g.mouseX(),g.mouseY());
            }
            int id = sample.itemId() > 0 && sample.sampleTicks() > 0 ? sample.itemId()
                    : sample.supply() > 0 ? sample.supply() : sample.itemId();
            if (id > 0) g.item(Item.byId(id).getDefaultInstance(),left,y+4);
            int inset = id > 0 ? 18 : 1;
            WorkshopHud.text(g,Component.literal(primary(sample)),left+inset,y+3,COL-inset-4,WHITE);
            WorkshopHud.text(g,status(sample),left+inset,y+14,COL-inset-4,shade);
        }
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        int x = (width-W)/2, y = (height-H)/2, hover = hit(g.mouseX(),g.mouseY());
        g.fill(0,0,width,height,0x8a040c13);
        g.fill(x+4,y,x+W-4,y+H,INK);
        g.fill(x,y+4,x+4,y+H-4,INK);
        g.fill(x+5,y,x+51,y+2,GOLD);
        g.fill(x+52,y,x+W-5,y+1,RIM);
        WorkshopHud.text(g,title,x+10,y+8,W-125,WHITE);
        button(g,EXIT,hover,"×",x+W-15,y+8);
        var data = log;
        boolean stale = age - arrived > 65;
        if (data == null || data.invalid() || data.stations().isEmpty()) {
            String note = data == null ? stale ? "trial.delay" : "trial.wait"
                    : data.invalid() ? "trial.none" : "trial.empty";
            WorkshopHud.text(g,text(note),x+14,y+97,W-28,PALE);
            return;
        }
        boolean current = previous == data.previous();
        button(g,OLDER,hover,"‹",x+W-101,y+8);
        button(g,NEWER,hover,"›",x+W-41,y+8);
        String number = !current ? "..." : data.count() > 0 ? "#"+data.number() : "—";
        centered(g,number,x+W-71,y+8,GOLD);
        if (hover == OLDER || hover == NEWER)
            g.setTooltipForNextFrame(text("trial.choose",ModuleTrial.COPIES),g.mouseX(),g.mouseY());
        for (int j=0; j<3; j++) {
            int left = x+LEFT+j*COL;
            int shade = j == 2 ? GOLD : j == 1 ? GREEN : BLUE;
            g.fill(left,y+23,left+COL-1,y+36,HOT);
            boolean archived = data.stations().getFirst().initial().stop() == ModuleBench.Stop.DRAWING;
            String heading = archived && j < 2 ? "shelf.column."+j : "column."+j;
            WorkshopHud.text(g,text(heading),left+3,y+25,COL-6,shade);
            if (j == 2 && (data.count() == 0 || !current)) continue;
            for (int i=0; i<2; i++)
                WorkshopHud.text(g,Component.literal(total(data,j,i == 1)),left+3,y+39+11*i,COL-6,WHITE);
        }
        boolean clocks = false;
        for (int i = 0; i < ROWS; i++) clocks |= eligible(page * ROWS + i);
        if (clocks) WorkshopHud.text(g,text("race.names"),x+11,y+25,LEFT-15,GOLD);
        WorkshopHud.text(g,text("trial.draw"),x+11,y+39,LEFT-15,PALE);
        WorkshopHud.text(g,text("trial.feed"),x+11,y+50,LEFT-15,PALE);
        if (g.mouseX() >= x+7 && g.mouseX() < x+W-7 && g.mouseY() >= y+36 && g.mouseY() < y+61)
            g.setComponentTooltipForNextFrame(font,List.of(text("trial.partial"),text("trial.note")),g.mouseX(),g.mouseY());
        for (int i=0; i<ROWS; i++) {
            int k = page*ROWS+i;
            if (k >= data.stations().size()) break;
            row(g,data,x,y+TOP+i*LINE,data.stations().get(k),k,current);
        }
        g.fill(x+8,y+192,x+W-8,y+193,RIM);
        String label = stale ? "trial.delay" : data.count() == 0 ? "trial.pending" : "trial.tip";
        WorkshopHud.text(g,text(label),x+11,y+201,W-92,stale ? GOLD : PALE);
        button(g,UP,hover,"<",x+W-69,y+201);
        centered(g,(page+1)+"/"+pages(),x+W-43,y+201,WHITE);
        button(g,DOWN,hover,">",x+W-17,y+201);
    }
}
