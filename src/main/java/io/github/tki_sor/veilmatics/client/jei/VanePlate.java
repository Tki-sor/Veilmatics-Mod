package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.card;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.GOLD;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.MINT;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.PAPER;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.RED;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.SILVER;
import static mezz.jei.api.recipe.RecipeIngredientRole.CRAFTING_STATION;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.server.FlowVaneBlock;
import io.github.tki_sor.veilmatics.simulation.BranchTrial;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.GlassDose;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import io.github.tki_sor.veilmatics.simulation.VaneWindow;
import io.github.tki_sor.veilmatics.simulation.VaneWindow.Trip;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import static io.github.tki_sor.veilmatics.simulation.BranchTrial.*;

/// Trace one measured port from a real distribution rule all the way to
/// an individual bath. The lesson has no network connection or world read.
final class VanePlate extends ProcessPlate {
    private static final int A = 48, B = 176;
    private static final int ARM_A = 3, ARM_B = 4, SELECT = 5, TRIP = 6, JUMP = 7, GEAR = 8;
    private static final int ICE = 0xff6ed9ed, BRASS = 0xffffb85c, INK = 0xff0c1c25,
            COPPER = 0xffbc7042, DIM = 0xff48636c, DARK = 0xff1e3947, BLUE = 0xff286998;
    private static final int[] DX = {0,2,4,5,6,7,7,7,6,5,4,2,0,-2,-4,-5,-6,-7,-7,-7,-6,-5,-4,-2};
    private static final String[] SLOTS = {"eye", "glass", "pump", "valve", "bath"};
    private static final Component[] SIDES = {text("fork.in"), text("fork.a"), text("fork.b")};
    private static final Component[] CONTACTS = {text("fork.off"), text("fork.one"), text("fork.two"),
            text("fork.four"), text("fork.reverse")};
    private static final Component DRY = text("fork.dry"), BLOCKED = text("fork.blocked"),
            RESERVE = text("fork.reserve"), RUN = text("fork.running"), HIGH = text("fork.high"),
            REFILL = text("fork.back"), FIRST = text("fork.initial"), OK = text("fork.ok");
    private static final Scrubber PAPER_TAPE = new Scrubber() {
        @Override public boolean contains(double x, double y) { return x >= 24 && x < 202 && y >= 95 && y < 121; }
        @Override public double fraction(double x, double y) { return Math.clamp((x - 32) / (2 * LENGTH), 0, 1); }
    };

    // The rotor, two liquid windows and three signed throughputs render
    // from a single immutable trial. Scrubbing does not replay a server tick.
    private final Component[][] labels = new Component[6][LENGTH];
    private final int[][] motion = new int[3][LENGTH + 1];
    private BranchTrial trial;
    private int adjustingSide;

    VanePlate(MachineRecipe recipe) {
        super(recipe, new Modes(text("fork.normal"), text("fork.boost")), PAPER_TAPE);
    }

    static MachineRecipe lesson() {
        return card(Machine.INTERLOCK, "sight_glass", "fork.title", List.of(), List.of(
                stack(Port.FRONT, ContentRegistry.FLOW_VANE_ITEM.get(), 1),
                stack(Port.LEFT, ContentRegistry.FLUID_PIPE_ITEM.get(), 3),
                stack(Port.TOP, ContentRegistry.RELAY_PUMP_ITEM.get(), 1),
                stack(Port.REAR, ContentRegistry.SHUTTLE_VALVE_ITEM.get(), 1),
                stack(Port.RIGHT, ContentRegistry.ELECTROLYSIS_CELL_ITEM.get(), 2)),
                List.of(), ProcessStats.unpowered(TICKS), text("fork.layout"), text("fork.supply"), text("fork.tap"));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        for (int i = 0; i < SLOTS.length; ++i) builder.addSlot(CRAFTING_STATION, 4, 24 + i * 20)
                .addItemStacks(recipe.kept().get(i).displayStacks())
                .addRichTooltipCallback(ProcessLayout.hint(text("fork." + SLOTS[i])));
    }

    // One latch stores the side and trip wheel. Altering either only moves
    // the pickup; it must never change the state of the demonstration line.
    private int latch() { return preview().setting(4, Trip.NORMAL.ordinal() * 3 + EAST); }
    private int port() { return latch() % 3; }
    private Trip trip() { return Trip.of(latch() / 3); }

    private BranchTrial reel() {
        var p = preview();
        var f = Fault.of(p.setting(0, Fault.EAST_CLOSED.ordinal()));
        int gear = p.setting(1, 0), left = p.setting(2, 4), right = p.setting(3, 4);
        var old = trial == null ? null : trial.setup();
        if (old == null || old.fault() != f || old.gear() != gear || old.left() != left
                || old.right() != right || old.boosted() != upgraded()) {
            trial = new BranchTrial(new Setup(f, gear, left, right, upgraded()));
            for (int k = 0; k < LENGTH; ++k) {
                var b = trial.beat(k);
                labels[3][k] = volume(b.stock());
                labels[4][k] = volume(b.west().mb());
                labels[5][k] = volume(b.east().mb());
                for (int s = 0; s < 3; ++s) {
                    var m = b.meter(s);
                    labels[s][k] = m.primed() ? text(s == SUPPLY ? "fork.intake" : "fork.out",
                            volume((int)m.sum())) : FIRST;
                    int speed = m.direction() == 0 ? 0 : 2 + m.grade();
                    motion[s][k + 1] = motion[s][k] + (s == SUPPLY ? -speed : speed);
                }
            }
        }
        return trial;
    }

    private static Component volume(int mb) { return Component.literal(EngineeringUnits.volume(mb)); }

    @Override boolean regulator(double x, double y) {
        return y >= 49 && y <= 80 && (Math.abs(x - A) < 19 || Math.abs(x - B) < 19);
    }

    @Override void beginAdjust(double x, double y) {
        adjustingSide = x < 112 ? WEST : EAST;
        adjust(x, y);
    }

    @Override void adjust(double x, double y) {
        preview().settingAt(adjustingSide + 1, Math.clamp(Math.round((77 - y) * LOADS / 28), 0, LOADS));
    }

    @Override int keyAt(double x, double y) {
        if (y < 21 || y >= 95 || x < 23 || x >= 202 || regulator(x, y)) return -1;
        if (x < 76 || x >= 148) return x < 76 ? ARM_A : ARM_B;
        if (y < 32) return GEAR;
        if (y < 62) {
            if (x < 101) return WEST;
            if (x >= 124) return EAST;
            return y < 37 ? SUPPLY : JUMP;
        }
        return y < 81 ? SELECT : TRIP;
    }

    @Override void pressKey(int key) {
        var p = preview();
        var film = reel();
        var setup = film.setup();
        switch (key) {
            case WEST, EAST, SUPPLY -> p.settingAt(4, trip().ordinal() * 3 + key);
            case SELECT -> p.settingAt(4, trip().ordinal() * 3 + (port() + 1) % 3);
            case TRIP -> p.settingAt(4, trip().next().ordinal() * 3 + port());
            case GEAR -> p.settingAt(1, (setup.gear() + 1) % 3);
            case ARM_A, ARM_B -> {
                int selected = key == ARM_A ? WEST : EAST;
                var next = setup.fault().next(selected);
                p.settingAt(0, next.ordinal());
                p.settingAt(4, trip().ordinal() * 3 + selected);
                p.seek((START + .25) / LENGTH, now());
            }
            case JUMP -> p.seek((film.next(index(p.frame(now()).phase()), port(), trip()) + .25) / LENGTH, now());
        }
    }

    private static Component state(Bath cell) {
        return cell.jammed() ? BLOCKED : cell.dry() ? DRY : cell.closed() ? RESERVE : RUN;
    }

    @Override Component stage(double phase) {
        var b = reel().at(phase);
        if (b.meter(port()).tripped(trip())) return HIGH;
        if (port() != SUPPLY) return state(b.at(port()));
        if (b.west().jammed() || b.east().jammed()) return BLOCKED;
        if (b.west().dry() || b.east().dry()) return DRY;
        if (b.west().closed() || b.east().closed()) return RESERVE;
        return index(phase) >= REOPEN && reel().setup().fault() != Fault.CLEAR ? REFILL : OK;
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        var film = reel();
        int k = index(frame.phase());
        float f = Math.clamp(frame.phase() * LENGTH - k, 0F, 1F);
        var beat = film.beat(k);
        var setup = film.setup();
        int focus = port();
        var m = beat.meter(focus);
        var contact = trip();
        boolean high = m.tripped(contact);
        for (int j = 0; j <= setup.gear(); ++j) g.fill(80+j*3,26,82+j*3,30,BRASS);
        int level = 8 * beat.stock() / ProcessWater.RESERVE_MB;
        if (level > 0) g.fill(141,32-level,144,32,ICE);
        ProcessArt.text(g, labels[3][k],114,23,47, overKey(GEAR) ? PAPER : beat.stock() == 0 ? RED : SILVER);

        arm(g, WEST, k, f, focus, beat.west(), setup.cycle());
        arm(g, EAST, k, f, focus, beat.east(), setup.cycle());
        var turns = motion[focus];
        int step = turns[k] + Math.round(f * (turns[k+1] - turns[k]));
        rotor(g, step, m, high);
        if (focus == SUPPLY || overKey(SUPPLY)) g.fill(109,32,116,34,overKey(SUPPLY) ? PAPER : MINT);
        int tint = focus == WEST ? ICE : focus == EAST ? BRASS : MINT;
        ProcessArt.text(g, labels[focus][k],112,65,60,overKey(SELECT) ? PAPER : !m.ready() ? SILVER : tint);
        for (int j = 0; j < m.strength(); ++j) g.fill(83+j*4,76,86+j*4,79,tint);
        if (!m.ready()) g.fill(83,77,84 + 55 * m.ticks() / VaneWindow.LENGTH,78,DIM);
        if (high) {
            g.fill(82,85,86,89,RED);
            g.fill(138,85,142,89,RED);
        }
        ProcessArt.text(g, CONTACTS[contact.ordinal()],112,83,49,overKey(TRIP) ? PAPER : high ? RED : GOLD);
        chart(g, film, k, setup.fault(), focus, contact);
    }

    private void arm(GuiGraphicsExtractor g, int side, int k, float f, int focus, Bath cell, int cycle) {
        boolean left = side == WEST;
        int sign = left ? 1 : -1, x = left ? A : B;
        int tap = left ? ARM_A : ARM_B, tone = left ? ICE : BRASS;
        int signal = cell.dry() || cell.jammed() ? RED : cell.closed() ? GOLD : tone;
        if (overKey(tap)) g.fill(x-18,33,x+19,34,PAPER);
        ProcessArt.text(g, state(cell),x,24,40,overKey(tap) ? PAPER : signal);

        // The blue slug is visible only on a booked branch. The gates and
        // the sampled bath level are independent of the neighbouring line.
        int start = left ? 53 : 126, end = left ? 98 : 172;
        if (cell.received() > 0) {
            g.fill(start,36,end,41,BLUE);
            g.fill(start,36,end,37,ICE);
            int bead = left ? end - 5 - Math.round(f * 39) : start + Math.round(f * 39);
            g.fill(bead,37,bead+4,39,ICE);
            g.fill(bead,37,bead+1,38,PAPER);
            int drops = GlassDose.band(cell.received());
            if (drops > 0) g.fill(x-1,40,x+2,43+Math.min(4, drops),ICE);
            int band = left ? 79 : 145;
            g.fill(band-1,35,band+2,42,COPPER);
            g.fill(band-1,36,band+2,38,GOLD);
        }
        int gate = x + sign * 18;
        if (cell.closed()) {
            g.fill(gate-2,34,gate+3,44,INK);
            g.fill(gate-1,35,gate+2,43,RED);
            g.fill(gate-2,37,gate+3,39,GOLD);
        }
        int eye = left ? 91 : 133;
        g.fill(eye-2,48,eye+3,53,side == focus ? tone : DIM);
        if (side == focus || overKey(side)) {
            g.fill(eye-4,44,eye+5,45,overKey(side) ? PAPER : tone);
            g.fill(eye-3,56,eye+4,57,overKey(side) ? PAPER : tone);
        }
        if (cell.received() > 0) g.fill(eye-1,49,eye+2,52,PAPER);
        int height = cell.mb() * 28 / ProcessWater.CAPACITY_MB;
        if (height > 0) {
            g.fill(x-18,77-height,x+19,77,BLUE);
            g.fill(x-18,77-height,x+19,78-height,ICE);
            if (height > 1) g.fill(x-17,78-height,x-16,77,0xff459bb7);
        }
        boolean active = !cell.dry() && !cell.jammed();
        int y = 54 + Math.round((cell.finished() ? 1-f : (cell.work() + (active ? f : 0)) / cycle) * 5);
        for (int dx : new int[]{-9,9}) {
            g.fill(x+dx-2,48,x+dx+3,y+9,INK);
            g.fill(x+dx-1,48,x+dx+2,y+8,DIM);
            g.fill(x+dx-1,49,x+dx,y+6,SILVER);
            g.fill(x+dx-2,y+5,x+dx+3,y+7,active ? COPPER : DIM);
            if (active) g.fill(x+dx-1,y+5,x+dx+2,y+6,GOLD);
        }
        if (active && height >= 3) {
            for (int i = 0; i < 4; i++) {
                int p = Math.floorMod((k%7)*4+(int)(4*f)+i*7, height-1);
                int dx = (i & 1) == 0 ? -5 : 4;
                if (p > 0) g.fill(x+dx+i%3,76-p,x+dx+i%3+1,77-p,i%3==0 ? MINT : ICE);
            }
        }
        int hatch = x + sign * 24;
        if (cell.jammed()) {
            g.fill(hatch-2,54,hatch+3,69,COPPER);
            for (int j=0;j<3;j++) g.fill(hatch-1,55+j*5,hatch+2,57+j*5,GOLD);
            g.fill(hatch-3,52,hatch+4,54,RED);
        } else if (cell.finished()) {
            int drop = Math.round(f*11);
            g.fill(hatch-1,55+drop,hatch+2,58+drop,GOLD);
            g.fill(x-2,57-drop/2,x+3,62-drop/2,MINT);
            g.fill(x-2,58-drop/2,x+2,59-drop/2,PAPER);
        }
        int line = 77 - trial.setup().starting(side) * 28 / ProcessWater.CAPACITY_MB;
        g.fill(x-21,line,x-17,line+1,adjusting() && side == adjustingSide ? PAPER : GOLD);
        ProcessArt.text(g,labels[3+side][k],x,84,42,cell.dry()?RED:SILVER);
    }

    private void rotor(GuiGraphicsExtractor g, int angle, VaneWindow.Sample m, boolean alarm) {
        int lit = overKey(JUMP) ? PAPER : alarm ? RED : m.direction() == 0 ? DIM : ICE;
        for (int s = 0; s < 4; ++s) {
            int i = Math.floorMod(angle + s*6,24);
            int dx = DX[i], dy = -DX[(i+6)%24];
            int edge = (s & 1) == 0 ? GOLD : SILVER;
            for (int j=1;j<=6;j++) {
                int x = 112 + j*dx/7, y = 46 + j*dy/7;
                g.fill(x-1,y-1,x+1,y+1,edge);
            }
            g.fill(110+dx,44+dy,114+dx,48+dy,s==0?lit:edge);
            g.fill(111+dx,45+dy,113+dx,46+dy,s==0?PAPER:DIM);
        }
        g.fill(109,43,115,49,INK);
        g.fill(110,44,114,48,lit);
        g.fill(111,45,113,46,PAPER);
    }

    private static void chart(GuiGraphicsExtractor g, BranchTrial film, int k, Fault fault, int focus, Trip trip) {
        // One half-second tooth: wet heights, delivery marks, trip contacts.
        if (fault != Fault.CLEAR) {
            int y = fault.jams(WEST) || fault.closes(WEST) ? 97 : 107;
            g.fill(32+2*START,y,32+2*REOPEN,y+9,0x80442626);
            g.fill(32+2*START,y,34+2*START,y+9,COPPER);
            g.fill(32+2*REOPEN,y,34+2*REOPEN,y+9,MINT);
        }
        for (int t = 0; t < LENGTH; t++) {
            int x = 32 + 2*t;
            var beat = film.beat(t);
            for (int s = WEST; s <= EAST; s++) {
                int base = s == WEST ? 103 : 113;
                var cell = beat.at(s);
                if (cell.received() > 0) {
                    int height = 1 + Math.min(5, GlassDose.band(cell.received()));
                    g.fill(x,base-height,x+2,base,s==WEST ? ICE : BRASS);
                }
                if (cell.finished()) g.fill(x,base+1,x+2,base+3,PAPER);
                else if (cell.dry() || cell.jammed()) g.fill(x,base+1,x+2,base+2,RED);
            }
            if (beat.meter(focus).tripped(trip)) g.fill(x,117,x+2,119,RED);
        }
        int cursor = 32 + 2*k;
        g.fill(cursor,96,cursor+1,119,PAPER);
        g.fill(cursor-1,96,cursor+2,98,PAPER);
    }

    @Override void describeMode(ITooltipBuilder tip, boolean fast, Ratings rates) {
        tip.add(text("fork.mode", EngineeringUnits.power(Electrical.workshopWatts(fast)),
                EngineeringUnits.duration(Electrical.seconds(Electrical.workshopTicks(fast))),
                volume(ProcessWater.ELECTROLYSIS_MB)));
        tip.add(text("fork.supply"));
    }

    @Override void describePosition(ITooltipBuilder tip, double phase) {
        var b = reel().at(phase);
        tip.add(text("fork.clock", EngineeringUnits.duration(Electrical.seconds((index(phase)+1)*STEP)),
                EngineeringUnits.energy(b.spent()), volume(b.stock())));
        for (int side = WEST; side <= EAST; ++side) {
            var cell = b.at(side);
            tip.add(text("fork.bill", SIDES[side], volume(cell.received()), volume(cell.mb()), cell.count()));
        }
        tip.add(text("fork.chart"));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        var film = reel();
        var setup = film.setup();
        var b = film.at(preview().frame(now()).phase());
        if (regulator(x,y)) {
            int side = x < 112 ? WEST : EAST;
            tip.add(text("fork.initial_load", SIDES[side], volume(setup.starting(side)), volume(b.at(side).mb())));
            tip.add(text("fork.drag"));
            return;
        }
        int key = keyAt(x,y);
        switch (key) {
            case ARM_A, ARM_B -> {
                int side = key == ARM_A ? WEST : EAST;
                var cell = b.at(side);
                tip.add(text("fork.stamp", SIDES[side], state(cell), cell.count(), volume(cell.received())));
                var next = setup.fault().next(side);
                tip.add(text(next == Fault.CLEAR ? "fork.clear" : next.jams(side) ? "fork.jam" : "fork.cut"));
                tip.add(text("fork.schedule"));
            }
            case GEAR -> {
                var pump = setup.pump();
                tip.add(text("fork.gear", EngineeringUnits.flow(pump.rateMb), volume(pump.packetMb),
                        EngineeringUnits.power(pump.powerW)));
                tip.add(text("fork.remain", volume(b.stock()), EngineeringUnits.energy(b.spent())));
                tip.add(text("fork.turn"));
            }
            case SUPPLY, WEST, EAST, SELECT, JUMP -> {
                int side = key <= EAST ? key : port();
                var m = b.meter(side);
                if (m.primed()) {
                    tip.add(text("fork.receipt", SIDES[side],
                            EngineeringUnits.duration(Electrical.seconds(m.ticks())), m.incoming(), m.outgoing()));
                    if (m.ready()) tip.add(text("fork.output", m.strength(), FlowVaneBlock.trip(trip())));
                    else tip.add(text("fork.warm"));
                } else tip.add(text("fork.blank", SIDES[side]));
                tip.add(text(key == JUMP ? "fork.jump" : key == SELECT ? "fork.pick" : "fork.move"));
            }
            case TRIP -> {
                tip.add(FlowVaneBlock.trip(trip()));
                tip.add(text("fork.setting"));
                tip.add(text("fork.quiet"));
            }
        }
    }
}
