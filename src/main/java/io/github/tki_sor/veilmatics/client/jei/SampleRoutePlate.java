package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.retained;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.server.FreightHubEntity.*;

import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.server.FreightGateEntity;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/// One plate on one conveyor: loose stock, a sample, or an exact kit call.
/// Booked materials wait at the junction instead of filling a free store.
final class SampleRoutePlate extends ProcessPlate {
    private static final int LAB = 0, STOCK = 1, KIT = 2, SIGNAL = 3;
    private static final int EDGES = 4, APPROACH = 2 * TransportBlock.INTERVAL;
    private static final int ROLL = journeyTicks(EDGES), COST = journeyJ(EDGES, 1);
    private static final int RECEIPT = APPROACH + ROLL, RUN = RECEIPT + TransportBlock.INTERVAL;
    private static final int Y = 77, HUB = 74, TEE = 114, EXIT = 134;
    private static final int STEEL = 0xff496676, DECK = 0xff1b3440, COPPER = 0xffb67248;
    private static final int TABS = 0xffedb16e;
    private static final Component CHARGE = Component.literal(EngineeringUnits.energy(COST));
    private static final Component TIME = Component.literal(EngineeringUnits.duration(Electrical.seconds(ROLL)));
    private static final String[] PARTS = {"dock", "junction", "rollers", "issue", "approach"};
    private final ItemStack plate = IRON_PLATE.get().getDefaultInstance();
    private final ItemStack feeder = DEMAND_FEEDER_ITEM.get().getDefaultInstance();
    private final ItemStack hub = FREIGHT_HUB_ITEM.get().getDefaultInstance();
    private final ItemStack crate = WORKS_CRATE_ITEM.get().getDefaultInstance();
    private boolean waiting;

    static MachineRecipe recipe() {
        return MachineRecipes.card(Machine.WAREHOUSING, "sample_route", "sample_route.title",
                List.of(), List.of(stack(Port.RIGHT, FREIGHT_GATE_ITEM.get(), 3), stack(Port.BOTTOM, FREIGHT_HUB_ITEM.get(), 1),
                        stack(Port.TOP, FREIGHT_GALLERY_ITEM.get(), 5), stack(Port.REAR, DEMAND_FEEDER_ITEM.get(), 1),
                        stack(Port.LEFT, BELT_ITEM.get(), 3), stack(Port.FRONT, INDUSTRIAL_ANALYZER_ITEM.get(), 1),
                        stack(Port.TOP, STOCK_GRIP_ITEM.get(), 1), stack(Port.BOTTOM, WORKS_CRATE_ITEM.get(), 2)),
                List.of(), new ProcessStats(ProcessStats.Power.GRID_IN, COST, RUN, 0),
                say("issue"), say("dock"));
    }

    private static Component say(String id, Object... args) { return MachineRecipe.text("sample_route." + id, args); }

    static void slots(IRecipeLayoutBuilder b, MachineRecipe recipe, long bucket) {
        for (int i = 0; i < PARTS.length; i++)
            retained(b, recipe.kept().get(i), 5+i*20, 46, say(PARTS[i]));
        retained(b, recipe.kept().get(5), 174, 92, say("arrive"));
        retained(b, recipe.kept().get(6), 174, 65, say("grip"));
        retained(b, recipe.kept().get(7), 148, 46, say("priority"));
    }

    SampleRoutePlate(MachineRecipe recipe) { super(recipe, null, new Track(8, 113, 88)); }
    private int route() { return preview().setting(0, LAB); }
    // Only the analyzer lies one full conveyor beyond its gate. The two
    // bins meet the gate directly: their contracts end at the lip.
    private int duration() { return route() == LAB ? RUN : RECEIPT; }
    private boolean closed() { return preview().setting(1, 0) == 1; }
    @Override boolean stalled() { return waiting; }
    @Override Component displayTitle() { return waiting ? say("wait") : recipe.title(); }

    @Override Component stage(double p) {
        double t = p * duration();
        if (t < APPROACH) return say(route() == LAB ? "tagged" : route() == KIT ? "kit" : "loose");
        if (t < RECEIPT - (route() == LAB ? 0 : FreightGateEntity.SLIDE)) return say("route");
        return say(route() == LAB ? "last" : route() == KIT ? "bay" : "store");
    }

    @Override int keyAt(double x, double y) {
        if (y >= 23 && y < 39) {
            if (x >= 4 && x < 44) return LAB;
            if (x >= 44 && x < 84) return STOCK;
            if (x >= 84 && x < 124) return KIT;
            if (x >= 128 && x < 200) return SIGNAL;
        }
        if (x >= EXIT-9 && x <= EXIT+9) {
            if (y >= 45 && y < 64) return STOCK;
            if (y >= 91 && y < 110) return LAB;
        }
        return x >= EXIT+11 && x <= EXIT+29 && y >= 68 && y < 87 ? KIT : -1;
    }

    @Override void pressKey(int key) {
        long at = now();
        if (key == SIGNAL) {
            preview().settingAt(1, closed() ? 0 : 1);
            if (waiting && preview().paused()) preview().togglePause(at);
        } else {
            preview().settingAt(0, key);
            preview().cycleTicks(duration(), at);
            preview().seek(0, at);
            preview().togglePause(at);
        }
        waiting = false;
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        var key = keyAt(x,y);
        if (key == SIGNAL) tip.add(say(closed() ? "release" : "block"));
        else if (key == KIT || x >= 145 && y >= 65 && y < 90) tip.add(say("grip"));
        else if (key == STOCK || x >= 124 && y < 64) tip.add(say("priority"));
        else if (x < 102 && y > 87)
            tip.add(MachineRecipe.text("marshalling.cost", EDGES, CHARGE, TIME, EngineeringUnits.power(RATED_W)));
        else tip.add(say(waiting ? "release" : "issue"));
    }

    static void paint(GuiGraphicsExtractor g, MachineRecipe recipe) {
        g.fill(0,19,204,122,0xff12232b);
        for (int i = 0; i < PARTS.length; i++) {
            int x = 4+i*20;
            g.fill(x,45,x+18,63,DECK);
        }
        g.fill(171,63,193,87,STEEL);
        g.fill(172,64,192,86,INK);
        g.fill(171,89,193,111,STEEL);
        g.fill(172,90,192,110,INK);
    }

    private void tab(GuiGraphicsExtractor g, int n, int x, String key, boolean active) {
        int ink = n == KIT ? TABS : n == LAB ? MINT : SILVER;
        int edge = active ? ink : STEEL;
        g.fill(x,23,x+39,39,overKey(n) ? PAPER : edge);
        g.fill(x+1,24,x+38,38,active ? DECK : INK);
        if (active) {
            g.fill(x+1,36,x+38,38,ink);
            if (n == KIT) g.fill(x+17,36,x+22,38,DECK);
        }
        text(g,say(key),x+19,26,36,active ? PAPER : SILVER);
    }

    private void shutter(GuiGraphicsExtractor g, boolean shut) {
        int lamp = shut ? GOLD : MINT;
        g.fill(128,23,200,39,overKey(SIGNAL) ? PAPER : STEEL);
        g.fill(129,24,199,38,INK);
        g.fill(132,27,148,35,STEEL);
        int x = shut ? 132 : 141;
        g.fill(x,26,x+7,36,lamp);
        text(g,say(shut ? "shut" : "open"),174,26,46,lamp);
    }

    private void path(GuiGraphicsExtractor g, int dir, boolean on, int t) {
        int y = Y+23*dir;
        FreightPlate.rollers(g,TEE,Y,23,dir,on,t);
        FreightPlate.rollers(g,TEE,y,20,0,on,t);
        int cue = dir > 0 && closed() ? GOLD : on ? MINT : STEEL;
        g.fill(EXIT-8,y-9,EXIT+9,y+9,overKey(dir > 0 ? LAB : STOCK) ? PAPER : COPPER);
        g.fill(EXIT-7,y-8,EXIT+8,y+8,INK);
        g.fill(EXIT-6,y-7,EXIT+7,y-5,cue);
        if (dir < 0) FreightPlate.icon(g,plate,EXIT,y+1,11);
        else for (int i=0;i<3;i++) {
            g.fill(EXIT-2+i,y-3+i,EXIT+i,y+1+i,cue);
            g.fill(EXIT-2+i,y+3-i,EXIT+i,y+5-i,cue);
        }
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        boolean lab = route() == LAB, kit = route() == KIT, demand = lab || kit;
        int duration = duration();
        float tick = frame.phase()*duration;
        waiting = demand && closed() && tick >= APPROACH;
        if (waiting) {
            tick = APPROACH;
            if (!preview().paused() || frame.phase()*duration > APPROACH+.01f)
                preview().seek((APPROACH+.001)/duration, now());
        }
        tab(g,LAB,4,"tagged",lab);
        tab(g,STOCK,44,"loose",!demand);
        tab(g,KIT,84,"kit",kit);
        shutter(g,closed());
        int spin = (int) tick;
        FreightPlate.rollers(g,22,Y,52,0,tick < APPROACH,spin);
        FreightPlate.icon(g,demand ? feeder : crate,13,Y,18);
        boolean rolling = !waiting && tick >= APPROACH && tick < RECEIPT;
        FreightPlate.rollers(g,HUB,Y,40,0,rolling,spin);
        FreightPlate.rollers(g,EXIT+8,100,28,0,lab && tick>=RECEIPT,spin);
        FreightPlate.rollers(g,TEE,Y,40,0,kit && rolling,spin);
        path(g,-1,!demand && rolling,spin);
        path(g,1,lab && rolling,spin);
        int order = closed() ? GOLD : kit ? TABS : STEEL;
        g.fill(146,68,163,86,overKey(KIT) ? PAPER : COPPER);
        g.fill(147,69,162,85,INK);
        g.fill(149,71,160,73,order);
        for (int i=0;i<3;i++) g.fill(150+3*i,76,152+3*i,82,order);
        FreightPlate.icon(g,crate,182,81,11);
        g.fill(174,85,190,87,order);
        for (int x = HUB; x <= TEE; x += TEE-HUB) {
            g.fill(x-8,Y-9,x+9,Y+10,COPPER);
            g.fill(x-7,Y-8,x+8,Y+9,DECK);
            g.fill(x-4,Y-7,x+5,Y-5,waiting ? GOLD : MINT);
        }
        FreightPlate.icon(g,hub,HUB,Y+2,14);
        int rail = waiting ? GOLD : kit ? TABS : MINT;
        int dy = lab ? 1 : kit ? 0 : -1;
        g.fill(TEE-7,Y,TEE-2,Y+2,rail);
        for (int d=0; d<4; d++) g.fill(TEE-3+d,Y+d*dy,TEE-1+d,Y+2+d*dy,rail);
        if (kit) g.fill(TEE+1,Y,TEE+8,Y+2,rail);
        else g.fill(TEE,Y+(lab ? 4 : -5),TEE+2,Y+(lab ? 9 : -3),rail);
        text(g,say("stock"),184,50,35,demand ? SILVER : MINT);
        g.fill(174,109,190,111,closed() ? GOLD : lab ? MINT : STEEL);

        // The first belt has already taken one real item before the jam.
        // Booked stock waits upstream, not in a phantom second warehouse.
        float age = tick-APPROACH;
        float p = Math.clamp((age-LOAD_TICKS)/(ROLL-LOAD_TICKS-FreightGateEntity.SLIDE),0,1)*(EDGES-.5f)
                + .5f*Math.clamp((age-ROLL+FreightGateEntity.SLIDE)/FreightGateEntity.SLIDE,0,1);
        float x = age < 0 ? 24+40*tick/APPROACH : age < LOAD_TICKS ? 64+10*age/LOAD_TICKS
                : kit ? HUB+20*p : HUB+20*Math.min(p,2)+20*Math.max(0,p-3);
        float y = Y + 23*dy*Math.clamp(p-2,0,1);
        if (lab && tick >= RECEIPT) x += 40*(tick-RECEIPT)/TransportBlock.INTERVAL;
        if (waiting) x = 61;
        FreightPlate.icon(g,plate,x,y,14);
        if (demand) clip(g,Math.round(x),Math.round(y),kit);
        railMeter(g,tick,duration,rolling,rail);
    }

    /// The same edge profile as DispatchPaper on the actual carrier.
    private static void clip(GuiGraphicsExtractor g, int x, int y, boolean kit) {
        g.fill(x-6,y+5,x+7,y+9,INK);
        if (kit) {
            g.fill(x-5,y+6,x-1,y+8,TABS);
            g.fill(x+2,y+6,x+6,y+8,TABS);
        } else {
            g.fill(x-5,y+6,x+6,y+8,MINT);
            g.fill(x-5,y+6,x-2,y+8,PAPER);
        }
    }

    /// The bracket measures the powered section, not the two approach
    /// conveyors or the last belt to the analyzer. Keep the scrubber live.
    private static void railMeter(GuiGraphicsExtractor g, float t, int duration, boolean rolling, int rail) {
        int a = 8+Math.round(88F*APPROACH/duration);
        int b = 8+Math.round(88F*RECEIPT/duration);
        int i = 8+Math.round(88*t/duration);
        int brace = rolling ? TABS : COPPER;
        g.fill(5,91,99,105,DECK);
        for (int x=8; x<22; x+=4) {
            g.fill(x,94,x+3,102,brace);
            g.fill(x+1,94,x+2,102,rolling ? PAPER : TABS);
        }
        text(g,CHARGE,41,94,32,rolling ? TABS : SILVER);
        text(g,TIME,78,94,39,PAPER);
        g.fill(a,105,b+1,107,brace);
        g.fill(a,107,a+1,111,brace);
        g.fill(b,107,b+1,111,brace);
        g.fill(8,112,97,115,STEEL);
        g.fill(8,112,i+1,115,rail);
        g.fill(a,112,a+1,116,INK);
        g.fill(b,112,b+1,116,INK);
        g.fill(i-1,109,i+2,118,GOLD);
    }
}
