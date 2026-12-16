package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.retained;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.simulation.CanopyTrial.*;
import static io.github.tki_sor.veilmatics.simulation.EngineeringUnits.flow;
import static io.github.tki_sor.veilmatics.simulation.EngineeringUnits.volume;
import static io.github.tki_sor.veilmatics.simulation.RainDeck.*;

import io.github.tki_sor.veilmatics.client.jei.ServiceTag.Route;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.CanopyTrial;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import io.github.tki_sor.veilmatics.simulation.TowerHead;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/// A five-by-five rooftop, one orientable gutter per tile. The tests here
/// change only the diagram. An open machine can seed an immutable survey
/// and water level; this page never queries a world or writes to a machine.
final class CanopyPlate extends ProcessPlate {
    private static final Identifier PARTS = texture("canopy_parts");
    private static final List<ServiceTag> LINKS = List.of(Route.BUFFER.at(181,24));
    private static final int TURN = AREA, AWNING = AREA+1, RESTORE = AREA+2, BASE = AREA+3, RATE = BASE+5;
    private static final int[] INK_SET = { MINT, WATER, PAPER, GOLD };
    private static final int[] DX = {0, 1, 0, -1}, DY = {-1, 0, 1, 0};
    private static final String[] LABELS = {"rain.connected", "rain.admitted", "rain.volume", "rain.head"};
    private static final String[] DIRECTIONS = {"rain.n", "rain.e", "rain.s", "rain.w"};
    private static final String[] DEVICES = {"rain.hub", "rain.run", "rain.base", "rain.riser"};
    private final Component[] readings = new Component[4];
    private CanopyTrial film;
    private Frame observed;
    private static final Settings SAMPLE = new Settings(DEFAULT_LOW, DEFAULT_HIGH,
            0, Settings.seed(1, DEFAULT_WATER), false);
    private Settings inspected;
    private int lastCell, lastTool, afterTurn;

    CanopyPlate(MachineRecipe recipe) {
        super(recipe, new Modes(text("rain.rain"), text("rain.storm")), new Track(89,112,108), TICKS);
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        for (int n = 0; n < DEVICES.length; n++)
            retained(builder, recipe.kept().get(n), 88 + 22*n, 23, text(DEVICES[n]));
        var water = recipe.liquids().getFirst();
        builder.addInvisibleIngredients(water.role()).add(water.fluid(), bucket * water.millibuckets() / ProcessWater.BUCKET_MB);
    }

    void startTower(Settings actual) {
        preview().roofAtOpen = actual;
        reset();
    }
    private int tool() { return preview().setting(4, TURN); }
    private void reset() {
        var view = preview();
        view.rainPlan = view.roofAtOpen == null ? SAMPLE : view.roofAtOpen;
        view.settingAt(4, TURN);
        selectUpgrade(view.rainPlan.storm());
        view.seek(0, now());
        view.togglePause(now());
    }

    private CanopyTrial run() {
        var view = preview();
        var roof = view.rainPlan == null ? SAMPLE : view.rainPlan;
        if (roof.storm() != upgraded()) roof = view.rainPlan = roof.withStorm(upgraded());
        if (film == null || film.plan() != roof) film = new CanopyTrial(roof);
        return film;
    }
    private Settings change(Settings plan, int key) {
        return tool() == AWNING ? plan.shade(key) : plan.turn(key);
    }
    /// Project just the throughput delta, once per detail pointed at.
    /// Hovering must never advance, rewind or rebuild the running film.
    private int after(Settings plan, int key) {
        if (inspected != plan || lastCell != key || lastTool != tool()) {
            inspected = plan;
            lastCell = key;
            lastTool = tool();
            afterTurn = change(plan, key).rainRate();
        }
        return afterTurn;
    }
    @Override List<ServiceTag> tags() { return LINKS; }
    @Override int keyAt(double x, double y) {
        if (x >= 6 && x < 81 && y >= 23 && y < 98)
            return (int)(x - 6) / 15 + (int)(y - 23) / 15 * SIDE;
        if (x >= 6 && x < 81 && y >= 102 && y < 118 && (x - 6) % 25 < 23)
            return TURN + (int)(x - 6) / 25;
        if (x >= 87 && x < 124 && y >= 45 && y < 105)
            return y >= 85 ? BASE : BASE + 4 - (int)(y-45)/10;
        if (x >= 129 && x < 198 && y >= 46 && y < 106) return RATE + (int)(y-46)/15;
        return -1;
    }
    @Override void pressKey(int key) {
        var p = run().plan();
        if (key >= 0 && key < AREA) {
            preview().rainPlan = change(p, key);
        } else if (key == TURN || key == AWNING) preview().settingAt(4, key);
        else if (key == RESTORE) reset();
        else if (key == BASE) {
            int volume = p.initial() == 0 ? DEFAULT_WATER : p.initial() < p.capacity() ? p.capacity() : 0;
            preview().rainPlan = p.withWater(volume);
        } else if (key > BASE && key < RATE) {
            int n = key - BASE;
            preview().rainPlan = p.withCourses(n == p.courses() ? n-1 : n);
        } else if (key >= RATE && key <= RATE+3) {
            // Inspect the last receipt before the tower fills, then its stop.
            var study = run();
            int end = study.potential() == 0 ? SECONDS
                    : Math.min(SECONDS, Math.ceilDiv(p.capacity()-p.initial(),study.potential()));
            int from = study.at(preview().frame(now()).phase()).second();
            int next = end == 0 || from > end ? 0 : from == end ? Math.min(SECONDS,end+1) : end;
            if (from == SECONDS) next = 0;
            preview().seek((double) next / SECONDS, now());
        }
    }
    @Override Component stage(double phase) {
        var run = run();
        var q = run.at(phase);
        if (run.plan().latched()) return text("rain.shut");
        if (run.exposed() == 0) return text("rain.dry");
        if (q.volume() == run.plan().capacity()) return text("rain.full");
        int placed = run.plan().installed();
        if (run.attached() < placed) return text("rain.stranded", placed - run.attached());
        if (placed < AREA) return text("rain.openings", AREA - placed);
        return text("rain.collect");
    }
    @Override Component inspectionLabel(double phase) { return Component.literal(run().at(phase).second() + " s"); }

    private static void cut(GuiGraphicsExtractor g, int x, int y, int u, int v, int w, int h) {
        g.blit(GuiPipeline.TEXTURED, PARTS, x, y, u, v, w, h, 128, 80);
    }
    private static void wash(GuiGraphicsExtractor g, int x, int bottom, int w, int filled) {
        if (filled <= 0) return;
        if (filled > 1) g.fill(x, bottom-filled+1, x+w, bottom, 0xFF267FA2);
        g.fill(x, bottom-filled, x+w, bottom-filled+1, MINT);
    }
    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        var run = run();
        var p = run.plan();
        var q = run.at(frame.phase());
        int pouring = q.catchment().pouring(), swept = q.catchment().washed();
        int step = (int)(frame.phase() * SECONDS * (p.storm() ? 28 : 14)) % 7;
        int path = 0;
        for (int i=0; i<AREA; i++) if (overKey(i)) {
            path = run.path(i);
            break;
        }
        for (int i = 0; i < AREA; i++) {
            int x = 6+15*(i%SIDE), y = 23+15*(i/SIDE), d = p.direction(i);
            boolean pours = (pouring & 1 << i) != 0;
            if (i == CENTER) cut(g, x, y, 62+15*(p.latched()?2:pours?3:p.shaded(i)?1:0), 0, 15, 15);
            else if (p.missing(i)) {
                // Leave a dark open socket; a row of warning signs on a
                // deliberately small canopy looks like a mechanical fault.
                g.fill(x, y, x+15, y+15, 0xFF27363D);
                g.fill(x+1, y+1, x+14, y+14, INK);
                int color = overKey(i) || (path & 1 << i) != 0 ? GOLD : 0xFF58727C;
                g.fill(x+4, y+7, x+11, y+8, color);
                g.fill(x+7, y+4, x+8, y+11, color);
            } else {
                cut(g, x, y, 15*d, 15*(!run.connected(i)?2:pours?3:p.shaded(i)?1:0), 15, 15);
                if (pours) {
                    int dx = x + 7 + DX[d]*step, dy = y + 7 + DY[d]*step;
                    g.fill(dx,dy,dx+1+Math.abs(DY[d]),dy+1+Math.abs(DX[d]),0xFFD4F6FA);
                }
            }
            // A roofed piece may still carry rain from a corner farther up.
            if (p.shaded(i)) {
                g.fill(x+2,y+2,x+7,y+4,0xFF3E454D);
                g.fill(x+2,y+1,x+7,y+2,PAPER);
            } else if ((swept & 1 << i) != 0) {
                int h = y + 1 + (step+i)%5;
                g.fill(x+2,h,x+3,h+2,WATER);
            }
            if ((path & 1 << i) != 0) {
                g.fill(x+4, y+12, x+11, y+13, run.connected(i) ? MINT : GOLD);
            }
            if (run.fault(i) && !p.missing(i)) {
                // Disconnected branches are rust. Only the break or cycle
                // itself has a gold socket: that is where a repair can start.
                g.fill(x+10, y+2, x+13, y+7, INK);
                g.fill(x+11, y+2, x+12, y+5, GOLD);
                g.fill(x+11, y+6, x+12, y+7, GOLD);
            }
            if (overKey(i)) {
                g.fill(x,y,x+15,y+1,GOLD);
                g.fill(x,y+14,x+15,y+15,GOLD);
            }
        }
        for (int n = 1; n <= TowerHead.COURSES; n++) {
            int y = 85 - n*10;
            if (n <= p.courses()) {
                wash(g,96,y+7,16,Math.ceilDiv(5 * TowerHead.slice(q.volume(),n),TowerHead.COURSE_MB));
                cut(g,91,y,62+(overKey(BASE+n)?31:0),16,27,9);
            } else if (overKey(BASE+n)) g.fill(92,y+7,117,y+8,GOLD);
        }
        wash(g,93,100,23,Math.ceilDiv(11 * TowerHead.slice(q.volume(),0),TowerHead.BASE_MB));
        if (overKey(BASE)) g.fill(92,103,117,104,GOLD);
        if (q != observed) {
            observed = q;
            readings[0] = Component.literal(run.exposed() + "/" + run.attached());
            readings[1] = Component.literal(flow(q.catchment().amount()));
            readings[2] = Component.literal(volume(q.volume()));
            readings[3] = Component.literal(flow(q.volume() > 0 ? TowerHead.rate(q.volume()) : 0));
        }
        for (int i=0; i<4; i++) {
            cut(g,133,47+i*15,63+i*14,61,9,10);
            ProcessArt.text(g,readings[i],170,48+i*15,53,overKey(RATE+i)?GOLD:INK_SET[i]);
        }
        for (int i=0; i<3; i++)
            cut(g,8+25*i,104,62+i*21,28+(tool()==TURN+i||overKey(TURN+i)?15:0),19,12);
        int position = 89 + Math.round(frame.phase()*108);
        g.fill(89,111,position+1,113,WATER);
        g.fill(position-1,109,position+2,115,GOLD);
    }

    @Override void describeMode(ITooltipBuilder tip, boolean storm, Ratings ignored) {
        tip.add(text("rain.forecast",flow(drops(storm)),flow(AREA*drops(storm))));
        tip.add(text("rain.rule"));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        var trial = run();
        var p = trial.plan();
        var q = trial.at(preview().frame(now()).phase());
        int k = keyAt(x,y);
        if (k == -1) return;
        if (k < AREA) {
            if (k == CENTER) tip.add(text(p.latched() ? "rain.open" : "rain.close"));
            else if (p.missing(k)) tip.add(text("rain.gap"));
            else tip.add(text("rain.direction", text(DIRECTIONS[p.direction(k)])));
            if (p.missing(k)) {
                if (p.shaded(k)) tip.add(text("rain.roofed_gap"));
            } else if (!trial.connected(k)) tip.add(text(trial.fault(k) ? "rain.fault" : "rain.cut"));
            else if (p.shaded(k)) tip.add(text("rain.shade"));
            else tip.add(text("rain.gain",flow(drops(p.storm()))));
            tip.add(text(tool() == AWNING ? "rain.awning"
                    : p.missing(k) ? "rain.fit" : k == CENTER ? "rain.lock" : "rain.turn"));
            int result = after(p,k);
            if (result != trial.potential())
                tip.add(text("rain.delta", flow(trial.potential()), flow(result)));
        } else if (k <= RESTORE) {
            tip.add(text(k == TURN ? "rain.spout" : k == AWNING ? "rain.awning" : "rain.reset"));
        } else if (k == BASE) {
            tip.add(text("rain.initial",volume(p.initial()),volume(p.capacity())));
            tip.add(text("rain.toggle"));
        } else if (k < RATE) {
            int n = k-BASE;
            tip.add(text("rain.course", n, volume(TowerHead.slice(q.volume(),n)), volume(TowerHead.COURSE_MB)));
            tip.add(text("rain.stack"));
        } else {
            tip.add(text(LABELS[k-RATE]));
            if (k == RATE+1) tip.add(text("rain.signal",strength(q.catchment().amount())));
            tip.add(text("rain.jump"));
        }
        tip.add(text("rain.summary", trial.exposed(), flow(trial.potential()), volume(trial.at(1).volume()-p.initial())));
    }
}
