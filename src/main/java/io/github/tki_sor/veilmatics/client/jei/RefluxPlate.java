package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.inside;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.CrusherGauge;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Liquid;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Stack;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.client.process.RefluxWindow;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import io.github.tki_sor.veilmatics.simulation.Reflux;
import java.util.List;
import java.util.stream.IntStream;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.material.Fluids;

/// A water-use balance, not an ingredient that accepts water buckets. Each
/// column height has its own real JEI return amount and searchable fittings.
final class RefluxPlate extends ProcessPlate {
    private final int tiers, recovered;
    private final Component percent, volume;
    private static final Component USED = text("reflux.used");
    private static final Component[] LEVELS = IntStream.rangeClosed(1, Reflux.TIERS)
            .mapToObj(i -> (Component) Component.literal(Integer.toString(i))).toArray(Component[]::new);

    static List<MachineRecipe> cards() {
        return IntStream.rangeClosed(1, Reflux.TIERS).mapToObj(RefluxPlate::page).toList();
    }

    static String name(int stages) { return "height_" + stages; }

    private static MachineRecipe page(int stages) {
        int returned = Reflux.capture(ProcessWater.BUCKET_MB, stages, 0);
        var sources = new Stack(Port.REAR, List.of(ContentRegistry.PLATING_BATH_ITEM.get(),
                ContentRegistry.OPTICAL_POLISHER_ITEM.get(),
                ContentRegistry.GLASS_KILN_ITEM.get(), ContentRegistry.RIFFLE_TABLE_ITEM.get(), ContentRegistry.BLAST_FOUNDRY_ITEM.get(),
                ContentRegistry.HYDRO_HOIST_ITEM.get(), ContentRegistry.CONTINUOUS_CASTER_ITEM.get(),
                ContentRegistry.MAGNETIC_SEPARATOR_ITEM.get(), ContentRegistry.TIMBER_MILL_ITEM.get(),
                ContentRegistry.EXHAUST_TURBINE_ITEM.get()), 1);
        return MachineRecipes.card(Machine.REFLUX, name(stages), "reflux.title", List.of(),
                List.of(new Stack(Port.TOP, ContentRegistry.WASH_GALLERY_ITEM.get(), stages), sources), List.of(),
                new ProcessStats(ProcessStats.Power.GRID_IN, returned * Reflux.J_PER_MB,
                        returned * PowerWindow.TICKS / Reflux.STROKE_MB, 0),
                List.of(new Liquid(RecipeIngredientRole.OUTPUT, Fluids.WATER, returned)),
                text("reflux.after"), text("reflux.height"));
    }

    static void slots(IRecipeLayoutBuilder b, MachineRecipe r, long bucket) {
        ProcessIndicators.retained(b, r.kept().getLast(), 12, 35, text("reflux.after"));
        ProcessIndicators.retained(b, r.kept().getFirst(), 12, 71, text("reflux.height"));
        ProcessLayout.liquid(b, r.liquids().getFirst(), bucket, "reflux.out", 177, 30, 14, 56)
                .addRichTooltipCallback(ProcessLayout.hint(text("reflux.reuse")));
    }

    RefluxPlate(MachineRecipe r) {
        super(r, null, new Track(145, 112, 48));
        tiers = r.kept().getFirst().count();
        recovered = r.liquids().getFirst().millibuckets();
        percent = Component.literal(Reflux.percent(tiers) + "%");
        volume = Component.literal(EngineeringUnits.volume(recovered));
    }

    static void background(GuiGraphicsExtractor g, MachineRecipe r) {
        g.fill(0,19,204,122,0xff192f37);
        g.fill(24,40,52,46,INK);
        g.fill(46,40,52,87,INK);
        g.fill(46,81,76,87,INK);
        g.fill(25,42,50,44,0xff925734);
        g.fill(48,42,50,85,0xff925734);
        g.fill(48,83,76,85,0xff925734);
        g.fill(25,77,45,81,INK);
        g.fill(53,77,78,81,INK);
        g.fill(53,78,78,79,SILVER);
        g.fill(25,78,45,79,SILVER);
        CrusherGauge.socket(g,12,35,GOLD);
        CrusherGauge.socket(g,12,71,SILVER);

        g.fill(174,27,194,89,INK);
        g.fill(176,29,192,87,0xff254753);
        for (int i=1; i<=5; i++) g.fill(191,86-i*11,197,87-i*11, i==5 ? WATER : SILVER);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        float t = frame.phase();
        int head = 79 - 14 * tiers;
        // An amber downcomer carries runoff. The clean return draws in the
        // opposite direction through the topmost fitted section.
        int y = 44 + Math.round(37*t);
        g.fill(48,y,50,y+3,GOLD);
        g.fill(117,head,173,head+6,INK);
        g.fill(117,head+2,169,head+4,0xff427887);
        g.fill(117,head+2,117+Math.round(52*t),head+4,WATER);
        for (int i=0; i<5; i++) g.fill(171-i,head+2-i,173-i,head+4+i,t>.86f ? MINT : SILVER);
        RefluxWindow.draw(g,95,61,tiers,Math.round(recovered*(1-t)),true,t*30);
        ProcessArt.text(g,USED,23,56,42,GOLD);
        ProcessArt.text(g,percent,146,head-11,46,MINT);
        ProcessArt.text(g,volume,146,79,47,WATER);
        for (int n=1; n<=Reflux.TIERS; n++) {
            int x = 8+(n-1)*25;
            int accent = n == tiers ? MINT : overKey(n) ? GOLD : SILVER;
            g.fill(x,98,x+23,116,INK);
            g.fill(x+1,99,x+22,114,n==tiers ? 0xff245154 : 0xff233a43);
            for (int j=0; j<n; j++) g.fill(x+4,110-3*j,x+11,112-3*j,accent);
            ProcessArt.text(g,LEVELS[n-1],x+16,103,8,accent);
        }
        ProcessIndicators.electric(g,87,103,50,rates().power(),false);
        ProcessArt.text(g,rates().duration(),169,99,50,SILVER);
        ProcessIndicators.rail(g,145,112,48,t,MINT);
    }

    @Override int keyAt(double x, double y) {
        for (int n=1; n<=Reflux.TIERS; n++) if (inside(x,y,8+(n-1)*25,98,23,18)) return n;
        return -1;
    }

    @Override void pressKey(int n) {
        if (n!=tiers && n>=1 && n<=Reflux.TIERS) MachineBook.open(Machine.REFLUX.recipeId(name(n)));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        int n = keyAt(x,y);
        if (n>0) tip.add(text("reflux.yield",n,Reflux.percent(n)));
        else if (y>=95) tip.add(text("reflux.power",rates().energy(),rates().duration()));
        else if (x<66) tip.add(text("reflux.after"));
        else if (x<122) tip.add(text("reflux.height"));
        else tip.add(text("reflux.reuse"));
    }
}
