package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.FreightPlate.icon;
import static io.github.tki_sor.veilmatics.client.jei.FreightPlate.rollers;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.retained;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.server.FreightHubEntity.*;

import io.github.tki_sor.veilmatics.client.DispatchSurvey;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.server.RopeTurnEntity;
import io.github.tki_sor.veilmatics.simulation.CableFeed;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.RopeSpan;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/// One actual departure, not a steady-state rate. Both orders share the
/// same winch. A gate abuts the hub on either side, so each quote pays one
/// roller step. The issuing shoe travels during the first paid stroke.
final class DistrictPlate extends ProcessPlate {
    private static final int DISTANCE = 4, KIT = 5, LAB = 6, RELAY = 7, SURVEY = 8;
    private static final int IN = 90, OUT = 108;
    private static final int LEFT = 54, RIGHT = 144, ROPE = 44, PAN = 60, RAIL = 88;
    private static final int FRAME = 0xff496674, BEAM = 0xff1b3440, BRASS = 0xffbe7b49;
    private static final int HANDOFF = journeyTicks(1);
    private static final RopeSpan[] SPANS = {new RopeSpan(8, 0), new RopeSpan(16, 0), new RopeSpan(24, 0)};
    private static final int NEED = 8;
    private static final int[] CHIMNEYS = {68, 81, 103, 114, 158, 186}, POSTS = {LEFT, RIGHT}, BENT = {LEFT, IN, OUT, RIGHT};
    private static final Component[] LIMITS = {
            Component.literal("1"), Component.literal("4"), Component.literal("8"), Component.literal("16")
    };
    private record Ticket(RopeSpan span, @Nullable RopeSpan second, int order, int quantity, Component distance,
                          Component joules, Component duration, Component manifest) {
        static Ticket issue(RopeSpan span, @Nullable RopeSpan second, int order, int n) {
            int bill = cost(span,n) + (second == null ? 0 : second.energyJ(n, 0));
            var length = second == null ? say("length",span.run()) : Component.literal(span.run()+"+"+second.run());
            return new Ticket(span, second, order, n, length, Component.literal(EngineeringUnits.energy(bill)),
                    Component.literal(EngineeringUnits.duration(Electrical.seconds(flight(span,second)+HANDOFF))),
                    Component.literal(n+" / "+order));
        }
    }
    private Ticket ticket = Ticket.issue(SPANS[1], null, NEED, NEED);
    private final ItemStack copper = Items.COPPER_INGOT.getDefaultInstance();
    private final ItemStack sample = IRON_PLATE.get().getDefaultInstance();

    static MachineRecipe recipe() {
        return MachineRecipes.card(Machine.WAREHOUSING, "district_freight", "air_order.title", List.of(),
                List.of(stack(Port.REAR, FREIGHT_DISPATCHER_ITEM.get(), 1),
                        stack(Port.LEFT, WORKS_CRATE_ITEM.get(), 1), stack(Port.TOP, ROPEWAY_STATION_ITEM.get(), 1),
                        stack(Port.BOTTOM, FREIGHT_HUB_ITEM.get(), 1), stack(Port.RIGHT, FREIGHT_GATE_ITEM.get(), 1),
                        stack(Port.TOP, STOCK_GRIP_ITEM.get(), 1), stack(Port.FRONT, INDUSTRIAL_ANALYZER_ITEM.get(), 1),
                        stack(Port.TOP, ROPEWAY_STATION_ITEM.get(), 1), stack(Port.LEFT, FREIGHT_GATE_ITEM.get(), 1),
                        stack(Port.LEFT, WORKS_CRATE_ITEM.get(), 1),
                        stack(Port.BOTTOM, ROPE_TURN_ITEM.get(), 2), stack(Port.TOP, ROPEWAY_STATION_ITEM.get(), 2)),
                List.of(), new ProcessStats(ProcessStats.Power.GRID_IN, cost(SPANS[1], NEED),
                        ticks(SPANS[1]) + HANDOFF, 0), say("connect"), say("count"));
    }

    private static Component say(String id, Object... args) { return MachineRecipe.text("air_order." + id, args); }
    private static int ticks(RopeSpan span) { return span.strokes() * RopeSpan.PERIOD; }
    private static int flight(RopeSpan span, @Nullable RopeSpan second) {
        return ticks(span) + (second == null ? 0 : ticks(second) + RopeTurnEntity.TICKS);
    }
    private static int cost(RopeSpan span, int n) { return span.energyJ(n, 0) + journeyJ(1, n); }

    static void slots(IRecipeLayoutBuilder b, MachineRecipe recipe, long bucket) {
        var kept = recipe.kept();
        retained(b, kept.get(0), 26, 52, say("connect"));
        retained(b, kept.get(1), 6, 52, say("source"));
        retained(b, kept.get(2), LEFT-8, 52, say("span"));
        retained(b, kept.get(3), RIGHT-8, 80, say("hub"));
        retained(b, kept.get(4), RIGHT+16, 80, say("gate"));
        retained(b, kept.get(5), 88, 68, say("stock"));
        retained(b, kept.get(6), 184, 80, say("samples"));
        retained(b, kept.get(7), RIGHT-8, 52, say("hub"));
        retained(b, kept.get(8), RIGHT-32, 80, say("gate"));
        retained(b, kept.get(9), 88, 84, say("stock"));
        retained(b, kept.get(10), 161, 55, say("bend"));
        retained(b, kept.get(11), 182, 55, say("drive"));
    }

    DistrictPlate(MachineRecipe recipe) { super(recipe, null, new Track(7, 112, 61)); }
    private RopeSpan line() {
        var rig = preview().freight;
        return rig != null ? rig.first() : SPANS[preview().setting(0, 1)];
    }
    private @Nullable RopeSpan onward() {
        var rig = preview().freight;
        return rig == null ? preview().setting(3, 0) == 0 ? null : line() : rig.next();
    }
    private int dial() { return preview().setting(1, 2); }
    private boolean lab() { return preview().setting(2, LAB) == LAB; }
    private boolean relay() { return onward() != null; }
    private int order() { return lab() ? NEED : 2; }
    private int count() { return Math.min(CableFeed.batch(dial()), order()); }

    @Override int keyAt(double x, double y) {
        if (y >= 22 && y < 37) {
            if (x >= 4 && x < 80) return (int) ((x-4)/19);
            if (x >= 83 && x < 119) return DISTANCE;
        }
        if (x >= 159 && x < 200 && y >= 39 && y < 54) return RELAY;
        if (x >= 4 && x < 72 && y >= 76 && y < 104
                && (preview().freight != null || DispatchSurvey.measured() != null)) return SURVEY;
        if (y >= 102 && y < 119) {
            if (x >= 77 && x < 136) return KIT;
            if (x >= 142 && x < 201) return LAB;
        }
        return -1;
    }

    @Override void pressKey(int key) {
        if (key == SURVEY) {
            if (preview().freight == null) {
                var rig = DispatchSurvey.measured();
                if (rig == null) return;
                preview().freight = rig;
                preview().settingAt(1, rig.dial());
            } else preview().freight = null;
        } else if (key == DISTANCE) {
            preview().freight = null;
            preview().settingAt(0, (preview().setting(0, 1) + 1) % SPANS.length);
        }
        else if (key == LAB || key == KIT) preview().settingAt(2, key);
        else if (key == RELAY) {
            preview().settingAt(3, relay() ? 0 : 1);
            preview().freight = null;
        }
        else preview().settingAt(1, key);
        long at = now();
        preview().cycleTicks(flight(line(),onward()) + HANDOFF, at);
        preview().seek(0, at);
        preview().togglePause(at);
    }

    @Override Component stage(double p) {
        int travel = flight(line(),onward());
        double t = p * (travel + HANDOFF);
        if (t < CableFeed.FEED_TICKS) return say("load");
        if (relay() && t >= ticks(line()) && t < ticks(line()) + RopeTurnEntity.TICKS) return say("slide");
        if (t < travel) return say(relay() && t > ticks(line()) ? "last" : "cross");
        return say(lab() ? "lab" : "kit");
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        int key = keyAt(x,y);
        if (key == SURVEY) {
            tip.add(say(preview().freight == null ? "copy" : "reset"));
            var rig = preview().freight != null ? preview().freight : DispatchSurvey.measured();
            if (rig != null) {
                detail(tip, rig.first());
                if (rig.next() != null) detail(tip, rig.next());
                tip.add(say("example", CableFeed.batch(rig.dial())));
            }
        } else if (key == KIT || key == LAB) tip.add(say(key == KIT ? "stock" : "samples"));
        else if (key == RELAY || relay() && key < 0 && x >= IN-8 && x <= OUT+8 && y >= 39 && y < 71) {
            tip.add(say("bend"));
            tip.add(say("drive"));
        }
        else if (key == DISTANCE) tip.add(say("span"));
        else if (key >= 0) tip.add(say("limit", CableFeed.batch(key)));
        else if (x >= 119 && y < 39) {
            var first = EngineeringUnits.energy(line().energyJ(count(), 0));
            var hub = EngineeringUnits.energy(journeyJ(1, count()));
            var second = onward();
            if (second != null && !second.equals(line()))
                tip.add(say("pair", first, EngineeringUnits.energy(second.energyJ(count(),0)), hub));
            else tip.add(say(second != null ? "fare" : "cost", first, hub));
        } else if (x < 74 && y > 73) {
            tip.add(say("count"));
            tip.add(say("probe"));
        }
        else if (y > 73) tip.add(say("gate"));
        else tip.add(say("connect"));
    }

    private static void detail(ITooltipBuilder tip, RopeSpan span) {
        tip.add(say("geometry", span.run(), span.baseRise() > 0 ? "+" + span.baseRise() : span.baseRise(),
                span.near(), span.far()));
    }

    static void paint(GuiGraphicsExtractor g, MachineRecipe recipe) {
        g.fill(0,19,204,122,0xff12232b);
        // Silhouettes sit below the load line, not behind its item icon.
        g.fill(3,39,201,72,0xff112832);
        g.fill(3,53,201,72,0xff15313a);
        for (int x : CHIMNEYS) {
            int h = 63 - (x * 5) % 9;
            g.fill(x,h,x+4,72,BEAM);
            g.fill(x-1,h,x+5,h+1,FRAME);
            g.fill(x-4,h+6,x+8,72,BEAM);
            g.fill(x-2,h+7,x,h+8,0xff936442);
        }
        g.fill(4,69,64,72,FRAME);
        g.fill(134,69,200,72,FRAME);
        g.fill(RIGHT-4,72,RIGHT+5,81,FRAME);
        g.fill(RIGHT-2,72,RIGHT+3,81,INK);
    }

    private void key(GuiGraphicsExtractor g, int k, int x, int y, int w, Component caption, int dye) {
        int edge = overKey(k) ? PAPER : dye;
        g.fill(x,y,x+w,y+15,edge);
        g.fill(x+1,y+1,x+w-1,y+13,dye == FRAME ? INK : BEAM);
        text(g,caption,x+w/2,y+3,w-3,dye == FRAME ? SILVER : PAPER);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        int dye = lab() ? MINT : GOLD;
        var span = line();
        var second = onward();
        boolean turn = second != null;
        if (ticket.span != span || ticket.second != second || ticket.quantity != count() || ticket.order != order())
            ticket = Ticket.issue(span, second, order(), count());
        int flight = flight(span,second);
        int total = flight + HANDOFF;
        float age = frame.phase()*total;
        for (int i=0; i<4; i++) key(g,i,4+i*19,22,18,LIMITS[i],dial() == i ? GOLD : FRAME);
        key(g,DISTANCE,83,22,35,ticket.distance,preview().freight != null ? MINT : WATER);
        text(g,ticket.joules,142,25,44,GOLD);
        text(g,ticket.duration,182,25,36,PAPER);
        key(g,RELAY,159,39,41,say("relay"),turn ? WATER : FRAME);
        if (!turn && !overKey(RELAY)) g.fill(159,54,200,72,0x7d12232b);
        key(g,KIT,77,103,58,say("kit"),lab() ? FRAME : GOLD);
        key(g,LAB,142,103,58,say("lab"),lab() ? MINT : FRAME);
        // JEI paints its slots first. Span only the clear gaps, leaving
        // both gates and the actual hub visible and independently clickable.
        for (int i=-2; i<2; i++) {
            int x = RIGHT+24*i+8;
            boolean active = (i >= 0) == lab();
            rollers(g,x,RAIL,8,0,active && age >= flight,(int) age);
            int ink = active ? dye : FRAME;
            for (int k=0; k<3; k++) {
                int u = x+(i < 0 ? 4-k : 2+k);
                g.fill(u,RAIL-2+k,u+2,RAIL+3-k,ink);
            }
        }
        g.fill(88,100,129,101,lab() ? FRAME : GOLD);
        g.fill(160,100,200,101,lab() ? MINT : FRAME);
        for (int x : turn ? BENT : POSTS) {
            g.fill(x-8,ROPE,x-6,PAN,FRAME);
            g.fill(x+6,ROPE,x+8,PAN,FRAME);
            g.fill(x-9,ROPE-2,x+9,ROPE+2,BRASS);
            g.fill(x-8,ROPE-3,x+8,ROPE-2,GOLD);
        }
        var part = lab() ? sample : copper;
        int leg = ticks(span);
        if (turn) {
            cable(g,span,LEFT,IN);
            cable(g,second,OUT,RIGHT);
            // The paired sliding trays are staggered, just as on the floor.
            g.fill(IN-8,53,OUT+8,70,BEAM);
            rollers(g,IN-7,68,OUT-IN+14,0,age>=leg && age<leg+RopeTurnEntity.TICKS,(int)age);
            g.fill(IN-6,54,IN-4,65,FRAME);
            g.fill(OUT+4,54,OUT+6,65,FRAME);
        } else cable(g,span,LEFT,RIGHT);
        if (turn && age >= leg && age < leg + RopeTurnEntity.TICKS) {
            float t = Math.clamp((age-leg-CableFeed.FEED_TICKS)/(RopeTurnEntity.TICKS-CableFeed.FEED_TICKS),0,1);
            int x = IN + Math.round((OUT-IN)*t*t*(3-2*t));
            int y = PAN-2+Math.round(t*2);
            g.fill(x-8,y+5,x+8,y+8,BRASS);
            g.fill(x-6,y+6,x+6,y+7,dye);
            if (!lab()) g.fill(x-1,y+6,x+2,y+7,BEAM);
            icon(g,part,x,y-1,12);
        } else if (age < flight) {
            boolean last = turn && age >= leg;
            int from = last ? OUT : LEFT, to = turn && !last ? IN : RIGHT;
            var line = last ? second : span;
            double step = (last ? age - leg - RopeTurnEntity.TICKS : age)/RopeSpan.PERIOD;
            double d = line.distance(step);
            int x = from + (int)Math.round(d*(to-from)/line.run());
            int y = wire(line,d) + (int)Math.round(line.drop(step));
            g.fill(x-4,y-2,x+5,y+2,BRASS);
            g.fill(x-3,y-2,x+3,y-1,PAPER);
            g.fill(x-1,y+2,x+2,y+8,BRASS);
            g.fill(x-9,y+6,x+10,y+24,BRASS);
            g.fill(x-8,y+7,x+9,y+23,INK);
            g.fill(x-7,y+8,x+8,y+20,BEAM);
            int start = x - Math.round(20*(1-CableFeed.slide((long)age,age%1)));
            icon(g,part,start,y+14,13);
            g.fill(x-6,y+20,x+7,y+22,dye);
            if (!lab()) g.fill(x-1,y+20,x+2,y+22,INK);
        } else {
            float p = (age-flight)/HANDOFF;
            float x = RIGHT + (lab() ? 24 : -24) * Math.max(0,2*p-1);
            icon(g,part,x,PAN+(RAIL-PAN)*Math.min(1,2*p),14);
        }
        // A manifest is reserved at pickup. It isn't a delivery receipt.
        boolean site = preview().freight != null;
        if (site || DispatchSurvey.measured() != null) {
            int ink = overKey(SURVEY) ? PAPER : site ? MINT : BRASS;
            g.fill(4,76,72,104,ink);
            g.fill(5,77,71,103,BEAM);
            for (int t = 0; t <= 8; t++) g.fill(8+7*t,77,9+7*t,t%4 == 0 ? 81 : 79,ink);
        } else g.fill(4,76,72,104,BEAM);
        icon(g,part,16,88,17);
        text(g,ticket.manifest,47,83,41,dye);
        for (int i=0; i<order(); i++) {
            int x = 7 + 62*i/order();
            g.fill(x,97,6 + 62*(i+1)/order(),100,i<count() ? dye : FRAME);
        }
        int position = 7+Math.round(61*frame.phase());
        g.fill(7,111,69,114,FRAME);
        g.fill(7,111,position+1,114,dye);
        g.fill(position-1,108,position+2,118,GOLD);
    }

    private static void cable(GuiGraphicsExtractor g, RopeSpan span, int from, int to) {
        for (int x=from+8; x<to-8; x++) {
            int y = wire(span,(double)(x-from)*span.run()/(to-from));
            g.fill(x,y,x+1,y+2,FRAME);
            g.fill(x,y,x+1,y+1,SILVER);
        }
    }

    private static int wire(RopeSpan span, double d) {
        // Compress grade into the inset while preserving the sign, cable
        // sag and paid rise. A full-size mountain would cover the controls.
        double u = Math.clamp((d-RopeSpan.LEAD)/(span.run()-2*RopeSpan.LEAD), 0, 1);
        double sag = 4*span.sag()*u*(1-u);
        return ROPE + (int)Math.round(14*sag + Math.clamp(span.rise(),-4,4)*(.5-u));
    }
}
