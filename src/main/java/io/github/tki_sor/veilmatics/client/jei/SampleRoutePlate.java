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

/// One plate, two orders. The warehouse explicitly prefers iron; an addressed
/// specimen must nevertheless wait at the junction for its own branch.
final class SampleRoutePlate extends ProcessPlate {
    private static final int LAB = 0, STOCK = 1, SIGNAL = 2;
    private static final int EDGES = 4, APPROACH = 2 * TransportBlock.INTERVAL;
    private static final int ROLL = journeyTicks(EDGES), COST = journeyJ(EDGES, 1);
    private static final int RECEIPT = APPROACH + ROLL, RUN = RECEIPT + TransportBlock.INTERVAL;
    private static final int Y = 77, HUB = 74, TEE = 114, EXIT = 134;
    private static final int STEEL = 0xff496676, DECK = 0xff1b3440, COPPER = 0xffb67248;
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
                List.of(), List.of(stack(Port.RIGHT, FREIGHT_GATE_ITEM.get(), 2), stack(Port.BOTTOM, FREIGHT_HUB_ITEM.get(), 1),
                        stack(Port.TOP, FREIGHT_GALLERY_ITEM.get(), 4), stack(Port.REAR, DEMAND_FEEDER_ITEM.get(), 1),
                        stack(Port.LEFT, BELT_ITEM.get(), 3), stack(Port.FRONT, INDUSTRIAL_ANALYZER_ITEM.get(), 1)),
                List.of(), new ProcessStats(ProcessStats.Power.GRID_IN, COST, RUN, 0),
                say("issue"), say("dock"));
    }

    private static Component say(String id, Object... args) { return MachineRecipe.text("sample_route." + id, args); }

    static void slots(IRecipeLayoutBuilder b, MachineRecipe recipe, long bucket) {
        for (int i = 0; i < PARTS.length; i++)
            retained(b, recipe.kept().get(i), 5+i*20, 46, say(PARTS[i]));
        retained(b, recipe.kept().get(5), 174, 92, say("arrive"));
    }

    SampleRoutePlate(MachineRecipe recipe) { super(recipe, null, new Track(8, 113, 88)); }
    private boolean booked() { return preview().setting(0, LAB) == LAB; }
    private boolean closed() { return preview().setting(1, 0) == 1; }
    @Override boolean stalled() { return waiting; }
    @Override Component displayTitle() { return waiting ? say("wait") : recipe.title(); }

    @Override Component stage(double p) {
        if (p * RUN < APPROACH) return say(booked() ? "tagged" : "loose");
        if (p * RUN < RECEIPT) return say("route");
        return say(booked() ? "last" : "store");
    }

    @Override int keyAt(double x, double y) {
        if (y >= 23 && y < 39) {
            if (x >= 4 && x < 54) return LAB;
            if (x >= 54 && x < 104) return STOCK;
            if (x >= 119 && x < 200) return SIGNAL;
        }
        return x >= EXIT-9 && x <= EXIT+9 && y >= 91 && y < 110 ? SIGNAL : -1;
    }

    @Override void pressKey(int key) {
        long at = now();
        if (key == SIGNAL) {
            preview().settingAt(1, closed() ? 0 : 1);
            if (waiting && preview().paused()) preview().togglePause(at);
        } else {
            preview().settingAt(0, key);
            preview().seek(0, at);
            preview().togglePause(at);
        }
        waiting = false;
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        var key = keyAt(x,y);
        if (key == SIGNAL) tip.add(say(closed() ? "release" : "block"));
        else if (key == STOCK || x >= 124 && y < 72) tip.add(say("priority"));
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
        g.fill(171,89,193,111,STEEL);
        g.fill(172,90,192,110,INK);
    }

    private void tab(GuiGraphicsExtractor g, int n, int x, String key, boolean active) {
        int edge = active ? MINT : STEEL;
        g.fill(x,23,x+49,39,overKey(n) ? PAPER : edge);
        g.fill(x+1,24,x+48,38,active ? DECK : INK);
        if (active) g.fill(x+1,36,x+48,38,MINT);
        text(g,say(key),x+24,26,44,active ? PAPER : SILVER);
    }

    private void shutter(GuiGraphicsExtractor g, boolean shut) {
        int lamp = shut ? GOLD : MINT;
        g.fill(119,23,200,39,overKey(SIGNAL) ? PAPER : STEEL);
        g.fill(120,24,199,38,INK);
        g.fill(124,27,140,35,STEEL);
        int x = shut ? 124 : 133;
        g.fill(x,26,x+7,36,lamp);
        text(g,say(shut ? "shut" : "open"),169,26,54,lamp);
    }

    private void path(GuiGraphicsExtractor g, int dir, boolean on, int t) {
        int y = Y+23*dir;
        FreightPlate.rollers(g,TEE,Y,23,dir,on,t);
        FreightPlate.rollers(g,TEE,y,20,0,on,t);
        int cue = dir > 0 && closed() ? GOLD : on ? MINT : STEEL;
        g.fill(EXIT-8,y-9,EXIT+9,y+9,dir>0 && overKey(SIGNAL) ? PAPER : COPPER);
        g.fill(EXIT-7,y-8,EXIT+8,y+8,INK);
        g.fill(EXIT-6,y-7,EXIT+7,y-5,cue);
        if (dir < 0) FreightPlate.icon(g,plate,EXIT,y+1,11);
        else for (int i=0;i<3;i++) {
            g.fill(EXIT-2+i,y-3+i,EXIT+i,y+1+i,cue);
            g.fill(EXIT-2+i,y+3-i,EXIT+i,y+5-i,cue);
        }
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        boolean demand = booked();
        float tick = frame.phase()*RUN;
        waiting = demand && closed() && tick >= APPROACH;
        if (waiting) {
            tick = APPROACH;
            if (!preview().paused() || frame.phase()*RUN > APPROACH+.01f) preview().seek((APPROACH+.001)/RUN, now());
        }
        tab(g,LAB,4,"tagged",demand);
        tab(g,STOCK,54,"loose",!demand);
        shutter(g,closed());
        int spin = (int) tick;
        FreightPlate.rollers(g,22,Y,52,0,tick < APPROACH,spin);
        FreightPlate.icon(g,demand ? feeder : crate,13,Y,18);
        FreightPlate.rollers(g,HUB,Y,40,0,!waiting,spin);
        FreightPlate.rollers(g,EXIT+8,100,28,0,demand && tick>=RECEIPT,spin);
        path(g,-1,!demand,spin);
        path(g,1,demand && !waiting,spin);
        for (int x = HUB; x <= TEE; x += TEE-HUB) {
            g.fill(x-8,Y-9,x+9,Y+10,COPPER);
            g.fill(x-7,Y-8,x+8,Y+9,DECK);
            g.fill(x-4,Y-7,x+5,Y-5,waiting ? GOLD : MINT);
        }
        FreightPlate.icon(g,hub,HUB,Y+2,14);
        int rail = waiting ? GOLD : MINT;
        int dy = demand ? 1 : -1;
        g.fill(TEE-7,Y,TEE-2,Y+2,rail);
        for (int d=0; d<4; d++) g.fill(TEE-3+d,Y+d*dy,TEE-1+d,Y+2+d*dy,rail);
        g.fill(TEE,Y+(demand ? 4 : -5),TEE+2,Y+(demand ? 9 : -3),rail);
        FreightPlate.icon(g,crate,156,54,19);
        text(g,say("stock"),184,50,35,demand ? SILVER : MINT);
        text(g,say("lab"),182,74,39,!demand ? SILVER : waiting ? GOLD : MINT);

        // The first belt has already taken one real item before the jam.
        // Booked stock waits upstream, not in a phantom second warehouse.
        float age = tick-APPROACH;
        float p = Math.clamp((age-LOAD_TICKS)/(ROLL-LOAD_TICKS-FreightGateEntity.SLIDE),0,1)*(EDGES-.5f)
                + .5f*Math.clamp((age-ROLL+FreightGateEntity.SLIDE)/FreightGateEntity.SLIDE,0,1);
        float x = age < 0 ? 24+40*tick/APPROACH : age < LOAD_TICKS ? 64+10*age/LOAD_TICKS
                : HUB+20*Math.min(p,2)+20*Math.max(0,p-3);
        float y = Y + 23*dy*Math.clamp(p-2,0,1);
        if (tick>=RECEIPT) x += demand ? 40*(tick-RECEIPT)/TransportBlock.INTERVAL : 22*Math.min(1, (tick-RECEIPT)/3);
        if (waiting) x = 61;
        FreightPlate.icon(g,plate,x,y,14);
        if (demand) g.fill((int)x-5,(int)y+6,(int)x+6,(int)y+8,waiting ? GOLD : MINT);

        g.fill(4,91,99,106,INK);
        g.fill(4,91,6,106,COPPER);
        text(g,CHARGE,28,94,40,SILVER);
        text(g,TIME,74,94,40,PAPER);
        int i = 8+Math.round(tick*88/RUN);
        g.fill(8,112,97,115,STEEL);
        g.fill(8,112,i+1,115,waiting ? GOLD : MINT);
        g.fill(i-1,109,i+2,118,GOLD);
    }
}
