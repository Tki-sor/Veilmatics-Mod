package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.ImpulsePlate.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.CRAFTING_STATION;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.server.ExhaustTurbineBlock;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.Expansion;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotDrawable;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/// Front elevation: steam enters from behind and every live shaft has its
/// own outlet in front. Folding the two ends upward preserves the parts list.
final class TurbinePlate extends ProcessPlate {
    private static final int TICKS = Expansion.BATCH_J * Electrical.TICKS_PER_SECOND / Expansion.RATED_W;
    private static final int HUB = 112, TOP = 36, MID = 66, LOW = 96;
    private static final String HEAD = "veilmatics.bank.head", CASE = "veilmatics.bank.case", FIN = "veilmatics.bank.fin";
    private static final Component[] POWER = new Component[(4*Expansion.RATED_W + Electrical.CABLE_W)/1000+1];
    static {
        for (int i=0; i<POWER.length; i++) POWER[i] = Component.literal(EngineeringUnits.power(i*1000));
    }

    static MachineRecipe card() {
        return MachineRecipes.card(Machine.STEAM_POWER, "bank", "bank.title", List.of(), List.of(
                stack(Port.TOP, ContentRegistry.FIN_BANK_ITEM.get(), 2),
                stack(Port.REAR, ContentRegistry.RETURN_CASING_ITEM.get(), 4),
                stack(Port.FRONT, ContentRegistry.EXHAUST_TURBINE_ITEM.get(), 1),
                stack(Port.LEFT, ContentRegistry.IMPULSE_TURBINE_ITEM.get(), 4)),
                List.of(), ProcessStats.unpowered(TICKS), text("bank.change"), text("bank.air"), text("bank.hint"));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        var parts = recipe.kept();
        ProcessIndicators.stack(builder, CRAFTING_STATION, parts.get(0), 7, 25, text("bank.air")).setSlotName(FIN);
        ProcessIndicators.stack(builder, CRAFTING_STATION, parts.get(1), 7, 50, text("bank.cast")).setSlotName(CASE);
        ProcessIndicators.retained(builder, parts.get(2), 7, 75, text("exhaust.bank"));
        ProcessIndicators.stack(builder, CRAFTING_STATION, parts.get(3), 7, 100, text("exhaust.head")).setSlotName(HEAD);
    }

    TurbinePlate(MachineRecipe recipe) {
        super(recipe, new Modes(text("bank.flat"), text("bank.tower")), new Dial(HUB, TOP, 15), TICKS);
    }

    void seed(int heads, int air) {
        if (heads<1 || heads>4) return;
        int bits = switch (heads) { case 1 -> 2; case 2 -> 6; case 3 -> 7; default -> 15; };
        preview().settingAt(0, bits);
        preview().settingAt(1, (1 << Math.min(4, air)) - 1);
        selectUpgrade(heads>2);
    }

    private int heads() { return preview().setting(0, 15); }
    private int open() { return preview().setting(1, 15); }
    private boolean fitted(int i) { return (heads() & (1<<i)) != 0; }
    private boolean active(int wing) { return (heads() & (wing==0 ? 3 : 12)) != 0; }
    private int fins() { return (active(0) ? 1 : 0) + (active(1) ? 1 : 0); }
    private int sleeves() { return fins() + Integer.bitCount(heads() & 9); }
    private int bonus() {
        int air = open() & ((active(0) ? 3 : 0) | (active(1) ? 12 : 0));
        return ExhaustTurbineBlock.outputW(Integer.bitCount(heads()), Integer.bitCount(air));
    }

    @Override boolean adjustable(IRecipeSlotDrawable slot) {
        return switch (slot.getSlotName().orElse("")) { case HEAD, CASE, FIN -> true; default -> false; };
    }

    @Override void displayOrder(IRecipeSlotDrawable slot) {
        int amount = switch (slot.getSlotName().orElse("")) {
            case HEAD -> Integer.bitCount(heads());
            case CASE -> sleeves();
            default -> fins();
        };
        var item = slot.getDisplayedItemStack().orElse(ItemStack.EMPTY);
        if (item.isEmpty() || item.getCount()==amount) return;
        slot.clearDisplayOverrides();
        slot.createDisplayOverrides().add(item.copyWithCount(amount));
    }

    private int headX(int i) { return HUB + (i<2 ? -1 : 1) * (upgraded() || i==0 || i==3 ? 64 : 32); }
    private int headY(int i) { return upgraded() && (i==0 || i==3) ? MID : LOW; }
    private int finY(int wing) { return upgraded() && !fitted(wing==0 ? 0 : 3) ? MID : TOP; }

    @Override int keyAt(double x, double y) {
        for (int i=0; i<4; i++)
            if (Math.abs(x-headX(i))<=13 && Math.abs(y-headY(i))<=13) return i;
        for (int w=0; w<2; w++) {
            double dx = x - (HUB + (w==0 ? -32 : 32));
            if (active(w) && Math.abs(dx)<=12 && Math.abs(y-finY(w))<=10) return 4+2*w+(dx<0?0:1);
        }
        return -1;
    }

    @Override void pressKey(int key) {
        if (key>=4) preview().settingAt(1, open() ^ (1<<(key-4)));
        else if (heads()!=(1<<key)) preview().settingAt(0, heads() ^ (1<<key));
    }

    static void sheet(GuiGraphicsExtractor g, MachineRecipe recipe) {
        body(g);
        g.fill(2,21,28,120,INK);
        for (int i=0; i<4; i++) well(g,7,25+i*25);
        for(int x=32;x<200;x+=8) for (int y=22;y<120;y+=10) g.fill(x,y,x+1,y+1,0xff28404a);
    }

    private static void joint(GuiGraphicsExtractor g, int x, int y) {
        g.fill(x-10,y-10,x+10,y+10,VOID);
        g.fill(x-9,y-9,x+9,y+9,STEEL);
        g.fill(x-8,y-7,x+8,y+8,FACE);
        g.fill(x-9,y-2,x+9,y+2,SHADE);
        g.fill(x-9,y-2,x+9,y,COPPER);
        g.fill(x-3,y-4,x+3,y+4,INK);
        g.fill(x-2,y-3,x+2,y+3,GOLD);
    }

    private void wing(GuiGraphicsExtractor g,int wing,float phase,boolean working) {
        if (!active(wing)) return;
        int dir=wing==0?-1:1, outer=wing==0?0:3;
        int x=HUB+32*dir, far=x+32*dir;
        int body=upgraded()?LOW:MID, crown=finY(wing);
        int end=upgraded() || fitted(outer) ? far : x;
        g.fill(Math.min(HUB,end),body-5,Math.max(HUB,end),body+5,STEEL);
        g.fill(Math.min(HUB,end),body-3,Math.max(HUB,end),body+3,INK);
        g.fill(x-5,crown,x+5,upgraded()?LOW:LOW-5,STEEL);
        g.fill(x-3,crown,x+3,upgraded()?LOW:LOW-5,INK);
        if (fitted(outer)) {
            int u=upgraded()?x:far;
            if (upgraded()) g.fill(Math.min(far,x),MID-3,Math.max(far,x),MID+3,STEEL);
            else g.fill(far-3,MID,far+3,LOW-5,STEEL);
            joint(g,u,MID);
        }
        if (working) wisp(g,Math.min(x,HUB),body-1,32,wing==0?phase*8%1:1-phase*8%1);
        joint(g,x,body);
        g.fill(x-12,crown-8,x+12,crown+9,VOID);
        for (int j=0;j<2;j++) {
            int bit=wing*2+j, u=x-11+11*j;
            boolean clear=(open()&(1<<bit))!=0;
            if (overKey(4+bit)) g.fill(u,crown-7,u+11,crown+8,EDGE);
            for(int row=-2;row<=2;row++) {
                int top=crown+row*3;
                g.fill(u+1,top,u+10,top+2,clear?WATER:STEEL);
            }
            if (!clear) g.fill(u+4,crown-7,u+7,crown+8,COPPER);
        }
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        int bonus=bonus(), gross=bonus+Integer.bitCount(heads())*Expansion.RATED_W;
        int axis=upgraded()?LOW:MID;
        wing(g,0,frame.phase(),bonus>0);
        wing(g,1,frame.phase(),bonus>0);
        for (int i=0;i<4;i++) {
            int x=headX(i), y=headY(i);
            if (overKey(i)) disk(g,x,y,14,GOLD);
            if (fitted(i)) impeller(g,x,y,13,frame.phase()*3,true);
            else {
                disk(g,x,y,11,STEEL);
                disk(g,x,y,10,INK);
                g.fill(x-4,y-1,x+5,y+2,MINT);
                g.fill(x-1,y-4,x+2,y+5,MINT);
            }
        }
        impeller(g,HUB,axis,14,-frame.phase()*bonus/1000.0,bonus>0);
        ProcessArt.text(g,POWER[bonus/1000],HUB,axis+15,32,bonus>0?MINT:SILVER);
        g.fill(HUB-17,TOP-8,HUB+17,TOP+7,VOID);
        ProcessArt.text(g,POWER[gross/1000],HUB,TOP-5,33,PAPER);
        g.fill(HUB-16,TOP+6,HUB-16+Math.round(32*frame.phase()),TOP+7,MINT);
    }

    @Override Component stage(double phase) {
        return Component.literal("+"+EngineeringUnits.energy(phase*Electrical.seconds(TICKS)*bonus()));
    }

    @Override void describePosition(ITooltipBuilder tip,double phase) { tip.add(text("bank.total")); }

    @Override void describeMode(ITooltipBuilder tip,boolean stacked,Ratings ignored) {
        tip.add(text(stacked?"bank.fold":"bank.spread"));
    }

    @Override void describeProcess(ITooltipBuilder tip,double x,double y) {
        int key=keyAt(x,y);
        if (key>=4) tip.add(text("bank.air"));
        else if (key>=0) tip.add(text(!fitted(key) ? "bank.add" : heads()==(1<<key) ? "bank.last" : "bank.remove"));
        else if (y<49 && Math.abs(x-HUB)<20) tip.add(text("bank.total"));
        else if (Math.abs(x-HUB)<16) tip.add(text("bank.extra", EngineeringUnits.power(bonus())));
        else tip.add(text("bank.cast"));
    }
}
