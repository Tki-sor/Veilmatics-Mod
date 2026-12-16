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
import io.github.tki_sor.veilmatics.server.DeviationRelayBlock;
import io.github.tki_sor.veilmatics.simulation.Deviation;
import io.github.tki_sor.veilmatics.simulation.LevelTrial;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import io.github.tki_sor.veilmatics.simulation.RelayGear;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import static io.github.tki_sor.veilmatics.simulation.LevelTrial.*;

/// One real inlet, one real shuttle and two equal-size receivers. This is
/// a rehearsal with its own controls, never a query of the installed yard.
final class LevelPlate extends ProcessPlate {
    private static final int TANK_A = 47, TANK_B = 176;
    private static final int FEED = 4, GEAR = 5, SPOOL = 6, LESS = 7, MORE = 8, LIMIT = 9, PAGE = 10;
    private static final int ICE = 0xff63dcea, AMBER = 0xffffba63, SHADOW = 0xff0b161e, DIM = 0xff547079;
    private static final int LIP = 0xff327eb0, WATER = 0xff205583;
    private static final int[] WHEEL = {0, 3, 4, 4, 3, 0, -3, -4, -4, -3};
    private static final int[] FALL = {-4, -3, -1, 1, 3, 4, 3, 1, -1, -3};
    private static final String[] SLOTS = {"relay", "rod", "valve", "pump", "store"};
    private static final int QUARTER = RelayGear.TRIM.packetMb;
    private static final Component[] VALUES = new Component[ProcessWater.RESERVE_MB / QUARTER + 1];
    private static final Component[] HEADS = new Component[VALUES.length];
    private static final Component[] STEPS = new Component[LIMIT_HIGH - LIMIT_LOW + 1];
    private static final Component FULL = text("level.full"), STOP = text("level.stop"),
            SEND_A = text("level.to_a"), SEND_B = text("level.to_b"), FLOOR_REACHED = text("level.low");
    private static final Component[] FLOW = new Component[3];
    private static final Component[] EMPTY = new Component[17];
    private static final Component[] CONNECTION = {text("level.wired"), text("level.cut_a"),
            text("level.cut_b"), text("level.scale")};
    static {
        for (int i = 0; i < VALUES.length; i++) {
            VALUES[i] = Component.literal(EngineeringUnits.volume(i * QUARTER));
            HEADS[i] = text("level.source", VALUES[i]);
        }
        for (int i = 0; i < FLOW.length; ++i)
            FLOW[i] = Component.literal(EngineeringUnits.flow(RelayGear.at(i).rateMb));
        for (int t = LIMIT_LOW; t <= LIMIT_HIGH; t++)
            STEPS[t - LIMIT_LOW] = Component.literal(EngineeringUnits.volume(new Deviation(t, Deviation.Side.CYAN, 0).limit()));
        for (int t = 0; t < EMPTY.length; ++t)
            EMPTY[t] = text("level.prime", EngineeringUnits.volume(t * ProcessWater.BUCKET_MB));
    }
    private static final Scrubber TRACE = new Scrubber() {
        @Override public boolean contains(double x, double y) { return x >= 24 && x < 202 && y >= 95 && y < 121; }
        @Override public double fraction(double x, double y) { return Math.clamp((x - 28) / (6 * LENGTH), 0, 1); }
    };
    private LevelTrial run;
    private int prime;

    LevelPlate(MachineRecipe recipe) {
        super(recipe, new Modes(text("level.auto"), text("level.bypass")), TRACE);
    }

    static MachineRecipe lesson() {
        return card(Machine.INTERLOCK, "equalizer", "level.title", List.of(), List.of(
                stack(Port.FRONT, ContentRegistry.DEVIATION_RELAY_ITEM.get(), 1),
                stack(Port.LEFT, ContentRegistry.INDICATOR_ROD_ITEM.get(), 2),
                stack(Port.TOP, ContentRegistry.SHUTTLE_VALVE_ITEM.get(), 1),
                stack(Port.REAR, ContentRegistry.RELAY_PUMP_ITEM.get(), 1),
                stack(Port.RIGHT, ContentRegistry.SURGE_TANK_ITEM.get(), 3)),
                List.of(), ProcessStats.unpowered(TICKS), text("level.layout"), text("level.wiring"), text("level.hands"));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        for (int i = 0; i < SLOTS.length; ++i) builder.addSlot(CRAFTING_STATION, 4, 24 + 20 * i)
                .addItemStacks(recipe.kept().get(i).displayStacks())
                .addRichTooltipCallback(ProcessLayout.hint(text("level." + SLOTS[i])));
    }

    private LevelTrial reel() {
        var p = preview();
        var old = run == null ? null : run.setup();
        if (old == null || old.primeA() != p.setting(0, 0) || old.primeB() != p.setting(1, 0)
                || old.gear() != p.setting(2, 2) || old.notch() != p.setting(3, DEFAULT)
                || old.cut() != p.setting(4, 0) || old.direct() != upgraded()) {
            run = new LevelTrial(new Setup(p.setting(0, 0), p.setting(1, 0),
                    p.setting(2, 2), p.setting(3, DEFAULT), p.setting(4, 0), upgraded()));
        }
        return run;
    }

    @Override boolean regulator(double x, double y) {
        return y >= 43 && y < 81 && (Math.abs(x - TANK_A) < 20 || Math.abs(x - TANK_B) < 20);
    }

    @Override void beginAdjust(double x, double y) {
        prime = x < 111 ? 0 : 1;
        adjust(x, y);
    }

    @Override void adjust(double x, double y) {
        int buckets = Math.clamp((int)Math.round((78 - y) / 2), 0, 16);
        preview().settingAt(prime, buckets);
    }

    @Override int keyAt(double x, double y) {
        if (y < 21 || y >= 95 || x < 23 || x >= 202 || regulator(x, y)) return -1;
        if (x < 68 || x >= 156) return x < 68 ? CYAN : BRASS;
        if (y < 34) return x < 113 ? FEED : GEAR;
        if (y < 48) return SPOOL;
        if (y >= 80) return x < 94 ? LESS : x < 129 ? LIMIT : MORE;
        return x < 86 ? CYAN : x < 137 ? PAGE : BRASS;
    }

    @Override void pressKey(int key) {
        var p = preview();
        var trial = reel();
        var s = trial.setup();
        switch (key) {
            case CYAN, BRASS, PAGE -> {
                int cut = key == PAGE ? 3 : key;
                boolean restore = s.cut() == cut;
                p.settingAt(4, restore ? 0 : cut);
                p.seek((DIAGNOSTIC + .3) / LENGTH, now());
            }
            case FEED -> {
                p.settingAt(0, 0);
                p.settingAt(1, 0);
                p.settingAt(4, 0);
                p.seek(0, now());
            }
            case GEAR -> p.settingAt(2, (s.gear() + 1) % 3);
            case LESS -> p.settingAt(3, Math.max(LIMIT_LOW, s.notch() - 1));
            case MORE -> p.settingAt(3, Math.min(LIMIT_HIGH, s.notch() + 1));
            case LIMIT -> p.settingAt(3, DEFAULT);
            case SPOOL -> p.seek((trial.next(index(p.frame(now()).phase())) + .25) / LENGTH, now());
        }
    }

    private static Component stage(Beat beat) {
        if (beat.dial().broken()) return STOP;
        if (beat.amount() == 0) return beat.dry() ? FLOOR_REACHED : FULL;
        return beat.branch() == CYAN ? SEND_A : SEND_B;
    }

    @Override Component stage(double phase) { return stage(reel().at(phase)); }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        var trial = reel();
        int t = index(frame.phase());
        var beat = trial.beat(t);
        var settings = trial.setup();
        float move = Math.clamp(frame.phase() * LENGTH - t, 0F, 1F);
        ProcessArt.text(g, HEADS[beat.tank() / QUARTER], 93, 24, 40, overKey(FEED) ? PAPER : SILVER);
        ProcessArt.text(g, FLOW[settings.gear()], 131, 24, 35, overKey(GEAR) ? PAPER : GOLD);

        side(g, beat, CYAN, TANK_A, 76, settings.primeA(), t, move);
        side(g, beat, BRASS, TANK_B, 147, settings.primeB(), t, move);
        int color = beat.dial().broken() ? RED : beat.branch() == BRASS ? AMBER : ICE;
        // Spool, correction arm, isolated trip pin.
        int sign = beat.branch() == 0 ? 0 : beat.branch() == CYAN ? -1 : 1;
        int on = sign == 0 ? RED : overKey(SPOOL) ? PAPER : color;
        g.fill(110,35,113,40,on);
        if (sign <= 0) g.fill(106,38,112,40,sign < 0 ? on : DIM);
        if (sign >= 0) g.fill(111,38,117,40,sign > 0 ? on : DIM);
        g.fill(110,38,113,41,SHADOW);
        g.fill(111,39,112,40,PAPER);
        g.fill(110,45,113,49,beat.dial().high() && !upgraded() ? GOLD : DIM);
        if (beat.dial().broken()) {
            g.fill(121,44,125,48,RED);
            g.fill(122,42,124,44,PAPER);
        } else if (upgraded()) {
            g.fill(109,46,114,48,SHADOW);
        }
        var value = beat.dial();
        if (overKey(PAGE)) g.fill(93,50,130,51,PAPER);
        if (!value.broken()) {
            int hand = value.steps();
            double angle = Math.toRadians(hand);
            double sine = Math.sin(angle), cosine = Math.cos(angle);
            for (int n = 3; n <= 18; ++n) {
                int x = 111 - (int)Math.round(sine * n), y = 73 - (int)Math.round(cosine * n);
                g.fill(x, y, x + 1, y + 1, value.high() ? GOLD : PAPER);
            }
            g.fill(109,71,114,76,0xffa25c2f);
            g.fill(110,72,113,74,0xffffd18b);
        } else {
            ProcessArt.text(g, CONNECTION[settings.cut()], 111, 65, 44, RED);
        }
        ProcessArt.text(g, STEPS[settings.notch() - LIMIT_LOW], 111, 83, 34,
                overKey(LIMIT) ? PAPER : value.high() ? GOLD : MINT);
        if (overKey(LESS) || overKey(MORE)) {
            int x = overKey(LESS) ? 85 : 137;
            g.fill(x - 4,92,x + 5,93,PAPER);
        }
        chart(g, frame.phase());
    }

    private void side(GuiGraphicsExtractor g, Beat beat, int channel, int cx, int shaft, int initial,
                      int step, float fraction) {
        int value = channel == CYAN ? beat.cyan() : beat.brass();
        int hue = channel == CYAN ? ICE : AMBER;
        boolean pumping = beat.branch() == channel && beat.amount() != 0;
        boolean open = step >= DIAGNOSTIC && step < RESTORE && run.setup().cut() == channel;
        boolean hot = overKey(channel);
        ProcessArt.text(g, VALUES[value / QUARTER], cx, 24, 44, hot ? PAPER : hue);
        ProcessArt.text(g, EMPTY[initial], cx, 83, 43, hot ? PAPER : SILVER);
        // A tank does not receive its next stroke until the packet arrives.
        int height = Math.round(32F * value / ProcessWater.RESERVE_MB);
        int edge = 78 - height;
        if (height > 0) {
            g.fill(cx-11,edge,cx+12,78,WATER);
            g.fill(cx-10,edge,cx-7,78,LIP);
            g.fill(cx-11,edge,cx+12,edge+1,ICE);
        }
        for (int k = 0; k < 4; ++k) {
            int y = 47 + k * 8;
            g.fill(cx+9,y,cx+13,y+1,DIM);
        }
        int start = Math.max(46, 77 - initial * 2);
        g.fill(cx-15,start,cx-11,start+1,hue);
        if (pumping) {
            g.fill(Math.min(111, cx),37,Math.max(111,cx)+1,39,0xff347b91);
            int x = Math.round(111 + (cx - 111) * Math.min(1, fraction * 1.35F));
            g.fill(x-1,37,x+2,39,ICE);
            if (fraction > .74F && edge > 46) {
                int y = 46 + Math.round((fraction - .74F)/.26F*(edge-47));
                g.fill(cx-1, y, cx+1, y+1, ICE);
            }
        }
        // A disengaged drive exposes a gap between the two teeth.
        int brush = hot ? PAPER : open ? RED : hue;
        if (open) {
            g.fill(shaft-3,60,shaft-1,63,RED);
            g.fill(shaft+2,60,shaft+4,63,RED);
            g.fill(shaft-1,58,shaft+2,60,RED);
        } else {
            int index = pumping ? (int)(fraction * 10) % 10 : 2;
            g.fill(shaft-2,60,shaft+3,63,brush);
            int dx = WHEEL[index] / 2, dy = FALL[index] / 2;
            g.fill(shaft+dx,61+dy,shaft+dx+1,62+dy,PAPER);
        }
        if (run.setup().cut() == channel) g.fill(cx-12,93,cx+13,94,RED);
    }

    private void chart(GuiGraphicsExtractor g, float phase) {
        for (int i = 0; i < LENGTH; ++i) {
            int x = 29 + 6*i;
            var step = run.beat(i);
            if (step.dial().broken()) {
                g.fill(x,100,x+4,108,0xff873c30);
                g.fill(x,113,x+4,116,RED);
                continue;
            }
            int dy = Math.round(6F * step.dial().steps() / Deviation.STEPS);
            if (dy > 0) g.fill(x,104-dy,x+4,104,ICE);
            else if (dy < 0) g.fill(x,105,x+4,105-dy,AMBER);
            if (step.dial().high()) g.fill(x,97,x+4,98,GOLD);
            if (step.amount() > 0) g.fill(x,113,x+4,117,step.branch() == CYAN ? ICE : AMBER);
            else g.fill(x,114,x+4,115,DIM);
        }
        int x = 28 + Math.round(phase * (6 * LENGTH));
        g.fill(x,96,x+1,119,PAPER);
        g.fill(x-1,96,x+2,98,PAPER);
    }

    @Override void describeMode(ITooltipBuilder tip, boolean bypass, Ratings readings) {
        tip.add(text(bypass ? "level.straight" : "level.wiring"));
        tip.add(text("level.alarm"));
    }

    @Override void describePosition(ITooltipBuilder tip, double phase) {
        var b = reel().at(phase);
        tip.add(text("level.snapshot", VALUES[b.tank()/QUARTER],
                VALUES[b.cyan()/QUARTER], VALUES[b.brass()/QUARTER]));
        tip.add(DeviationRelayBlock.condition(b.dial()));
        tip.add(text("level.receipt", EngineeringUnits.energy(b.spent()), EngineeringUnits.volume(b.amount())));
        tip.add(text("level.track"));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        var trial = reel();
        var setup = trial.setup();
        var now = trial.at(preview().frame(now()).phase());
        var dial = setup.dial();
        if (regulator(x, y)) {
            int reserve = x < 111 ? now.cyan() : now.brass();
            tip.add(text("level.liquid", VALUES[reserve / QUARTER], EMPTY[x < 111 ? setup.primeA() : setup.primeB()]));
            tip.add(text("level.drag"));
            return;
        }
        switch (keyAt(x, y)) {
            case FEED -> {
                tip.add(text("level.reserve", EngineeringUnits.volume(now.tank()),
                        EngineeringUnits.volume(FLOOR * ProcessWater.BUCKET_MB)));
                tip.add(text("level.reset"));
            }
            case GEAR -> {
                var speed = setup.speed();
                tip.add(text("level.motor", EngineeringUnits.power(speed.powerW),
                        EngineeringUnits.volume(speed.packetMb)));
                tip.add(text("level.gear"));
            }
            case SPOOL -> {
                tip.add(stage(now));
                tip.add(text("level.jump"));
            }
            case PAGE -> {
                tip.add(DeviationRelayBlock.condition(now.dial()));
                tip.add(text("level.mismatch"));
                tip.add(text("level.alarm"));
            }
            case LESS, MORE, LIMIT -> {
                tip.add(text("level.edge", EngineeringUnits.volume(dial.limit()), EngineeringUnits.volume(dial.release())));
                tip.add(text("level.knob"));
            }
            case CYAN, BRASS -> {
                tip.add(CONNECTION[setup.cut()]);
                tip.add(text("level.cut"));
                tip.add(text("level.alarm"));
            }
        }
    }
}
