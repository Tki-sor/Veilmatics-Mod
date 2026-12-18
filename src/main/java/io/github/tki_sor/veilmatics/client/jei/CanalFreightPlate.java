package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;

import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.server.CanalLift;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.material.Fluids;

/// Displacement and cargo capacity of two working layouts. Cargo shown is
/// freight, not a consumed ingredient or an output recipe.
final class CanalFreightPlate extends ProcessPlate {
    private static final String KEY = "canal_freight.";
    private record Section(boolean corner, int area, int rise) {
        int volume() { return CanalLift.displacementMb(area, rise); }
        int cargo() { return CanalLift.cargoLimit(area); }
    }
    private static final Section ONE = new Section(false, 1, 2);
    private static final Section CORNER = new Section(true, 3, 3);

    static MachineRecipe card(boolean wide) {
        var p = wide ? CORNER : ONE;
        String part = wide ? "corner" : "single";
        int guideCount = p.area() * (p.rise() + 1);
        return MachineRecipes.card(MachineRecipe.Machine.WATER_EXCHANGE, "freight_lock_" + part, KEY + part,
                List.of(), List.of(stack(TOP,CANAL_LIFT_ITEM.get(),1),stack(LEFT,LOCK_GUIDE_ITEM.get(),guideCount),
                                  stack(REAR,LOCK_LANDING_ITEM.get(),2),stack(RIGHT,LOCK_SLUICE_ITEM.get(),2)),
                List.of(), ProcessStats.unpowered(100),
                List.of(new MachineRecipe.Liquid(RecipeIngredientRole.INPUT,Fluids.WATER,p.volume()),
                        new MachineRecipe.Liquid(RecipeIngredientRole.RENDER_ONLY,Fluids.WATER,p.volume())),
                text(KEY+"bill",p.cargo(),EngineeringUnits.volume(p.volume())),text(KEY+"water_returns"),text(KEY+"schematic"));
    }

    static void slots(IRecipeLayoutBuilder b, MachineRecipe r, long bucket) {
        var labels = new String[]{"core","guides","landings","sluices"};
        for (int i = 0; i < labels.length; i++)
            ProcessIndicators.retained(b,r.kept().get(i),13+i*25,101,text(KEY+labels[i]));
        ProcessLayout.liquid(b,r.liquids().getFirst(),bucket,"lock.supply",67,33,13,26)
                .addRichTooltipCallback(ProcessLayout.hint(text(KEY+"upper")));
        ProcessLayout.liquid(b,r.liquids().getLast(),bucket,"lock.tail",176,65,13,27)
                .addRichTooltipCallback(ProcessLayout.hint(text(KEY+"water_returns")));
    }

    CanalFreightPlate(MachineRecipe r) { super(r,null,new Track(125,109,65)); }
    private Section section() {
        return recipe.id().getPath().endsWith("_corner") ? CORNER : ONE;
    }

    static void paint(GuiGraphicsExtractor g, MachineRecipe r) {
        g.fill(3,21,201,98,0xff172d37);
        g.fill(58,24,60,95,0xff29424a);
        g.fill(64,29,83,62,INK); g.fill(173,62,192,94,INK);
        g.fill(80,38,105,44,0xff7d624f); g.fill(147,80,178,86,0xff7d624f);
        g.fill(84,40,106,42,0xff3d6276); g.fill(147,82,175,84,0xff3d6276);
        g.fill(103,37,152,88,0xff1b333e);
        g.fill(102,37,105,90,0xff8d765c); g.fill(149,37,152,90,0xff8d765c);
        g.fill(102,88,152,92,0xff606e63);
        g.fill(89,79,102,88,0xff723e34); g.fill(152,38,165,47,0xff7b5a44);
        g.fill(89,79,102,81,0xffbd9470); g.fill(152,38,165,40,0xffbd9470);
        g.fill(107,40,109,88,0xff476974); g.fill(145,40,147,88,0xff476974);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        var s = section();
        ProcessArt.text(g,text(KEY+"area",s.area()),31,27,44,SILVER);
        ProcessArt.text(g,text(KEY+"rise",s.rise()),31,74,45,SILVER);
        ProcessArt.text(g,text(KEY+"cargo",s.cargo()),31,86,45,GOLD);
        if (s.corner()) {
            planCell(g,15,42,true); planCell(g,30,42,true);
            planCell(g,15,57,true); planCell(g,30,57,false);
        } else planCell(g,24,47,true);
        Component v = Component.literal(EngineeringUnits.volume(s.volume()));
        ProcessArt.text(g,v,72,67,44,WATER);
        ProcessArt.text(g,v,182,52,32,MINT);
        float t = frame.phase();
        float lift = Math.min(Math.clamp((t-.15f)/.31f,0,1),Math.clamp((.97f-t)/.28f,0,1));
        int y = 82 - Math.round(39*lift);
        if (lift>0) {
            g.fill(109,y,145,88,0xff294f62);
            g.fill(109,y,145,y+1,0xff65a8bd);
        }
        g.fill(110,y-2,145,y+2,0xffa37f59);
        g.fill(110,y+2,145,y+3,0xff4d422f);
        if (t<.58f) {
            g.fill(117,y-9,125,y-2,0xff845c45);
            g.fill(118,y-9,124,y-8,0xffbc9368);
            if (s.corner()) g.fill(129,y-7,137,y-2,0xff9d6e54);
        }
        if (t>.16f && t<.46f) g.fill(92+Math.floorMod((int)(t*92),8),40,99+Math.floorMod((int)(t*92),8),42,WATER);
        if (t>.70f && t<.96f) g.fill(156+Math.floorMod((int)(t*92),11),82,161+Math.floorMod((int)(t*92),11),84,MINT);
        ProcessIndicators.rail(g,125,109,65,t,MINT);
    }

    private static void planCell(GuiGraphicsExtractor g,int x,int y,boolean wet) {
        g.fill(x,y,x+15,y+15,wet?0xff587582:0xff304650);
        g.fill(x+1,y+1,x+14,y+14,wet?0xff365b6a:0xff182a33);
        if (wet) g.fill(x+2,y+2,x+13,y+3,0xff81afbd);
    }

    @Override Component stage(double t) {
        return text(KEY+(t<.15?"load":t<.47?"fill":t<.70?"deliver":"drain"));
    }

    @Override void describeProcess(ITooltipBuilder tip,double x,double y) {
        if (y>=96) return;
        if (x<58) tip.add(text(KEY+"free_plan"));
        else if (x<103) tip.add(text(KEY+"upper"));
        else if (x>149 && y>=50) tip.add(text(KEY+"water_returns"));
        else tip.add(text(KEY+"real_cycle"));
        tip.add(text(KEY+"side_pond_example", EngineeringUnits.volume(CanalLift.displacementMb(1,4)),
                EngineeringUnits.volume(2_500)));
    }
}
