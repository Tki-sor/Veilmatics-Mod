package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;

import io.github.tki_sor.veilmatics.client.jei.ProcessPreview.Switch;
import io.github.tki_sor.veilmatics.client.jei.ServiceTag.Route;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import io.github.tki_sor.veilmatics.simulation.CondensingJacket;
import io.github.tki_sor.veilmatics.simulation.planning.CondenserDuty;
import net.minecraft.world.level.material.Fluids;

/// Five independently covered faces, relative to the boiler on the west face.
/// Preserve the actual distribution in history and in the rotatable 3-D inspection.
final class CoolingPlate extends ProcessPlate {
    private static final int[] X = {96, 96, 120, 96, 76}, Y = {23, 44, 55, 66, 81};
    private static final List<ServiceTag> LINKS = List.of(Route.BUFFER.at(48, 24));
    CoolingPlate(MachineRecipe recipe) { super(recipe, null, new Track(143, 94, 52)); }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        retained(builder, recipe.kept().getFirst(), 21, 94, text("cooling.direct"));
        retained(builder, recipe.kept().get(1), 49, 94, text("steam.return"));
        ProcessLayout.medium(builder, Fluids.WATER, bucket, "jacket", 24, 37, 14, 51, text("cooling.air"));
    }

    int waterMb() { return preview().setting(0, ProcessWater.BUCKET_MB); }
    int ventMask() { return preview().setting(1, 3); }
    int openFaces() { return Integer.bitCount(ventMask()); }
    int initialHeatJ() { return preview().setting(2, 0); }
    void selectJacket(int waterMb, int mask, int heatJ) {
        preview().settingAt(0, Math.clamp(waterMb, 0, ProcessWater.RESERVE_MB));
        preview().settingAt(1, mask & 31);
        preview().settingAt(2, Math.clamp(heatJ, 0, CondensingJacket.MAX_HEAT_J));
    }

    @Override List<ServiceTag> tags() { return LINKS; }
    @Override boolean regulator(double x, double y) { return inside(x,y,12,32,37,60); }
    @Override void adjust(double x, double y) {
        selectJacket((int) Math.round((88 - y) * 16 / 51) * ProcessWater.BUCKET_MB, ventMask(), initialHeatJ());
    }
    private static final Switch[] FACES = {Switch.COVER, Switch.GRID, Switch.TWIN, Switch.CORE, Switch.STORE};
    @Override Switch switchAt(double x, double y) {
        for (int i = 0; i < 5; i++) if (inside(x, y, X[i], Y[i], 14, 14)) return FACES[i];
        return Switch.NONE;
    }
    @Override void operate(Switch key) {
        for (int i = 0; i < 5; i++) if (key == FACES[i]) preview().settingAt(1, ventMask() ^ (1 << i));
    }

    private CondenserDuty duty() { return new CondenserDuty(waterMb(), openFaces(), initialHeatJ()); }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        var settings = duty();
        var state = settings.atStart();
        int elapsed = (int) (frame.phase() * stats.ticks());
        int next = 0;
        boolean burning = false;
        for (int n = 0; n <= elapsed; n++) {
            if (n > 0) state = new CondensingJacket(waterMb(), state.afterTicks(1), openFaces());
            if (n >= next && state.canAccept()) {
                next = n + CondenserDuty.BURN_TICKS;
                state = new CondensingJacket(waterMb(), state.heatJ() + CondensingJacket.HEAT_PER_BATCH_J, openFaces());
            }
            burning = n < next;
        }
        gauge(g, 24, 37, 51, waterMb(), ProcessWater.RESERVE_MB, ProcessWater.BUCKET_MB);
        ProcessArt.text(g, Component.literal(EngineeringUnits.volume(waterMb())), 28, 22, 38, WATER);
        for (int i = 0; i < 5; i++) {
            boolean blocked = (ventMask() & (1 << i)) == 0;
            lever(g, X[i], Y[i], blocked, highlighting(FACES[i]));
            if (!blocked && state.heatJ() > 0) {
                int y = Y[i] - 1 - (elapsed / 3 + i) % 5;
                if (y >= 19) g.fill(X[i] + 5, y, X[i] + 10, y + 1, MINT);
            }
        }
        int heat = Math.min(40, Math.round(state.heatJ() * 40f / Math.max(1, state.capacityJ())));
        if (heat > 0) g.fill(63, 84 - heat, 67, 84, burning ? GOLD : RED);
        ProcessArt.text(g, text("cooling.vents", openFaces()), 167, 26, 62, MINT);
        ProcessArt.text(g, Component.literal(EngineeringUnits.power(state.rejectionW())), 167, 42, 61, WATER);
        ProcessArt.text(g, Component.literal(EngineeringUnits.energy(state.heatJ())), 167, 58, 61, GOLD);
        electric(g, 139, 76, 56, burning ? Component.literal(EngineeringUnits.power(Electrical.STEAM_W)) : ZERO, true);
        rail(g, 143, 94, 52, frame.phase(), GOLD);
        int wait = state.waitTicks();
        Component status = !state.primed() ? text("cell.dry") : !burning ?
                wait < 0 ? text("cooling.sealed") : text("cooling.rest", EngineeringUnits.duration(Electrical.seconds(wait)))
                : text("cooling.working", EngineeringUnits.power(state.continuousW()));
        ProcessArt.text(g, status, 139, 107, 116, burning ? SILVER : RED);
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        if (regulator(x,y)) tip.add(text("cooling.store", EngineeringUnits.energy(duty().atStart().capacityJ())));
        else if (switchAt(x,y) != Switch.NONE) {
            for (int i = 0; i < 5; i++) if (switchAt(x,y) == FACES[i]) {
                tip.add(text("cooling.face." + i));
                tip.add(text((ventMask() & (1 << i)) != 0 ? "cooling.cover" : "cooling.uncover"));
            }
        } else {
            tip.add(text("cooling.air"));
            tip.add(text("cooling.direct"));
        }
    }
}
